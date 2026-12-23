"""Step 3: train MobileNetV3-Large on the prepared dataset.

Stage 1: backbone frozen, only the new classifier head learns (about 10 epochs).
Stage 2: the top 30% of the backbone is unfrozen and trained with LR x 0.1,
         early stopping on validation macro-F1.
Label smoothing 0.1. Per-image sample weights balance the classes and, inside each
class, the sources (--source-balance), so one big source cannot set the style a class
is recognised by.

Outputs in --out (put it on Google Drive so a disconnect does not lose it):
  best_model.keras, history.json, training_curves.png, train_config.json,
  dataset_summary.json (copied), training_log.csv

Usage:
  python train.py --data /content/work/data --out /content/drive/MyDrive/FasalDoctor-ML/outputs/run_YYYYMMDD
"""

from __future__ import annotations

import argparse
import shutil
import sys
import time
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from fasal_common import CLASSES, IMG_SIZE, SEED, banner, list_split, source_of, write_json  # noqa: E402


def sample_weights(paths, labels: np.ndarray, source_balance: float):
    """class weight x source weight for every training image.

    Class weight: N / (classes x n_class). Source weight inside a class:
    (n_class / (sources x n_source)) ** source_balance, clipped to [0.5, 2] and rescaled so
    the class keeps its total weight. 0 = no source balancing, 1 = every source counts equally.
    """
    n = len(CLASSES)
    counts = np.bincount(labels, minlength=n)
    class_w = len(labels) / (n * np.maximum(counts, 1))
    sources = np.array([source_of(p) for p in paths])
    w = class_w[labels].astype(np.float64)
    table = {}
    for ci in range(n):
        idx = np.where(labels == ci)[0]
        if not len(idx):
            continue
        srcs, n_s = np.unique(sources[idx], return_counts=True)
        raw = np.clip((len(idx) / (len(srcs) * n_s)) ** source_balance, 0.5, 2.0)
        per_src = dict(zip(srcs, raw))
        sw = np.array([per_src[s] for s in sources[idx]])
        sw = sw * len(idx) / sw.sum()  # keep the class total unchanged
        w[idx] *= sw
        table[CLASSES[ci]] = {s: dict(n=int(k), weight=round(float(class_w[ci] * sw[sources[idx] == s][0]), 3))
                              for s, k in zip(srcs, n_s)}
    return w.astype(np.float32), class_w, table


def build_model(num_classes: int, dropout: float):
    import keras

    inputs = keras.Input(shape=(IMG_SIZE, IMG_SIZE, 3), name="image")  # RGB, 0..255
    base = keras.applications.MobileNetV3Large(
        input_shape=(IMG_SIZE, IMG_SIZE, 3),
        include_top=False,
        weights="imagenet",
        include_preprocessing=True,  # model takes raw 0..255 pixels
    )
    base.trainable = False
    x = base(inputs, training=False)  # BatchNorm always in inference mode
    x = keras.layers.GlobalAveragePooling2D(name="avg_pool")(x)
    x = keras.layers.Dropout(dropout, name="dropout")(x)
    outputs = keras.layers.Dense(num_classes, activation="softmax", name="probs")(x)
    return keras.Model(inputs, outputs, name="fasal_mobilenetv3"), base


def compile_model(model, lr: float, label_smoothing: float):
    import keras

    model.compile(
        optimizer=keras.optimizers.Adam(lr),
        loss=keras.losses.CategoricalCrossentropy(label_smoothing=label_smoothing),
        metrics=["accuracy", keras.metrics.F1Score(average="macro", name="macro_f1")],
    )


def unfreeze_top(base, fraction: float) -> int:
    import keras

    base.trainable = True
    cutoff = int(len(base.layers) * (1.0 - fraction))
    for i, layer in enumerate(base.layers):
        is_bn = isinstance(layer, keras.layers.BatchNormalization)
        layer.trainable = i >= cutoff and not is_bn
    return sum(1 for layer in base.layers if layer.trainable)


def plot_curves(history: dict, stage1_epochs: int, path: Path) -> None:
    import matplotlib

    matplotlib.use("Agg")
    import matplotlib.pyplot as plt

    fig, axes = plt.subplots(1, 3, figsize=(16, 4.5))
    for ax, key, title in zip(axes, ["loss", "accuracy", "macro_f1"], ["Loss", "Accuracy", "Macro-F1"]):
        epochs = np.arange(1, len(history[key]) + 1)
        ax.plot(epochs, history[key], label="train")
        ax.plot(epochs, history["val_" + key], label="validation")
        ax.axvline(stage1_epochs + 0.5, color="grey", linestyle="--", linewidth=1)
        ax.text(stage1_epochs + 0.7, ax.get_ylim()[1], "fine-tune", va="top", fontsize=8, color="grey")
        ax.set_title(title)
        ax.set_xlabel("epoch")
        ax.grid(alpha=0.3)
        ax.legend()
    fig.tight_layout()
    fig.savefig(path, dpi=130)
    plt.close(fig)


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--data", required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--batch", type=int, default=32)
    ap.add_argument("--epochs-frozen", type=int, default=10)
    ap.add_argument("--epochs-finetune", type=int, default=25)
    ap.add_argument("--lr", type=float, default=1e-3)
    ap.add_argument("--fine-tune-fraction", type=float, default=0.30)
    ap.add_argument("--label-smoothing", type=float, default=0.10)
    ap.add_argument("--dropout", type=float, default=0.30)
    ap.add_argument("--patience", type=int, default=5)
    ap.add_argument("--source-balance", type=float, default=0.5,
                    help="0 = no source balancing inside a class, 1 = full (default 0.5 = square root)")
    args = ap.parse_args()

    import keras
    import tensorflow as tf

    from tf_data import AUGMENTATION_SUMMARY, make_eval_ds, make_train_ds

    keras.utils.set_random_seed(SEED)
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    gpus = tf.config.list_physical_devices("GPU")
    print(f"TensorFlow {tf.__version__}, Keras {keras.__version__}, GPU: {gpus or 'NONE (very slow!)'}")

    train_paths, train_labels = list_split(args.data, "train")
    val_paths, val_labels = list_split(args.data, "val")
    counts = np.bincount(train_labels, minlength=len(CLASSES))
    if (counts == 0).any():
        sys.exit(f"Missing training images for: {[c for c, n in zip(CLASSES, counts) if n == 0]}")
    weights, class_weights, source_weights = sample_weights(train_paths, train_labels, args.source_balance)
    print(f"train {len(train_paths)} images, val {len(val_paths)} images")
    for c, n, w in zip(CLASSES, counts, class_weights):
        print(f"  {c:<26} {n:6d}  class weight {w:.2f}")
        for s, v in source_weights.get(c, {}).items():
            print(f"      {s:<22} {v['n']:5d}  image weight {v['weight']:.2f}")

    train_ds = make_train_ds(train_paths, train_labels, weights, args.batch)
    val_ds = make_eval_ds(val_paths, val_labels, args.batch, cache=True)

    model, base = build_model(len(CLASSES), args.dropout)
    csv_log = keras.callbacks.CSVLogger(str(out / "training_log.csv"), append=False)
    reduce_lr = keras.callbacks.ReduceLROnPlateau(monitor="val_loss", factor=0.3, patience=2, min_lr=1e-6, verbose=1)
    t0 = time.time()

    # ---------------------------------------------------------- stage 1 ---
    banner(f"Stage 1: frozen backbone, up to {args.epochs_frozen} epochs")
    w1 = out / "stage1.weights.h5"
    compile_model(model, args.lr, args.label_smoothing)
    h1 = model.fit(
        train_ds, validation_data=val_ds, epochs=args.epochs_frozen, verbose=2,
        callbacks=[
            keras.callbacks.ModelCheckpoint(str(w1), monitor="val_macro_f1", mode="max",
                                            save_best_only=True, save_weights_only=True, verbose=1),
            keras.callbacks.EarlyStopping(monitor="val_macro_f1", mode="max", patience=args.patience),
            reduce_lr, csv_log,
        ],
    ).history
    model.load_weights(str(w1))
    best1 = float(max(h1["val_macro_f1"]))
    stage1_epochs = len(h1["loss"])
    print(f"Stage 1 best val macro-F1: {best1:.4f}  ({(time.time() - t0) / 60:.1f} min)")

    # ---------------------------------------------------------- stage 2 ---
    n_trainable = unfreeze_top(base, args.fine_tune_fraction)
    banner(f"Stage 2: fine-tuning top {args.fine_tune_fraction:.0%} of the backbone "
           f"({n_trainable} layers), LR {args.lr * 0.1:g}, up to {args.epochs_finetune} epochs")
    w2 = out / "stage2.weights.h5"
    if w2.exists():
        w2.unlink()
    compile_model(model, args.lr * 0.1, args.label_smoothing)
    h2 = model.fit(
        train_ds, validation_data=val_ds, verbose=2,
        initial_epoch=stage1_epochs, epochs=stage1_epochs + args.epochs_finetune,
        callbacks=[
            keras.callbacks.ModelCheckpoint(str(w2), monitor="val_macro_f1", mode="max",
                                            save_best_only=True, save_weights_only=True,
                                            initial_value_threshold=best1, verbose=1),
            keras.callbacks.EarlyStopping(monitor="val_macro_f1", mode="max", patience=args.patience),
            reduce_lr, keras.callbacks.CSVLogger(str(out / "training_log.csv"), append=True),
        ],
    ).history
    if w2.exists():
        model.load_weights(str(w2))
        best = float(max(h2["val_macro_f1"]))
        print(f"Fine-tuning improved val macro-F1 to {best:.4f}")
    else:
        model.load_weights(str(w1))
        best = best1
        print("Fine-tuning did not beat stage 1; keeping the stage 1 weights.")

    # ----------------------------------------------------------- save ---
    model.save(str(out / "best_model.keras"))
    history = {k: [float(v) for v in h1.get(k, [])] + [float(v) for v in h2.get(k, [])]
               for k in ["loss", "accuracy", "macro_f1", "val_loss", "val_accuracy", "val_macro_f1"]}
    write_json(out / "history.json", dict(history, stage1_epochs=stage1_epochs))
    plot_curves(history, stage1_epochs, out / "training_curves.png")
    minutes = (time.time() - t0) / 60
    write_json(out / "train_config.json", dict(
        vars(args), classes=CLASSES, img_size=IMG_SIZE, backbone="MobileNetV3Large (ImageNet)",
        train_counts={c: int(n) for c, n in zip(CLASSES, counts)},
        class_weights={c: round(float(w), 4) for c, w in zip(CLASSES, class_weights)},
        source_weights=source_weights, augmentation=AUGMENTATION_SUMMARY,
        stage1_epochs=stage1_epochs, total_epochs=len(history["loss"]),
        best_val_macro_f1=best, minutes=round(minutes, 1),
        tensorflow=tf.__version__, keras=keras.__version__, gpu=str(gpus),
    ))
    for name in ("dataset_summary.json", "mapping_report.csv", "label_clashes.csv", "label_clashes.jpg"):
        if (Path(args.data) / name).exists():
            shutil.copy(Path(args.data) / name, out / name)
    banner(f"Training done in {minutes:.1f} min. Best val macro-F1 {best:.4f}. Saved {out / 'best_model.keras'}")


if __name__ == "__main__":
    main()
