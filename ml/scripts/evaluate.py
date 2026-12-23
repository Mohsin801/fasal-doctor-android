"""Step 4: evaluate the Keras model and choose the app's confidence thresholds.

  * test (in-distribution) and test_cross (whole held-out sources): accuracy,
    macro-F1, per-class precision/recall, confusion matrices, per-source accuracy
  * "app mode": what the phone does (crop masking + thresholds tau/delta) ->
    coverage (answers given), accuracy of the answers, how often bad photos /
    other plants are wrongly accepted
  * calibration: reliability diagram and expected calibration error (ECE)
  * robustness: accuracy on blurred, dark, bright and rotated test images
  * thresholds tau (min confidence) and delta (min margin) tuned on val
  * per-source accuracy for every class (printed for the wheat classes)
  * --web-test: your internet photos, per class, 7-way / crop chosen / app answers
    (reported only; never used to tune anything)

Outputs in --run: metrics.json, thresholds.json, classification_report_*.json,
confusion_matrix_*.png, reliability_diagram.png, predictions_*.npz,
web_test_predictions.csv, web_test_confusion.png

Usage:
  python evaluate.py --data /content/work/data --run <run folder> [--web-test <folder>]
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from fasal_common import (  # noqa: E402
    CLASSES, CROPS, DEFAULT_DELTA, DEFAULT_TAU, UNKNOWN_INDEX, app_decision, banner, crop_of,
    list_split, source_of, write_json,
)

# Threshold search: the smallest thresholds that keep answers accurate and
# reject bad photos, but never below these floors (real photos are harder
# than the validation set, so we stay a bit conservative).
TARGET_ANSWER_ACCURACY = 0.97
MAX_UNKNOWN_ACCEPT = 0.05
TAU_FLOOR, DELTA_FLOOR = 0.60, 0.15


# ------------------------------------------------------------- metrics ---
def basic_metrics(y: np.ndarray, probs: np.ndarray) -> dict:
    from sklearn.metrics import accuracy_score, classification_report, f1_score

    pred = probs.argmax(1)
    present = sorted(set(y.tolist()))
    report = classification_report(y, pred, labels=list(range(len(CLASSES))), target_names=CLASSES,
                                   output_dict=True, zero_division=0)
    return dict(
        n=int(len(y)),
        accuracy=float(accuracy_score(y, pred)),
        macro_f1=float(f1_score(y, pred, labels=present, average="macro", zero_division=0)),
        classes_present=[CLASSES[i] for i in present],
        per_class={CLASSES[i]: {k: round(float(report[CLASSES[i]][k]), 4)
                                for k in ("precision", "recall", "f1-score", "support")} for i in present},
        report=report,
    )


def masked_accuracy(y: np.ndarray, probs: np.ndarray) -> float | None:
    """Accuracy when the user has picked the right crop (leaf images only)."""
    correct = total = 0
    for yi, p in zip(y, probs):
        crop = crop_of(CLASSES[yi])
        if crop is None:
            continue
        _, pred, _ = app_decision(p, crop, tau=0.0, delta=0.0)
        correct += int(pred == yi)
        total += 1
    return correct / total if total else None


def app_mode(y: np.ndarray, probs: np.ndarray, tau: float, delta: float) -> dict:
    """Coverage / answer accuracy on leaves, false-accept rate on unknowns."""
    leaf_total = accepted = correct = unk_trials = unk_accepted = 0
    for yi, p in zip(y, probs):
        if yi == UNKNOWN_INDEX:
            for crop in CROPS:  # a bad photo must be rejected whichever crop is picked
                ok, _, _ = app_decision(p, crop, tau, delta)
                unk_trials += 1
                unk_accepted += int(ok)
            continue
        ok, pred, _ = app_decision(p, crop_of(CLASSES[yi]), tau, delta)
        leaf_total += 1
        if ok:
            accepted += 1
            correct += int(pred == yi)
    return dict(
        tau=tau, delta=delta,
        coverage=accepted / leaf_total if leaf_total else None,
        answer_accuracy=correct / accepted if accepted else None,
        unknown_false_accept=unk_accepted / unk_trials if unk_trials else None,
        leaf_images=leaf_total, unknown_images=unk_trials // 2,
    )


def tune_thresholds(y: np.ndarray, probs: np.ndarray) -> dict:
    best, rows = None, []
    for tau in np.round(np.arange(0.50, 0.96, 0.05), 2):
        for delta in np.round(np.arange(0.0, 0.51, 0.05), 2):
            m = app_mode(y, probs, float(tau), float(delta))
            rows.append(m)
            if tau < TAU_FLOOR or delta < DELTA_FLOOR:
                continue
            ok = ((m["answer_accuracy"] or 0) >= TARGET_ANSWER_ACCURACY
                  and (m["unknown_false_accept"] or 0) <= MAX_UNKNOWN_ACCEPT)
            if ok and (best is None or m["coverage"] > best["coverage"] + 1e-9):
                best = m
    if best is None:
        print(f"! No thresholds reach {TARGET_ANSWER_ACCURACY:.0%} answer accuracy; "
              f"using the defaults tau={DEFAULT_TAU}, delta={DEFAULT_DELTA}.")
        best = app_mode(y, probs, DEFAULT_TAU, DEFAULT_DELTA)
        best["fallback"] = True
    return dict(chosen=best, grid=rows)


def calibration(y: np.ndarray, probs: np.ndarray, path: Path, bins: int = 15) -> dict:
    import matplotlib

    matplotlib.use("Agg")
    import matplotlib.pyplot as plt

    conf = probs.max(1)
    correct = (probs.argmax(1) == y).astype(float)
    edges = np.linspace(0, 1, bins + 1)
    ece, xs, accs, ns = 0.0, [], [], []
    for lo, hi in zip(edges[:-1], edges[1:]):
        m = (conf > lo) & (conf <= hi)
        if m.any():
            ece += m.mean() * abs(correct[m].mean() - conf[m].mean())
            xs.append(conf[m].mean())
            accs.append(correct[m].mean())
            ns.append(int(m.sum()))
    fig, ax = plt.subplots(figsize=(5, 5))
    ax.plot([0, 1], [0, 1], "--", color="grey", label="perfect calibration")
    ax.plot(xs, accs, "o-", label="model")
    ax.set_xlabel("confidence (top probability)")
    ax.set_ylabel("accuracy")
    ax.set_title(f"Reliability diagram (test), ECE = {ece:.3f}")
    ax.grid(alpha=0.3)
    ax.legend()
    fig.tight_layout()
    fig.savefig(path, dpi=130)
    plt.close(fig)
    return dict(ece=float(ece), bins=[dict(confidence=float(x), accuracy=float(a), n=n)
                                      for x, a, n in zip(xs, accs, ns)])


def confusion_png(y: np.ndarray, probs: np.ndarray, title: str, path: Path) -> list:
    import matplotlib

    matplotlib.use("Agg")
    import matplotlib.pyplot as plt
    import seaborn as sns
    from sklearn.metrics import confusion_matrix

    cm = confusion_matrix(y, probs.argmax(1), labels=list(range(len(CLASSES))))
    rows = sorted(set(y.tolist()))
    cm_rows = cm[rows]
    norm = cm_rows / np.maximum(cm_rows.sum(1, keepdims=True), 1)
    annot = np.array([[f"{n}\n{p:.0%}" if n else "" for n, p in zip(rn, rp)] for rn, rp in zip(cm_rows, norm)])
    fig, ax = plt.subplots(figsize=(10, 1.1 * len(rows) + 2))
    sns.heatmap(norm, annot=annot, fmt="", cmap="Greens", vmin=0, vmax=1, cbar=False,
                xticklabels=CLASSES, yticklabels=[CLASSES[r] for r in rows], ax=ax)
    ax.set_xlabel("predicted")
    ax.set_ylabel("true")
    ax.set_title(title)
    plt.setp(ax.get_xticklabels(), rotation=30, ha="right")
    fig.tight_layout()
    fig.savefig(path, dpi=130)
    plt.close(fig)
    return cm.tolist()


def per_source(paths, y, probs) -> dict:
    out = {}
    for s in sorted({source_of(p) for p in paths}):
        m = np.array([source_of(p) == s for p in paths])
        out[s] = dict(n=int(m.sum()), accuracy=round(float((probs[m].argmax(1) == y[m]).mean()), 4))
    return out


def per_class_source(paths, y, probs) -> dict:
    """{class: {source: n, 7-way accuracy, accuracy with the crop chosen, most common mistake}}.
    Shows whether a class is only learned for some sources (the v1 yellow-rust problem)."""
    from collections import Counter

    sources = np.array([source_of(p) for p in paths])
    out = {}
    for ci in sorted(set(y.tolist())):
        cls, crop = CLASSES[ci], crop_of(CLASSES[ci])
        out[cls] = {}
        for s in sorted(set(sources[y == ci].tolist())):
            m = (y == ci) & (sources == s)
            pr = probs[m]
            masked = [app_decision(p, crop, 0.0, 0.0)[1] for p in pr] if crop else list(pr.argmax(1))
            mistakes = Counter(CLASSES[k] for k in masked if k != ci)
            out[cls][s] = dict(
                n=int(m.sum()),
                accuracy_7way=round(float((pr.argmax(1) == ci).mean()), 4),
                accuracy_crop_chosen=round(float(np.mean([k == ci for k in masked])), 4),
                most_common_mistake=mistakes.most_common(1)[0][0] if mistakes else None,
            )
    return out


def print_class_source(table: dict, split: str, only_prefix: str = "wheat_") -> None:
    print(f"\n  Per-source accuracy for every wheat class ({split}):")
    print(f"    {'class':<20}{'source':<20}{'n':>5}{'7-way':>8}{'crop chosen':>13}  most common mistake")
    for cls, by_src in table.items():
        if not cls.startswith(only_prefix):
            continue
        for s, v in by_src.items():
            print(f"    {cls:<20}{s:<20}{v['n']:>5}{v['accuracy_7way'] * 100:7.1f}%"
                  f"{v['accuracy_crop_chosen'] * 100:12.1f}%  {v['most_common_mistake'] or ''}")


# ---------------------------------------------------------- robustness ---
def robustness(model, paths, y, batch: int) -> dict:
    import tensorflow as tf

    from tf_data import gaussian_blur, load_eval

    variants = {
        "clean": lambda x: x,
        "blur_sigma2": lambda x: gaussian_blur(x, 2.0),
        "dark_x0.5": lambda x: x * 0.5,
        "bright_x1.4": lambda x: tf.clip_by_value(x * 1.4, 0, 255),
        "rotate_90": lambda x: tf.image.rot90(x),
    }
    def loader(fn):
        def load(p):
            return fn(load_eval(p))
        return load

    out = {}
    for name, fn in variants.items():
        ds = tf.data.Dataset.from_tensor_slices(list(paths)).map(loader(fn), num_parallel_calls=tf.data.AUTOTUNE)
        probs = model.predict(ds.batch(batch), verbose=0)
        out[name] = round(float((probs.argmax(1) == y).mean()), 4)
        print(f"  {name:<12} accuracy {out[name]:.4f}")
    return out


def predict(model, paths, y, batch, name, run: Path):
    from tf_data import make_eval_ds

    probs = model.predict(make_eval_ds(paths, y, batch), verbose=0)
    np.savez_compressed(run / f"predictions_{name}.npz", probs=probs, labels=y, paths=np.array(paths))
    return probs


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--data", required=True)
    ap.add_argument("--run", required=True, help="run folder that contains best_model.keras")
    ap.add_argument("--batch", type=int, default=64)
    ap.add_argument("--web-test", default=None,
                    help="folder of your internet photos (class sub-folders); reported only, never tuned on")
    args = ap.parse_args()

    import keras

    run = Path(args.run)
    model = keras.models.load_model(run / "best_model.keras", compile=False)
    metrics = {}

    banner("Predicting val / test / test_cross")
    data = {}
    for split in ("val", "test", "test_cross"):
        paths, y = list_split(args.data, split)
        if len(paths) == 0:
            print(f"  {split}: no images, skipped")
            continue
        data[split] = (paths, y, predict(model, paths, y, args.batch, split, run))
        print(f"  {split}: {len(paths)} images")

    banner("Choosing thresholds on val")
    _, yv, pv = data["val"]
    tuned = tune_thresholds(yv, pv)
    tau, delta = tuned["chosen"]["tau"], tuned["chosen"]["delta"]
    c = tuned["chosen"]
    print(f"  tau (min confidence) = {tau:.2f}, delta (min margin) = {delta:.2f}")
    print(f"  on val: answers {c['coverage'] or 0:.1%} of leaf photos, {c['answer_accuracy'] or 0:.1%} of answers "
          f"correct, {c['unknown_false_accept'] or 0:.1%} of bad photos wrongly accepted")
    write_json(run / "thresholds.json", dict(
        tau=tau, delta=delta, val=c, fallback=bool(c.get("fallback", False)),
        rule="accept if top class != unknown and p_top >= tau and p_top - p_second >= delta "
             "(after keeping only the chosen crop's classes + unknown and renormalising)",
        target_answer_accuracy=TARGET_ANSWER_ACCURACY, max_unknown_accept=MAX_UNKNOWN_ACCEPT,
        floors=dict(tau=TAU_FLOOR, delta=DELTA_FLOOR),
    ))
    metrics["thresholds"] = dict(tau=tau, delta=delta, val=c)
    metrics["threshold_grid_val"] = tuned["grid"]

    for split in ("test", "test_cross"):
        if split not in data:
            continue
        paths, y, probs = data[split]
        banner(f"Results on {split}")
        m = basic_metrics(y, probs)
        m["masked_accuracy"] = masked_accuracy(y, probs)
        m["app_mode"] = app_mode(y, probs, tau, delta)
        m["per_source"] = per_source(paths, y, probs)
        m["per_class_source"] = per_class_source(paths, y, probs)
        m["confusion_matrix"] = confusion_png(
            y, probs, f"{split}: accuracy {m['accuracy']:.1%}, macro-F1 {m['macro_f1']:.3f}",
            run / f"confusion_matrix_{split}.png")
        write_json(run / f"classification_report_{split}.json", m.pop("report"))
        metrics[split] = m
        print(f"  images {m['n']}, accuracy {m['accuracy']:.4f}, macro-F1 {m['macro_f1']:.4f}, "
              f"accuracy with crop chosen {m['masked_accuracy'] or 0:.4f}")
        a = m["app_mode"]
        print(f"  app mode: answers {a['coverage'] or 0:.1%}, correct {a['answer_accuracy'] or 0:.1%}, "
              f"bad photos accepted {a['unknown_false_accept'] or 0:.1%}")
        for cls, pc in m["per_class"].items():
            print(f"    {cls:<26} precision {pc['precision']:.3f}  recall {pc['recall']:.3f}  n={int(pc['support'])}")
        print_class_source(m["per_class_source"], split)

    pv_paths, pv_y, pv_probs = data["val"]
    metrics["val_per_class_source"] = per_class_source(pv_paths, pv_y, pv_probs)

    banner("Calibration and robustness (test)")
    paths, y, probs = data["test"]
    metrics["calibration"] = calibration(y, probs, run / "reliability_diagram.png")
    print(f"  ECE = {metrics['calibration']['ece']:.4f} (lower is better; < 0.05 is good)")
    metrics["robustness_test"] = robustness(model, paths, y, args.batch)

    if args.web_test:
        banner("web_test: your internet photos (never trained or tuned on)")
        import web_test

        wpaths, wy, ignored = web_test.list_web_test(args.web_test)
        if ignored:
            print(f"  ! ignored folders (not a class name): {ignored}")
        if not wpaths:
            print(f"  No images found in {args.web_test}; skipped.")
        else:
            images, keep, bad = web_test.load_images(wpaths)
            for b in bad:
                print(f"  ! could not read {b}")
            wpaths, wy = [wpaths[i] for i in keep], wy[keep]
            wprobs = model.predict(images, batch_size=args.batch, verbose=0)
            result = web_test.score(wpaths, wy, wprobs, tau, delta)
            web_test.print_report(result, "Keras model")
            web_test.write_outputs(result, run, "web_test", wy, wprobs,
                                   f"web_test (Keras): {result['overall']['accuracy_crop_chosen'] or 0:.1%} "
                                   "correct with the crop chosen")
            metrics["web_test"] = dict(web_test.summary_without_rows(result), unreadable=len(bad))
            print(f"  Saved web_test_predictions.csv (one row per photo) and web_test_confusion.png in {run}")

    f1 = metrics["test"]["macro_f1"]
    metrics["meets_target_macro_f1_92"] = bool(f1 >= 0.92)
    write_json(run / "metrics.json", metrics)
    banner(f"Test macro-F1 {f1:.4f}: {'MEETS' if f1 >= 0.92 else 'BELOW'} the 0.92 target. "
           f"Saved metrics.json and figures to {run}")


if __name__ == "__main__":
    main()
