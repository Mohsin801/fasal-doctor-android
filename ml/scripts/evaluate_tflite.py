"""Step 6: check that the .tflite file gives the same answers as the Keras model.

Runs the LiteRT interpreter (falls back to tf.lite) on every test image, one at
a time like the phone does, and compares with evaluate.py's Keras predictions.
Target: TFLite accuracy within 1 percentage point of Keras.

With --web-test it also scores your internet photos with the exact .tflite file.

It also runs a second pass where images are prepared with Pillow instead of
TensorFlow (centre-crop + bilinear resize, like Android's Bitmap code), to show
the model is not sensitive to small resize differences.

Writes tflite_metrics.json to --run.

Usage:
  python evaluate_tflite.py --data /content/work/data --run <run folder> [--model fasal_model_int8.tflite]
"""

from __future__ import annotations

import argparse
import sys
import time
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from fasal_common import CLASSES, IMG_SIZE, banner, list_split, read_json, write_json  # noqa: E402


def make_interpreter(model_path: Path):
    try:
        from ai_edge_litert.interpreter import Interpreter

        name = "ai_edge_litert (LiteRT)"
    except ImportError:
        import tensorflow as tf

        Interpreter = tf.lite.Interpreter
        name = "tf.lite"
    interp = Interpreter(model_path=str(model_path), num_threads=2)
    interp.allocate_tensors()
    return interp, name


def pil_preprocess(path: str) -> np.ndarray:
    from PIL import Image

    with Image.open(path) as img:
        img = img.convert("RGB")
        w, h = img.size
        s = min(w, h)
        left, top = (w - s) // 2, (h - s) // 2
        img = img.crop((left, top, left + s, top + s)).resize((IMG_SIZE, IMG_SIZE), Image.Resampling.BILINEAR)
        return np.asarray(img, dtype=np.float32)


def run_tflite(interp, images) -> tuple[np.ndarray, float]:
    inp = interp.get_input_details()[0]
    out = interp.get_output_details()[0]
    probs, times = [], []
    for x in images:
        interp.set_tensor(inp["index"], x[None].astype(np.float32))
        t = time.perf_counter()
        interp.invoke()
        times.append(time.perf_counter() - t)
        probs.append(interp.get_tensor(out["index"])[0].copy())
    return np.array(probs), float(np.median(times) * 1000)


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--data", required=True)
    ap.add_argument("--run", required=True)
    ap.add_argument("--model", default="fasal_model.tflite")
    ap.add_argument("--web-test", default=None, help="folder of your internet photos (class sub-folders)")
    args = ap.parse_args()

    import tensorflow as tf
    from sklearn.metrics import f1_score

    from tf_data import load_eval_rounded

    run = Path(args.run)
    model_path = run / args.model
    interp, backend = make_interpreter(model_path)
    inp = interp.get_input_details()[0]
    print(f"Interpreter: {backend}; input {inp['shape'].tolist()} {inp['dtype'].__name__}; "
          f"size {model_path.stat().st_size / 1e6:.2f} MB")
    labels_txt = (run / "labels.txt").read_text(encoding="utf-8").split()
    assert labels_txt == CLASSES, "labels.txt order does not match CLASSES"

    results = {"model": args.model, "interpreter": backend, "size_mb": round(model_path.stat().st_size / 1e6, 2)}
    for split in ("test", "test_cross"):
        npz_path = run / f"predictions_{split}.npz"
        if not npz_path.exists():
            if split == "test":
                sys.exit("predictions_test.npz missing: run evaluate.py first")
            continue
        keras_pred = np.load(npz_path)
        paths, y, keras_probs = [str(p) for p in keras_pred["paths"]], keras_pred["labels"], keras_pred["probs"]

        banner(f"{split}: {len(paths)} images through {args.model}")
        tf_images = (load_eval_rounded(tf.constant(p)).numpy() for p in paths)
        probs, ms = run_tflite(interp, tf_images)
        present = sorted(set(y.tolist()))
        acc_k = float((keras_probs.argmax(1) == y).mean())
        acc_t = float((probs.argmax(1) == y).mean())
        r = dict(
            n=len(paths),
            keras_accuracy=round(acc_k, 4),
            tflite_accuracy=round(acc_t, 4),
            accuracy_drop_points=round((acc_k - acc_t) * 100, 2),
            keras_macro_f1=round(float(f1_score(y, keras_probs.argmax(1), labels=present, average="macro")), 4),
            tflite_macro_f1=round(float(f1_score(y, probs.argmax(1), labels=present, average="macro")), 4),
            top1_agreement=round(float((probs.argmax(1) == keras_probs.argmax(1)).mean()), 4),
            max_abs_prob_diff=round(float(np.abs(probs - keras_probs).max()), 4),
            median_ms_colab_cpu=round(ms, 1),
        )
        if split == "test":
            pil_probs, _ = run_tflite(interp, (pil_preprocess(p) for p in paths))
            r["tflite_accuracy_pillow_preprocessing"] = round(float((pil_probs.argmax(1) == y).mean()), 4)
        bad_rows = int((~np.isfinite(probs)).any(axis=1).sum())
        r["non_finite_outputs"] = bad_rows
        if bad_rows:
            print(f"  ! {bad_rows} images gave NaN/Inf outputs: the .tflite file is broken. Re-run export_tflite.py.")
        r["passes_1pt_parity"] = bool(abs(acc_k - acc_t) <= 0.01 and bad_rows == 0)
        results[split] = r
        for k, v in r.items():
            print(f"  {k:<38} {v}")

    th = read_json(run / "thresholds.json", {})
    results["thresholds"] = dict(tau=th.get("tau"), delta=th.get("delta"))

    if args.web_test:
        import web_test

        banner(f"web_test through {args.model} (what the phone will answer)")
        wpaths, wy, _ = web_test.list_web_test(args.web_test)
        images, keep, bad = web_test.load_images(wpaths)
        if len(keep):
            wpaths, wy = [wpaths[i] for i in keep], wy[keep]
            wprobs, _ = run_tflite(interp, images)
            tau, delta = th.get("tau", 0.85), th.get("delta", 0.15)
            result = web_test.score(wpaths, wy, wprobs, tau, delta)
            web_test.print_report(result, "TFLite model")
            prefix = "tflite_web_test" if args.model == "fasal_model.tflite" else f"tflite_web_test_{Path(args.model).stem}"
            web_test.write_outputs(result, run, prefix, wy, wprobs,
                                   f"web_test ({args.model}): {result['overall']['accuracy_crop_chosen'] or 0:.1%} "
                                   "correct with the crop chosen")
            results["web_test"] = dict(web_test.summary_without_rows(result), unreadable=len(bad))
        else:
            print(f"  No readable images in {args.web_test}; skipped.")
    out_name = "tflite_metrics.json" if args.model == "fasal_model.tflite" else f"tflite_metrics_{Path(args.model).stem}.json"
    write_json(run / out_name, results)
    ok = results["test"]["passes_1pt_parity"]
    banner(f"TFLite parity on test: {'PASS' if ok else 'FAIL'} "
           f"(drop {results['test']['accuracy_drop_points']} points). Saved {out_name}")


if __name__ == "__main__":
    main()
