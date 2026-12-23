"""Step 5: convert the Keras model to a LiteRT/TFLite file for the Android app.

How: Keras 3 writes a SavedModel (keras.export.ExportArchive, which tracks every
weight), then TFLiteConverter.from_saved_model converts it. Converting straight
from a tf.function does NOT carry Keras 3 weights over reliably (it produced a
0.22 MB file that output NaN), so that path is not used any more.

Main file: float16-quantised weights (about half the size, same accuracy).
Optional (--int8): full-integer weights with a representative dataset.

Safety checks before a file is kept (otherwise the script fails and no broken
file is left in the run folder):
  * file size >= 2 MB (a file without weights is tiny)
  * on 16 real test images: no NaN/Inf, probabilities sum to 1, and the answers
    match the Keras model (max probability difference <= 0.10)

Writes to --run:
  fasal_model.tflite        -> app/src/main/assets/
  labels.txt                -> app/src/main/assets/   (one label per line, model output order)
  model_meta.json           -> app/src/main/assets/   (input spec, crops, thresholds)
  fasal_model_int8.tflite      (only with --int8)

Usage:
  python export_tflite.py --data /content/work/data --run <run folder> [--int8]
"""

from __future__ import annotations

import argparse
import hashlib
import shutil
import sys
import tempfile
from datetime import datetime, timezone
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from fasal_common import (  # noqa: E402
    CLASSES, CROPS, DEFAULT_DELTA, DEFAULT_TAU, IMG_SIZE, UNKNOWN, banner, list_split, read_json, write_json,
)

MIN_SIZE_MB = 2.0
MAX_PROB_DIFF = 0.10   # fp16 / int8 rounding stays far below this
CHECK_IMAGES = 16


class ExportError(RuntimeError):
    pass


# ------------------------------------------------------------ SavedModel ---
def write_saved_model(model, path: Path) -> str:
    """Write a SavedModel with a 'serve' endpoint. Returns the method used."""
    import keras
    import tensorflow as tf

    sig = [tf.TensorSpec([1, IMG_SIZE, IMG_SIZE, 3], tf.float32, name="image")]
    try:
        archive = keras.export.ExportArchive()
        archive.track(model)  # makes every weight part of the SavedModel
        archive.add_endpoint(name="serve", fn=lambda image: model(image, training=False), input_signature=sig)
        archive.write_out(str(path))
        return "keras.export.ExportArchive (input fixed to [1, 224, 224, 3])"
    except Exception as e:
        print(f"  ExportArchive failed ({type(e).__name__}: {e}); trying model.export() ...")
        shutil.rmtree(path, ignore_errors=True)
        try:
            model.export(str(path), format="tf_saved_model")
        except TypeError:  # Keras < 3.5 has no format argument
            model.export(str(path))
        return "model.export() (input [batch, 224, 224, 3])"


def check_saved_model(path: Path, images: np.ndarray, keras_probs: np.ndarray) -> None:
    """The SavedModel must already give the Keras answers, before any conversion."""
    import tensorflow as tf

    serve = tf.saved_model.load(str(path)).signatures["serve"]
    input_name = next(iter(serve.structured_input_signature[1]))  # "image" for ExportArchive
    out = serve(**{input_name: tf.constant(images[:1])})
    probs = next(iter(out.values())).numpy()
    diff = float(np.abs(probs - keras_probs[:1]).max())
    if not np.isfinite(probs).all() or diff > 1e-3:
        raise ExportError(f"SavedModel output differs from Keras (max diff {diff}). Weights were not exported.")
    print(f"  SavedModel check OK (max diff vs Keras {diff:.2e})")


# ------------------------------------------------------------- convert ---
def convert(saved_model_dir: Path, quant: str, rep_paths=None) -> bytes:
    import tensorflow as tf

    conv = tf.lite.TFLiteConverter.from_saved_model(str(saved_model_dir), signature_keys=["serve"])
    conv.optimizations = [tf.lite.Optimize.DEFAULT]
    if quant == "fp16":
        conv.target_spec.supported_types = [tf.float16]
    else:  # int8 weights + activations, float32 input/output kept for simplicity
        from tf_data import load_eval_rounded

        def representative():
            for p in rep_paths:
                yield [load_eval_rounded(tf.constant(p))[None]]

        conv.representative_dataset = representative
        conv.target_spec.supported_ops = [tf.lite.OpsSet.TFLITE_BUILTINS_INT8]
    return conv.convert()


def verify_tflite(path: Path, images: np.ndarray, keras_probs: np.ndarray, max_diff: float) -> dict:
    """Raise ExportError unless the .tflite file looks healthy."""
    from evaluate_tflite import make_interpreter, run_tflite

    size_mb = path.stat().st_size / 1e6
    if size_mb < MIN_SIZE_MB:
        raise ExportError(f"{path.name} is only {size_mb:.2f} MB (< {MIN_SIZE_MB} MB): the weights are missing.")
    interp, backend = make_interpreter(path)
    inp = interp.get_input_details()[0]
    if list(inp["shape"][1:]) != [IMG_SIZE, IMG_SIZE, 3]:
        raise ExportError(f"unexpected input shape {inp['shape'].tolist()}")
    probs, ms = run_tflite(interp, images)
    if not np.isfinite(probs).all():
        raise ExportError(f"{path.name} outputs NaN/Inf on real test images.")
    sums = probs.sum(1)
    if np.abs(sums - 1).max() > 0.01:
        raise ExportError(f"{path.name} outputs do not sum to 1 (got {sums.min():.3f}..{sums.max():.3f}).")
    diff = float(np.abs(probs - keras_probs).max())
    agree = float((probs.argmax(1) == keras_probs.argmax(1)).mean())
    if diff > max_diff:
        raise ExportError(f"{path.name} differs from Keras: max probability difference {diff:.3f} "
                          f"(limit {max_diff}), top-1 agreement {agree:.0%}.")
    print(f"  {path.name}: {size_mb:.2f} MB, {backend}, input {inp['shape'].tolist()}, "
          f"max diff vs Keras {diff:.4f}, top-1 agreement {agree:.0%}, {ms:.0f} ms/image on Colab CPU  -> OK")
    return dict(size_mb=round(size_mb, 2), max_diff=round(diff, 5), agreement=agree)


def export_one(saved_model_dir: Path, out_file: Path, quant: str, images, keras_probs, rep_paths=None) -> bytes:
    """Convert to a temp file, verify it, and only then move it into place."""
    tmp_file = out_file.with_suffix(".tflite.tmp")
    tmp_file.write_bytes(convert(saved_model_dir, quant, rep_paths))
    try:
        verify_tflite(tmp_file, images, keras_probs, MAX_PROB_DIFF)
    except ExportError:
        tmp_file.unlink(missing_ok=True)
        raise
    out_file.unlink(missing_ok=True)
    tmp_file.replace(out_file)
    return out_file.read_bytes()


# ----------------------------------------------------------------- main ---
def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--data", required=True)
    ap.add_argument("--run", required=True)
    ap.add_argument("--int8", action="store_true", help="also export an int8 model")
    args = ap.parse_args()

    import keras
    import tensorflow as tf

    from tf_data import load_eval_rounded

    run = Path(args.run)
    print(f"TensorFlow {tf.__version__}, Keras {keras.__version__}")
    model = keras.models.load_model(run / "best_model.keras", compile=False)
    print(f"Loaded best_model.keras: {model.count_params():,} parameters")

    # remove files from a failed earlier export so they can't be copied by mistake
    for name in ("fasal_model.tflite", "fasal_model_int8.tflite", "model_meta.json"):
        (run / name).unlink(missing_ok=True)

    test_paths, _ = list_split(args.data, "test")
    if not test_paths:
        sys.exit("No test images found: run the restore cell (or step 5) first.")
    pick = np.linspace(0, len(test_paths) - 1, num=min(CHECK_IMAGES, len(test_paths))).astype(int)
    images = np.stack([load_eval_rounded(tf.constant(test_paths[i])).numpy() for i in pick])
    keras_probs = model.predict(images, verbose=0)

    tmp = Path(tempfile.mkdtemp())
    saved_model_dir = tmp / "saved_model"
    try:
        try:
            banner("Writing a SavedModel")
            method = write_saved_model(model, saved_model_dir)
            print(f"  Export method: {method}")
            check_saved_model(saved_model_dir, images, keras_probs)

            banner("Converting to TFLite (float16 weights) and checking it")
            tfl = export_one(saved_model_dir, run / "fasal_model.tflite", "fp16", images, keras_probs)
        except ExportError as e:
            sys.exit(f"\nEXPORT FAILED: {e}\nNo fasal_model.tflite was written. Check the messages above to see which step failed.")

        if args.int8:
            banner("Converting to TFLite (int8, representative dataset of 300 train images)")
            paths, _ = list_split(args.data, "train")
            rng = np.random.default_rng(0)
            rep = [paths[i] for i in rng.choice(len(paths), size=min(300, len(paths)), replace=False)]
            try:
                export_one(saved_model_dir, run / "fasal_model_int8.tflite", "int8", images, keras_probs, rep)
            except ExportError as e:
                print(f"  ! int8 export rejected ({e}). The float16 model is fine; int8 is optional.")
    finally:
        shutil.rmtree(tmp, ignore_errors=True)

    (run / "labels.txt").write_text("\n".join(CLASSES) + "\n", encoding="utf-8")

    th = read_json(run / "thresholds.json", {})
    if not th:
        print("! thresholds.json not found (run evaluate.py first); using the defaults.")
    meta = dict(
        model_file="fasal_model.tflite",
        labels_file="labels.txt",
        version=run.name,
        created_utc=datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        sha256=hashlib.sha256(tfl).hexdigest(),
        architecture="MobileNetV3-Large (ImageNet) + GAP + Dropout + Dense softmax",
        export_method=method,
        input=dict(
            index=0, shape=[1, IMG_SIZE, IMG_SIZE, 3], dtype="float32", layout="NHWC", color="RGB",
            value_range=[0, 255],
            preprocessing="Apply EXIF rotation, centre-crop to a square, resize to "
                          f"{IMG_SIZE}x{IMG_SIZE} (bilinear), feed raw 0-255 RGB floats. "
                          "Do NOT divide by 255 or normalise: the model does it.",
        ),
        output=dict(index=0, shape=[1, len(CLASSES)], dtype="float32",
                    meaning="softmax probabilities in labels.txt order"),
        labels=CLASSES,
        unknown_label=UNKNOWN,
        crops=CROPS,
        thresholds=dict(
            min_confidence=th.get("tau", DEFAULT_TAU),
            min_margin=th.get("delta", DEFAULT_DELTA),
            rule="Keep only the chosen crop's labels + unknown, renormalise to sum 1. Show the result "
                 "only if the top label is not unknown, its probability >= min_confidence and it is "
                 "at least min_margin above the second; otherwise ask for a retake.",
        ),
    )
    write_json(run / "model_meta.json", meta)
    banner(f"Exported and verified fasal_model.tflite ({len(tfl) / 1e6:.2f} MB), labels.txt and "
           f"model_meta.json in {run}")


if __name__ == "__main__":
    main()
