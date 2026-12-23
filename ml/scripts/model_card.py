"""Step 7: write model_card.md from the JSON files the other steps produced.

Usage:
  python model_card.py --run <run folder>
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from fasal_common import CLASSES, IMG_SIZE, read_json  # noqa: E402


def pct(x) -> str:
    return "n/a" if x is None else f"{x * 100:.1f}%"


def num(x, digits=3) -> str:
    return "n/a" if x is None else f"{x:.{digits}f}"


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--run", required=True)
    args = ap.parse_args()
    run = Path(args.run)

    ds = read_json(run / "dataset_summary.json", {})
    cfg = read_json(run / "train_config.json", {})
    m = read_json(run / "metrics.json", {})
    tfl = read_json(run / "tflite_metrics.json", {})
    meta = read_json(run / "model_meta.json", {})
    th = read_json(run / "thresholds.json", {})
    test, cross = m.get("test", {}), m.get("test_cross", {})
    L = []
    w = L.append

    w("# Model card: Fasal Doctor leaf disease classifier\n")
    w(f"Run `{run.name}` · created {meta.get('created_utc', 'n/a')} · file `fasal_model.tflite` "
      f"({tfl.get('size_mb', 'n/a')} MB, sha256 `{meta.get('sha256', 'n/a')[:16]}...`)\n")

    w("## Intended use\n")
    w("On-device (offline) screening of a **single wheat or cotton leaf photo** taken by a farmer in Pakistan. "
      "The user first picks the crop; the app then considers only that crop's three classes plus `unknown`. "
      "Results are shown as a *likely* diagnosis with a disclaimer. It is a decision aid, not a replacement "
      "for an agriculture extension officer. **Out of scope:** other crops, other wheat/cotton diseases "
      "(e.g. stem rust, septoria, fusarium wilt), pests, whole-field or drone images, severity estimation.\n")

    w("## Classes (model output order = `labels.txt`)\n")
    w("| # | label | meaning |\n|---|---|---|")
    meaning = {
        "wheat_healthy": "healthy wheat leaf", "wheat_brown_rust": "wheat leaf (brown) rust, *Puccinia triticina*",
        "wheat_yellow_rust": "wheat stripe (yellow) rust, *Puccinia striiformis*",
        "cotton_healthy": "healthy cotton leaf", "cotton_leaf_curl": "cotton leaf curl virus disease (CLCuD)",
        "cotton_bacterial_blight": "cotton bacterial blight, *Xanthomonas citri* pv. *malvacearum*",
        "unknown": "not a wheat/cotton leaf, another plant, or a photo too blurry/dark to judge",
    }
    for i, c in enumerate(CLASSES):
        w(f"| {i} | `{c}` | {meaning.get(c, '')} |")
    w("")

    w("## Model and input contract (for the Android app)\n")
    inp = meta.get("input", {})
    w(f"- Architecture: {meta.get('architecture', 'MobileNetV3-Large')}; float16-quantised weights.")
    w(f"- Input: `float32[1, {IMG_SIZE}, {IMG_SIZE}, 3]`, RGB, raw **0–255** values (normalisation is inside the model).")
    w(f"- Preprocessing: {inp.get('preprocessing', 'EXIF rotate, centre-crop square, bilinear resize')}")
    w(f"- Output: `float32[1, {len(CLASSES)}]` softmax probabilities in `labels.txt` order.")
    w(f"- Decision rule: {meta.get('thresholds', {}).get('rule', '')}")
    w(f"- **τ (min confidence) = {num(th.get('tau'), 2)}, δ (min margin) = {num(th.get('delta'), 2)}** "
      f"(tuned on the validation set; also stored in `model_meta.json`).\n")

    w("## Training data\n")
    w("Public datasets only (no own field photos). Every source is listed below; licences are as shown on "
      "the source page and must be re-checked before publishing.\n")
    w("| source | role | label trust | licence | link |\n|---|---|---|---|---|")
    for s in ds.get("sources", []):
        w(f"| `{s['name']}` | {s['role']} | {s.get('label_trust', 1)} | {s.get('licence', '')} | {s.get('url', '')} |")
    w("")
    w("**Data hygiene**")
    w(f"- {ds.get('images_considered', 'n/a')} candidate images were loaded; "
      f"{ds.get('images_after_dedupe', 'n/a')} remained after perceptual-hash de-duplication "
      f"(pHash, Hamming distance ≤ {ds.get('hash_distance', 5)}, also matching rotated/mirrored copies). "
      "Sources were processed in label-trust order, so each photo is used once, from its most trusted source.")
    if ds.get("duplicate_label_conflicts"):
        w(f"- **Same photo with different labels** ({ds.get('label_clashes_total', 'n/a')} pairs): the label of the "
          "more trusted source was kept and the other copy dropped; on equal trust both copies were dropped. "
          "Examples: `label_clashes.jpg`, full list: `label_clashes.csv`.")
        for k, n in sorted(ds["duplicate_label_conflicts"].items(), key=lambda kv: -kv[1]):
            w(f"  - {n} × {k}")
    if ds.get("exclude_folders_images"):
        ex = ds.get("excluded_web_test_lookalikes", {})
        w(f"- The {ds['exclude_folders_images']} `web_test` photos were hashed first; "
          f"{sum(ex.values())} training-source images that were the same photo were removed "
          f"({ex if ex else 'none'}), so the web test is truly unseen.")
    if ds.get("max_source_share"):
        w(f"- Balancing: no source is more than {int(ds['max_source_share'] * 100)}% of a class (or 1/k + 5% when a "
          "class has only k < 3 sources); training also weights images so sources inside a class count more evenly.")
    w("- Split 70/15/15 (train/val/test), stratified by class and source, after de-duplication.")
    w("- `test_cross`: whole sources never seen in training (role `cross` above), as a stand-in for real field photos.")
    w(f"- `unknown` = other plants (PlantVillage), everyday objects/people (Natural Images) and "
      f"synthetic bad photos (heavy blur, very dark, washed out; {int(ds.get('synthetic_unknown_fraction', 0.2) * 100)}% "
      "of each split's unknown count).\n")
    counts = ds.get("counts", {})
    splits = [s for s in ("train", "val", "test", "test_cross") if s in counts]
    w("| class | " + " | ".join(splits) + " |\n|---|" + "---|" * len(splits))
    for c in CLASSES:
        w(f"| `{c}` | " + " | ".join(str(counts[s].get(c, 0)) for s in splits) + " |")
    w("| **total** | " + " | ".join(str(sum(counts[s].values())) for s in splits) + " |\n")

    w("## Training recipe\n")
    w(f"- MobileNetV3-Large, ImageNet weights, `include_preprocessing=True`, input {IMG_SIZE}×{IMG_SIZE}.")
    w(f"- Stage 1: frozen backbone, {cfg.get('stage1_epochs', 'n/a')} epochs, Adam LR {cfg.get('lr', 'n/a')}.")
    w(f"- Stage 2: top {int(cfg.get('fine_tune_fraction', 0.3) * 100)}% of the backbone unfrozen (BatchNorm frozen), "
      f"LR ×0.1, early stopping on validation macro-F1 (patience {cfg.get('patience', 'n/a')}); "
      f"{cfg.get('total_epochs', 'n/a')} epochs in total.")
    w(f"- Label smoothing {cfg.get('label_smoothing', 0.1)}, dropout {cfg.get('dropout', 0.3)}, batch {cfg.get('batch', 32)}, "
      "class-balanced sample weights.")
    w("- Augmentation: " + cfg.get("augmentation", "random crop/zoom (40–100% area), flips, 90° rotations, "
      "brightness/contrast/saturation/hue jitter, Gaussian blur (20%), JPEG re-compression (30%)") + ".")
    if cfg.get("source_balance") is not None:
        w(f"- Source balancing inside each class: weight ∝ (1 / images of that source)^{cfg['source_balance']}, "
          "clipped to 0.5–2×.")
    w(f"- Environment: TensorFlow {cfg.get('tensorflow', 'n/a')}, Keras {cfg.get('keras', 'n/a')}, Google Colab "
      f"free GPU; training took {cfg.get('minutes', 'n/a')} min. Best validation macro-F1 {num(cfg.get('best_val_macro_f1'))}.\n")

    w("## Results\n")
    w("| metric | test (in-distribution) | test_cross (unseen sources) |\n|---|---|---|")
    w(f"| images | {test.get('n', 'n/a')} | {cross.get('n', 'n/a')} |")
    w(f"| accuracy (7-way) | {pct(test.get('accuracy'))} | {pct(cross.get('accuracy'))} |")
    w(f"| **macro-F1** | **{num(test.get('macro_f1'))}** | **{num(cross.get('macro_f1'))}** |")
    w(f"| accuracy with crop chosen | {pct(test.get('masked_accuracy'))} | {pct(cross.get('masked_accuracy'))} |")
    ta, ca = test.get("app_mode", {}), cross.get("app_mode", {})
    w(f"| app: photos answered (coverage) | {pct(ta.get('coverage'))} | {pct(ca.get('coverage'))} |")
    w(f"| app: answers correct | {pct(ta.get('answer_accuracy'))} | {pct(ca.get('answer_accuracy'))} |")
    w(f"| app: bad photos / other plants wrongly accepted | {pct(ta.get('unknown_false_accept'))} | n/a |\n")
    target = "meets" if m.get("meets_target_macro_f1_92") else "does **not** meet"
    w(f"Target: macro-F1 ≥ 0.92 on the in-distribution test set → this model **{target}** it. "
      "The cross-dataset score is reported as is; it is expected to be lower because those photos come "
      "from other countries, cameras and backgrounds.\n")

    w("**Per class (test)**\n")
    w("| class | precision | recall | F1 | n |\n|---|---|---|---|---|")
    for c, pc in test.get("per_class", {}).items():
        w(f"| `{c}` | {pc['precision']:.3f} | {pc['recall']:.3f} | {pc['f1-score']:.3f} | {int(pc['support'])} |")
    w("")
    if cross.get("per_class"):
        w("**Per class (test_cross)**\n")
        w("| class | precision | recall | F1 | n |\n|---|---|---|---|---|")
        for c, pc in cross["per_class"].items():
            w(f"| `{c}` | {pc['precision']:.3f} | {pc['recall']:.3f} | {pc['f1-score']:.3f} | {int(pc['support'])} |")
        w("")
    w("Figures: `confusion_matrix_test.png`, `confusion_matrix_test_cross.png`, `web_test_confusion.png`, "
      "`training_curves.png`, `reliability_diagram.png`, `label_clashes.jpg`.\n")

    for split_name, split in (("test", test), ("test_cross", cross)):
        table = split.get("per_class_source", {})
        wheat = {c: v for c, v in table.items() if c.startswith("wheat_")}
        if not wheat:
            continue
        w(f"**Per-source accuracy, wheat classes ({split_name})**\n")
        w("| class | source | n | 7-way | crop chosen | most common mistake |\n|---|---|---|---|---|---|")
        for c, by_src in wheat.items():
            for src, v in by_src.items():
                w(f"| `{c}` | `{src}` | {v['n']} | {pct(v['accuracy_7way'])} | {pct(v['accuracy_crop_chosen'])} | "
                  f"{v['most_common_mistake'] or ''} |")
        w("")

    for label, wt in (("Keras", m.get("web_test")), ("TFLite (the file the app ships)", tfl.get("web_test"))):
        if not wt:
            continue
        o = wt["overall"]
        w(f"**web_test: internet photos collected by hand ({label})**\n")
        w(f"{o['n']} photos, never trained on and never used to tune anything; prepared exactly like the app "
          f"(τ {num(o['tau'], 2)}, δ {num(o['delta'], 2)}).\n")
        w("| class | n | 7-way | crop chosen | app answers | answers right | confident wrong | most common mistake |")
        w("|---|---|---|---|---|---|---|---|")
        for c, v in wt["per_class"].items():
            if c == "unknown":
                w(f"| `{c}` | {v['n']} | {pct(v['accuracy_7way'])} | | rejected {pct(v['rejected'])} | | | |")
                continue
            w(f"| `{c}` | {v['n']} | {pct(v['accuracy_7way'])} | {pct(v['accuracy_crop_chosen'])} | "
              f"{pct(v['app_answered'])} | {pct(v['app_answered_correct'])} | {v['app_confident_wrong']} | "
              f"{v['most_common_mistake'] or ''} |")
        w(f"| **all leaf photos** | {o['leaf_photos']} | {pct(o['accuracy_7way'])} | {pct(o['accuracy_crop_chosen'])} | "
          f"{pct(o['app_answered'])} | {pct(o['app_answered_correct'])} | {o['app_confident_wrong']} | |\n")

    w("**Calibration and robustness (test)**\n")
    w(f"- Expected calibration error (ECE, 15 bins): {num(m.get('calibration', {}).get('ece'))}")
    rob = m.get("robustness_test", {})
    if rob:
        w("- Accuracy under image changes: " + ", ".join(f"{k} {pct(v)}" for k, v in rob.items()))
    w("")

    w("## TFLite parity\n")
    t = tfl.get("test", {})
    w(f"- Interpreter: {tfl.get('interpreter', 'n/a')}; file size {tfl.get('size_mb', 'n/a')} MB (target ≤ 10 MB).")
    w(f"- Test accuracy: Keras {pct(t.get('keras_accuracy'))} vs TFLite {pct(t.get('tflite_accuracy'))} "
      f"(drop {t.get('accuracy_drop_points', 'n/a')} points; target ≤ 1) → **{'PASS' if t.get('passes_1pt_parity') else 'FAIL'}**.")
    w(f"- Top-1 agreement with Keras {pct(t.get('top1_agreement'))}; largest probability difference "
      f"{t.get('max_abs_prob_diff', 'n/a')}.")
    w(f"- With Pillow (Android-like) preprocessing: {pct(t.get('tflite_accuracy_pillow_preprocessing'))}.")
    w(f"- Median latency on the Colab CPU (2 threads): {t.get('median_ms_colab_cpu', 'n/a')} ms. "
      "Phone latency must be measured on the device (target < 300 ms on a mid-range phone).\n")

    w("## Limitations and risks\n")
    w("- No field photos from Pakistani farms were used; real photos (mixed backgrounds, several leaves, "
      "dust, glare) are harder. The cross-dataset numbers are the best available estimate of this gap.")
    w("- Some sources were photographed in labs or on plain backgrounds; the model may partly rely on background.")
    w("- Only 6 diseases/healthy classes. Any other disease may be forced into the closest class or `unknown`; "
      "the τ/δ rule and the crop chooser reduce, but do not remove, confident wrong answers.")
    w("- Brown rust and yellow rust can look alike on old or mixed infections; check the confusion matrix.")
    w("- Treatment advice shown by the app is generic and must be reviewed by an agriculture expert; the model "
      "output alone must never be used to decide pesticide use.")
    w("- `web_test` is small and hand-collected; it shows the direction of real-world performance, not a precise rate.\n")

    w("## Citations\n")
    for s in ds.get("sources", []):
        if s.get("citation"):
            w(f"- {s['citation']}")
    w("- Howard A. et al., Searching for MobileNetV3, ICCV 2019.")
    w("")

    (run / "model_card.md").write_text("\n".join(L), encoding="utf-8")
    print(f"Wrote {run / 'model_card.md'}")


if __name__ == "__main__":
    main()
