"""web_test: internet photos you collected yourself, as a stand-in for real use.

Folder layout (any image format Pillow can read; sub-folders are fine):
  MyDrive/FasalDoctor-ML/web_test/
    wheat_yellow_rust/  wheat_brown_rust/  wheat_healthy/  cotton_leaf_curl/  ...
    unknown/            (optional: non-leaf photos that must be rejected)

Folder names must be class names from labels.txt. These photos are NEVER trained on
and NEVER used to choose thresholds or the best epoch: prepare_dataset.py --exclude
also removes any training image that is the same photo. evaluate.py (Keras) and
evaluate_tflite.py (the exact .tflite the app ships) report on them.

Photos are prepared like the app does (fasal_common.load_app_like).
"""

from __future__ import annotations

import csv
from collections import Counter
from pathlib import Path

import numpy as np

from fasal_common import (
    CLASSES, IMAGE_EXTS, UNKNOWN, UNKNOWN_INDEX, CROPS, app_decision, crop_of, load_app_like,
)


def list_web_test(root: str | Path):
    """Returns (paths, labels, ignored_folders). Unreadable files are checked later."""
    root = Path(root)
    paths, labels, ignored = [], [], []
    if not root.is_dir():
        return paths, np.asarray(labels, dtype=np.int64), ignored
    for folder in sorted(p for p in root.iterdir() if p.is_dir()):
        name = folder.name.strip().lower()
        if name not in CLASSES:
            ignored.append(folder.name)
            continue
        for f in sorted(folder.rglob("*")):
            if f.is_file() and f.suffix.lower() in IMAGE_EXTS:
                paths.append(str(f))
                labels.append(CLASSES.index(name))
    return paths, np.asarray(labels, dtype=np.int64), ignored


def load_images(paths: list[str]):
    """App-like float32 images; drops files Pillow cannot read. Returns (images, kept_index, bad)."""
    images, keep, bad = [], [], []
    for i, p in enumerate(paths):
        try:
            images.append(load_app_like(p))
            keep.append(i)
        except Exception as e:  # e.g. AVIF/HEIC without a decoder, or a broken download
            bad.append(f"{Path(p).name}: {e}")
    stacked = np.stack(images) if images else np.zeros((0, 224, 224, 3), np.float32)
    return stacked, np.asarray(keep, dtype=np.int64), bad


def score(paths, y: np.ndarray, probs: np.ndarray, tau: float, delta: float) -> dict:
    """Per-class and overall results, 7-way and as the app would answer."""
    rows, per_class = [], {}
    for p, yi, pr in zip(paths, y, probs):
        cls = CLASSES[yi]
        pred7 = int(pr.argmax())
        if yi == UNKNOWN_INDEX:  # must be rejected whichever crop is picked
            accepted = [app_decision(pr, crop, tau, delta)[0] for crop in CROPS]
            rows.append(dict(file=p, true=cls, crop="any", pred_7way=CLASSES[pred7], p_7way=float(pr.max()),
                             pred_crop_chosen="", p_crop_chosen="", app="ANSWERED (wrong)" if any(accepted) else "retake"))
            continue
        crop = crop_of(cls)
        ok, pred_m, p_m = app_decision(pr, crop, tau, delta)
        app = "retake" if not ok else ("ANSWERED correct" if pred_m == yi else "ANSWERED WRONG")
        rows.append(dict(file=p, true=cls, crop=crop, pred_7way=CLASSES[pred7], p_7way=float(pr.max()),
                         pred_crop_chosen=CLASSES[pred_m], p_crop_chosen=p_m, app=app))

    for cls in [c for c in CLASSES if any(r["true"] == c for r in rows)]:
        rs = [r for r in rows if r["true"] == cls]
        n = len(rs)
        if cls == UNKNOWN:
            per_class[cls] = dict(n=n, accuracy_7way=sum(r["pred_7way"] == cls for r in rs) / n,
                                  rejected=sum(r["app"] == "retake" for r in rs) / n)
            continue
        answered = [r for r in rs if r["app"].startswith("ANSWERED")]
        wrong = Counter(r["pred_crop_chosen"] for r in rs if r["pred_crop_chosen"] != cls)
        per_class[cls] = dict(
            n=n,
            accuracy_7way=sum(r["pred_7way"] == cls for r in rs) / n,
            accuracy_crop_chosen=sum(r["pred_crop_chosen"] == cls for r in rs) / n,
            app_answered=len(answered) / n,
            app_answered_correct=(sum(r["app"] == "ANSWERED correct" for r in answered) / len(answered))
            if answered else None,
            app_confident_wrong=sum(r["app"] == "ANSWERED WRONG" for r in rs),
            most_common_mistake=wrong.most_common(1)[0][0] if wrong else None,
        )
    leaf = [r for r in rows if r["true"] != UNKNOWN]
    answered = [r for r in leaf if r["app"].startswith("ANSWERED")]
    overall = dict(
        n=len(rows),
        leaf_photos=len(leaf),
        accuracy_7way=sum(r["pred_7way"] == r["true"] for r in rows) / len(rows) if rows else None,
        accuracy_crop_chosen=sum(r["pred_crop_chosen"] == r["true"] for r in leaf) / len(leaf) if leaf else None,
        mean_class_accuracy_crop_chosen=float(np.mean([v["accuracy_crop_chosen"] for c, v in per_class.items()
                                                       if c != UNKNOWN])) if leaf else None,
        app_answered=len(answered) / len(leaf) if leaf else None,
        app_answered_correct=sum(r["app"] == "ANSWERED correct" for r in answered) / len(answered) if answered else None,
        app_confident_wrong=sum(r["app"] == "ANSWERED WRONG" for r in leaf),
        tau=tau, delta=delta,
    )
    return dict(overall=overall, per_class=per_class, rows=rows)


def print_report(result: dict, title: str) -> None:
    def pct(x):
        return "  n/a" if x is None else f"{x * 100:5.1f}%"

    o = result["overall"]
    print(f"\n  {title}: {o['n']} photos (tau {o['tau']:.2f}, delta {o['delta']:.2f})")
    print(f"  {'class':<26}{'n':>5}{'7-way':>8}{'crop chosen':>13}{'app answers':>13}"
          f"{'of which right':>16}{'confident wrong':>17}  most common mistake")
    for cls, v in result["per_class"].items():
        if cls == UNKNOWN:
            print(f"  {cls:<26}{v['n']:>5}{pct(v['accuracy_7way']):>8}{'':>13}"
                  f"{'rejected ' + pct(v['rejected']):>13}")
            continue
        print(f"  {cls:<26}{v['n']:>5}{pct(v['accuracy_7way']):>8}{pct(v['accuracy_crop_chosen']):>13}"
              f"{pct(v['app_answered']):>13}{pct(v['app_answered_correct']):>16}{v['app_confident_wrong']:>17}"
              f"  {v['most_common_mistake'] or ''}")
    print(f"  {'ALL leaf photos':<26}{o['leaf_photos']:>5}{pct(o['accuracy_7way']):>8}"
          f"{pct(o['accuracy_crop_chosen']):>13}{pct(o['app_answered']):>13}{pct(o['app_answered_correct']):>16}"
          f"{o['app_confident_wrong']:>17}")


def write_outputs(result: dict, run: Path, prefix: str, y: np.ndarray, probs: np.ndarray, title: str) -> None:
    """<prefix>_predictions.csv (one row per photo) and <prefix>_confusion.png (crop chosen)."""
    with open(run / f"{prefix}_predictions.csv", "w", newline="", encoding="utf-8") as f:
        w = csv.DictWriter(f, fieldnames=list(result["rows"][0].keys()))
        w.writeheader()
        for r in result["rows"]:
            w.writerow({k: (f"{v:.3f}" if isinstance(v, float) else v) for k, v in r.items()})

    import matplotlib

    matplotlib.use("Agg")
    import matplotlib.pyplot as plt
    import seaborn as sns

    present = sorted(set(y.tolist()))
    preds = np.array([CLASSES.index(r["pred_crop_chosen"]) if r["pred_crop_chosen"] else int(p.argmax())
                      for r, p in zip(result["rows"], probs)])
    cm = np.zeros((len(present), len(CLASSES)), dtype=int)
    for yi, pi in zip(y, preds):
        cm[present.index(yi), pi] += 1
    norm = cm / np.maximum(cm.sum(1, keepdims=True), 1)
    annot = np.array([[f"{n}\n{p:.0%}" if n else "" for n, p in zip(rn, rp)] for rn, rp in zip(cm, norm)])
    fig, ax = plt.subplots(figsize=(10, 1.1 * len(present) + 2))
    sns.heatmap(norm, annot=annot, fmt="", cmap="Oranges", vmin=0, vmax=1, cbar=False,
                xticklabels=CLASSES, yticklabels=[CLASSES[i] for i in present], ax=ax)
    ax.set_xlabel("predicted (crop chosen, like the app)")
    ax.set_ylabel("true")
    ax.set_title(title)
    plt.setp(ax.get_xticklabels(), rotation=30, ha="right")
    fig.tight_layout()
    fig.savefig(run / f"{prefix}_confusion.png", dpi=130)
    plt.close(fig)


def summary_without_rows(result: dict) -> dict:
    return {k: v for k, v in result.items() if k != "rows"}
