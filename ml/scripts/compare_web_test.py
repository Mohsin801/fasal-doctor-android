"""Compare several exported models on your web_test photos (e.g. v1 vs v2 for the report).

Each model is a folder holding fasal_model.tflite + model_meta.json (the app_assets
folder of a run). Every model uses its OWN thresholds from
model_meta.json, exactly like the app would with that model.

  python compare_web_test.py --web-test web_test \
      --model v1=<v1 app_assets folder> --model v2=app/src/main/assets --out docs/ml/v2

Writes <out>/web_test_v1_vs_v2.md (tables), .json (numbers) and .csv (one row per photo
per model). Besides the normal app rule it also reports the "wheat rust" safety rule the
app uses since Phase 3b: when the top wheat answer is a rust and either the other rust is
the runner-up or confidence is below RUST_SURE (0.85), the app shows "Wheat rust (likely X)"
with combined rust advice instead of one confident rust name.
"""

from __future__ import annotations

import argparse
import csv
import json
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from fasal_common import CLASSES, UNKNOWN_INDEX, crop_indices  # noqa: E402
from web_test import list_web_test, load_images, score  # noqa: E402

RUSTS = ("wheat_brown_rust", "wheat_yellow_rust")
RUST_SURE = 0.85  # keep equal to ClassificationPolicy.RUST_SURE_CONFIDENCE in the app


def rust_outcome(probs: np.ndarray, true: str, tau: float, delta: float) -> str:
    """What the app shows for a wheat photo under the rust safety rule."""
    idx = crop_indices("wheat")
    p = probs[idx].astype(np.float64)
    p = p / p.sum()
    order = np.argsort(-p)
    top, second = CLASSES[idx[order[0]]], CLASSES[idx[order[1]]]
    p_top = p[order[0]]
    if idx[order[0]] == UNKNOWN_INDEX or p_top < tau or p_top - p[order[1]] < delta:
        return "retake"
    if top in RUSTS and (second in RUSTS or p_top < RUST_SURE):
        return "wheat rust (combined advice)" if true in RUSTS else "WRONG: wheat rust"
    return "correct" if top == true else f"WRONG: {top}"


def run_model(folder: Path, images: np.ndarray) -> tuple[np.ndarray, dict]:
    from evaluate_tflite import make_interpreter, run_tflite

    meta = json.loads((folder / "model_meta.json").read_text(encoding="utf-8"))
    assert meta["labels"] == CLASSES, f"{folder}: labels differ from CLASSES"
    interp, _ = make_interpreter(folder / meta.get("model_file", "fasal_model.tflite"))
    probs, _ = run_tflite(interp, images)
    return probs, meta


def pct(x) -> str:
    return "n/a" if x is None else f"{x * 100:.1f}%"


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--web-test", required=True)
    ap.add_argument("--model", action="append", required=True, help="name=folder (repeat)")
    ap.add_argument("--out", required=True)
    ap.add_argument("--prefix", default="web_test_v1_vs_v2")
    args = ap.parse_args()

    paths, y, ignored = list_web_test(args.web_test)
    if ignored:
        print("ignored folders (not class names):", ignored)
    images, keep, bad = load_images(paths)
    for b in bad:
        print("unreadable:", b)
    paths, y = [paths[i] for i in keep], y[keep]
    print(f"{len(paths)} photos")

    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    results, csv_rows = {}, []
    for spec in args.model:
        name, folder = spec.split("=", 1)
        probs, meta = run_model(Path(folder), images)
        tau, delta = meta["thresholds"]["min_confidence"], meta["thresholds"]["min_margin"]
        r = score(paths, y, probs, tau, delta)
        rust = {}
        for cls in ("wheat_healthy",) + RUSTS:
            rows = [(p, pr) for p, yi, pr in zip(paths, y, probs) if CLASSES[yi] == cls]
            if not rows:
                continue
            outcomes = [rust_outcome(pr, cls, tau, delta) for _, pr in rows]
            rust[cls] = {o: outcomes.count(o) for o in sorted(set(outcomes))}
            rust[cls]["n"] = len(rows)
        for row, pr in zip(r["rows"], probs):
            rr = dict(model=name, **{k: v for k, v in row.items()})
            rr["file"] = Path(row["file"]).parent.name + "/" + Path(row["file"]).name
            rr["with_rust_rule"] = rust_outcome(pr, row["true"], tau, delta) if row["crop"] == "wheat" else ""
            csv_rows.append(rr)
        results[name] = dict(version=meta.get("version"), sha256=meta.get("sha256"), created_utc=meta.get("created_utc"),
                             tau=tau, delta=delta, overall=r["overall"], per_class=r["per_class"], rust_rule=rust)

    names = list(results)
    md = [f"# web_test: {' vs '.join(names)}\n",
          f"{len(paths)} internet photos collected by hand (never trained on). Each model uses its own "
          "thresholds from its model_meta.json, and photos are prepared like the app does.\n"]
    md.append("| model | created (UTC) | τ | δ | sha256 |\n|---|---|---|---|---|")
    for n in names:
        v = results[n]
        md.append(f"| {n} | {v['created_utc']} | {v['tau']:.2f} | {v['delta']:.2f} | `{(v['sha256'] or '')[:12]}` |")
    md.append("\n**Accuracy with the crop chosen (what the farmer picks in the app)**\n")
    md.append("| class | n | " + " | ".join(names) + " |\n|---|---|" + "---|" * len(names))
    classes = [c for c in CLASSES if c in results[names[0]]["per_class"]]
    for c in classes:
        n = results[names[0]]["per_class"][c]["n"]
        md.append(f"| `{c}` | {n} | " + " | ".join(pct(results[m]["per_class"][c].get("accuracy_crop_chosen"))
                                                    for m in names) + " |")
    md.append(f"| **all photos** | {results[names[0]]['overall']['leaf_photos']} | " +
              " | ".join(f"**{pct(results[m]['overall']['accuracy_crop_chosen'])}**" for m in names) + " |")
    md.append(f"| mean of classes | | " + " | ".join(pct(results[m]['overall']['mean_class_accuracy_crop_chosen'])
                                                      for m in names) + " |")

    md.append("\n**What the app does (normal rule: answer only if p ≥ τ and margin ≥ δ)**\n")
    md.append("| class | model | app answers | answers right | confident wrong | most common mistake |\n"
              "|---|---|---|---|---|---|")
    for c in classes:
        for m in names:
            v = results[m]["per_class"][c]
            md.append(f"| `{c}` | {m} | {pct(v['app_answered'])} | {pct(v['app_answered_correct'])} | "
                      f"{v['app_confident_wrong']} | {v['most_common_mistake'] or ''} |")
    for m in names:
        o = results[m]["overall"]
        md.append(f"| **all** | {m} | {pct(o['app_answered'])} | {pct(o['app_answered_correct'])} | "
                  f"{o['app_confident_wrong']} | |")

    md.append(f"\n**Wheat with the rust safety rule** (rust on top and the other rust runner-up, or p < {RUST_SURE}: "
              "show \"Wheat rust (likely X)\" with combined rust advice)\n")
    md.append("| class | model | n | correct | wheat rust (combined advice) | retake | wrong |\n|---|---|---|---|---|---|---|")
    for c in ("wheat_healthy",) + RUSTS:
        for m in names:
            v = results[m]["rust_rule"].get(c)
            if not v:
                continue
            wrong = {k: n for k, n in v.items() if k.startswith("WRONG")}
            wrong_txt = ", ".join(f"{n} × {k[7:]}" for k, n in wrong.items()) or "0"
            md.append(f"| `{c}` | {m} | {v['n']} | {v.get('correct', 0)} | {v.get('wheat rust (combined advice)', 0)} | "
                      f"{v.get('retake', 0)} | {wrong_txt} |")

    (out / f"{args.prefix}.md").write_text("\n".join(md) + "\n", encoding="utf-8")
    (out / f"{args.prefix}.json").write_text(json.dumps(results, indent=1), encoding="utf-8")
    with open(out / f"{args.prefix}.csv", "w", newline="", encoding="utf-8") as f:
        w = csv.DictWriter(f, fieldnames=list(csv_rows[0].keys()))
        w.writeheader()
        for r in csv_rows:
            w.writerow({k: (f"{v:.3f}" if isinstance(v, float) else v) for k, v in r.items()})
    print("\n".join(md))
    print(f"\nSaved {out / args.prefix}.md / .json / .csv")


if __name__ == "__main__":
    main()
