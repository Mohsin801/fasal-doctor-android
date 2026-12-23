"""Step 2: turn the raw downloads into a clean, de-duplicated, balanced, split dataset.

  1. Map      every image's folder name to one of the 7 classes (rules in sources.py).
  2. Load     up to max_per_class images per (source, class); fix EXIF rotation,
              resize so the shorter side is 256 px, save as JPEG, perceptual-hash it.
  3. Exclude  images that look like any image in --exclude (the web_test folder), so
              the web test is never trained on, not even through a Kaggle copy.
  4. Dedupe   with perceptual hashes (pHash, Hamming distance <= 5, rotation/mirror
              aware). Sources are processed in label-trust order (sources.py): when the
              same photo has DIFFERENT labels in two sources, the more trusted label
              wins and the other copy is dropped; on equal trust both are dropped.
              Clashing pairs are saved as label_clashes.jpg / label_clashes.csv.
  5. Balance  per-source cap, then no source may exceed --max-source-share of a class,
              then each class is capped at --max-per-class.
  6. Split    70/15/15 (train/val/test), stratified by class AND source, so every
              source is in the test set (needed for per-source accuracy).
              "cross" sources are held out whole as test_cross.
  7. Add      synthetic "unknown" images (heavy blur, very dark, washed-out) made
              from leaf images of the same split.

Output: <data_dir>/{train,val,test,test_cross}/<class>/<source>__<name>.jpg
        <data_dir>/dataset_summary.json, mapping_report.csv, label_clashes.{jpg,csv}

Usage:
  python prepare_dataset.py --raw /content/work/raw --out /content/work/data \
      [--exclude /content/drive/MyDrive/FasalDoctor-ML/web_test]
"""

from __future__ import annotations

import argparse
import csv
import os
import random
import re
import shutil
import sys
import time
from collections import Counter, defaultdict
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageEnhance, ImageFilter, ImageOps

sys.path.insert(0, str(Path(__file__).resolve().parent))
from fasal_common import (  # noqa: E402
    CLASSES, DATASET_VERSION, IMAGE_EXTS, SEED, STORE_SHORT_SIDE, UNKNOWN, banner, crop_of, write_json,
)
from sources import IGNORE_FOLDER_WORDS, SOURCES  # noqa: E402

HASH_DISTANCE = 5  # pHash bits that may differ for two images to count as duplicates
MIN_SIDE = 64      # smaller images are thrown away
MIN_STRATUM = 8    # (class, source) groups smaller than this are stratified by class only


# ------------------------------------------------------------- mapping ---
def normalise(name: str) -> str:
    return " ".join(re.sub(r"[^a-z0-9]+", " ", name.lower()).split())


def match_rules(folders: list[str], rules) -> tuple[bool, str | None, str | None]:
    """Return (matched, class_or_None, deciding_folder). Deepest folder first."""
    for folder in reversed(folders):
        norm = normalise(folder)
        padded = f" {norm} "
        for phrase, cls in rules:
            if phrase == "*":
                hit = True
            elif phrase.startswith("="):
                hit = norm == normalise(phrase[1:])
            else:
                hit = f" {normalise(phrase)} " in padded
            if hit:
                return True, cls, folder
    return False, None, None


def scan_source(src: dict, raw_dir: Path):
    """Walk one source folder. Returns (items, report_rows)."""
    root = raw_dir / src["name"]
    items = defaultdict(list)            # class -> [path]
    report = Counter()                   # (folder, class or status) -> count
    if not root.exists():
        return items, report
    skip = {normalise(f) for f in src.get("skip_folders", [])}
    for dirpath, dirnames, filenames in os.walk(root):
        dirnames.sort()
        rel = Path(dirpath).relative_to(root)
        folders = list(rel.parts)
        n_images = sum(1 for f in filenames if Path(f).suffix.lower() in IMAGE_EXTS)
        if any(w in normalise(f) or w in f.lower() for f in folders for w in IGNORE_FOLDER_WORDS):
            if n_images:
                report[(str(rel), "ignored (augmented copy)")] += n_images
            continue
        if any(normalise(f) in skip for f in folders):
            if n_images:
                report[(str(rel), "ignored (skip_folders)")] += n_images
            continue
        images = sorted(f for f in filenames if Path(f).suffix.lower() in IMAGE_EXTS)
        if not images:
            continue
        matched, cls, _ = match_rules(folders, src["rules"])
        status = cls if cls else ("skipped by rule" if matched else "UNMAPPED")
        report[(str(rel), status)] += len(images)
        if cls:
            items[cls].extend(str(Path(dirpath) / f) for f in images)
    return items, report


# ---------------------------------------------------------- processing ---
def hash_variants(img: Image.Image) -> list[int]:
    """pHash of the image and its 7 rotations/mirrors, as 64-bit ints."""
    import imagehash

    small = img.convert("L").resize((64, 64), Image.Resampling.BILINEAR)
    ops = [None, Image.Transpose.ROTATE_90, Image.Transpose.ROTATE_180, Image.Transpose.ROTATE_270,
           Image.Transpose.FLIP_LEFT_RIGHT, Image.Transpose.FLIP_TOP_BOTTOM,
           Image.Transpose.TRANSPOSE, Image.Transpose.TRANSVERSE]
    out = []
    for op in ops:
        h = imagehash.phash(small if op is None else small.transpose(op))
        out.append(int.from_bytes(np.packbits(h.hash.flatten()).tobytes(), "big"))
    return out


def load_rgb(path: str, short_side: int) -> Image.Image:
    img = Image.open(path)
    if img.format == "JPEG":
        img.draft("RGB", (short_side * 2, short_side * 2))  # fast reduced-size decode
    img = ImageOps.exif_transpose(img)
    if img.mode in ("RGBA", "LA", "P"):
        img = img.convert("RGBA")
        bg = Image.new("RGB", img.size, (255, 255, 255))
        bg.paste(img, mask=img.getchannel("A"))
        img = bg
    else:
        img = img.convert("RGB")
    w, h = img.size
    scale = short_side / min(w, h)
    if scale < 1:
        img = img.resize((max(1, round(w * scale)), max(1, round(h * scale))), Image.Resampling.LANCZOS)
    return img


def process_one(job):
    """Worker: load, resize, hash and stage one image. Returns a record or None."""
    idx, path, source, cls, stage_dir = job
    try:
        img = load_rgb(path, STORE_SHORT_SIDE)
        if min(img.size) < MIN_SIDE:
            return None
        hashes = hash_variants(img)
        out = Path(stage_dir) / f"{idx:07d}.jpg"
        img.save(out, "JPEG", quality=93)
        stem = re.sub(r"[^A-Za-z0-9_-]+", "_", Path(path).stem)[:60]
        return dict(idx=idx, path=path, source=source, cls=cls, staged=str(out), stem=stem, hashes=hashes)
    except Exception as e:  # corrupt or unreadable file
        return dict(idx=idx, error=f"{path}: {e}")


def hash_folder(folder: Path) -> tuple[np.ndarray, int]:
    """Canonical pHashes of every image below folder (for --exclude). Returns (hashes, unreadable)."""
    hashes, bad = [], 0
    for f in sorted(folder.rglob("*")):
        if f.is_file() and f.suffix.lower() in IMAGE_EXTS:
            try:
                hashes.append(hash_variants(load_rgb(str(f), STORE_SHORT_SIDE))[0])
            except Exception:
                bad += 1
    return np.array(hashes, dtype=np.uint64), bad


# -------------------------------------------------------------- dedupe ---
if hasattr(np, "bitwise_count"):
    def popcount(x: np.ndarray) -> np.ndarray:
        return np.bitwise_count(x)
else:  # numpy < 2.0
    _LUT = np.array([bin(i).count("1") for i in range(256)], dtype=np.uint8)

    def popcount(x: np.ndarray) -> np.ndarray:
        return _LUT[x.view(np.uint8)].reshape(*x.shape, 8).sum(-1)


def min_distance(variants: np.ndarray, table: np.ndarray) -> np.ndarray:
    """For each row of table: smallest Hamming distance to any of the 8 variants."""
    return popcount(table[:, None] ^ variants[None, :]).min(axis=1)


def dedupe(records: list[dict], trust: dict[str, int]):
    """Greedy, in the given (trust) order: keep a record unless it is within
    HASH_DISTANCE of a kept one. Label clashes are resolved by label trust."""
    kept, kept_hash = [], np.zeros(len(records), dtype=np.uint64)
    removed_kept: set[int] = set()
    dup_same, clash_counts, clashes = Counter(), Counter(), []
    for rec in records:
        variants = np.array(rec["hashes"], dtype=np.uint64)
        n = len(kept)
        if n:
            dist = min_distance(variants, kept_hash[:n])
            j = int(dist.argmin())
            if dist[j] <= HASH_DISTANCE:
                other = kept[j]
                if other["cls"] == rec["cls"]:
                    dup_same[rec["source"]] += 1
                else:
                    if trust[other["source"]] > trust[rec["source"]]:
                        outcome = f"kept {other['source']} label"
                    else:  # equal trust: we cannot tell which label is right
                        outcome = "both dropped (equal trust)"
                        removed_kept.add(j)
                    key = f"{rec['source']}:{rec['cls']} = {other['source']}:{other['cls']}"
                    clash_counts[f"{key} -> {outcome}"] += 1
                    clashes.append(dict(kept=other, dropped=rec, distance=int(dist[j]), outcome=outcome))
                continue
        kept_hash[n] = variants[0]
        kept.append(rec)
    final = [r for i, r in enumerate(kept) if i not in removed_kept]
    return final, dup_same, clash_counts, clashes


def save_clash_report(clashes: list[dict], out_dir: Path, max_rows: int = 36) -> None:
    """label_clashes.csv (all) and label_clashes.jpg (a sample; each row = one photo in two sources)."""
    if not clashes:
        return
    with open(out_dir / "label_clashes.csv", "w", newline="", encoding="utf-8") as f:
        w = csv.writer(f)
        w.writerow(["outcome", "hash_distance", "kept_source", "kept_label", "kept_file",
                    "other_source", "other_label", "other_file"])
        for c in clashes:
            k, d = c["kept"], c["dropped"]
            w.writerow([c["outcome"], c["distance"], k["source"], k["cls"], k["path"],
                        d["source"], d["cls"], d["path"]])

    rng = random.Random(SEED)
    sample = rng.sample(clashes, min(max_rows, len(clashes)))
    tile, cap = 180, 50
    sheet = Image.new("RGB", (tile * 2 + 12, len(sample) * (tile + cap)), "white")
    draw = ImageDraw.Draw(sheet)
    for row, c in enumerate(sample):
        y = row * (tile + cap)
        both = c["outcome"].startswith("both")
        for col, rec in enumerate((c["kept"], c["dropped"])):
            x = col * (tile + 12)
            try:
                with Image.open(rec["staged"]) as im:
                    sheet.paste(ImageOps.fit(im.convert("RGB"), (tile, tile)), (x, y))
            except OSError:
                pass
            kept = col == 0 and not both
            draw.text((x + 2, y + tile + 2), f"{rec['source']}", fill="black")
            draw.text((x + 2, y + tile + 16), f"{rec['cls']}", fill="darkgreen" if kept else "darkred")
            draw.text((x + 2, y + tile + 30), "KEPT" if kept else "dropped", fill="darkgreen" if kept else "darkred")
    sheet.save(out_dir / "label_clashes.jpg", quality=85)


# ----------------------------------------------------------- balancing ---
def cap_source_share(groups: dict[str, list], share: float) -> dict[str, list]:
    """Trim the biggest sources so none is more than `share` of the class.
    With k sources the share can't be below 1/k, so 1/k + 0.05 is used then."""
    k = len(groups)
    if k <= 1:
        return groups
    share = max(share, 1.0 / k + 0.05)
    sizes = {s: len(v) for s, v in groups.items()}
    cap = max(sizes.values())
    while cap > 1 and cap > share * sum(min(n, cap) for n in sizes.values()):
        cap -= max(1, cap // 100)
    return {s: v[:cap] for s, v in groups.items()}


def strat_keys(recs: list[dict], min_n: int) -> list[str]:
    """class|source, or just class for (class, source) groups with fewer than min_n images."""
    counts = Counter((r["cls"], r["source"]) for r in recs)
    return [f"{r['cls']}|{r['source']}" if counts[(r["cls"], r["source"])] >= min_n else r["cls"] for r in recs]


# ---------------------------------------------------------- synthetic ---
def make_bad_photo(img: Image.Image, rng: random.Random) -> Image.Image:
    kind = rng.choice(["blur", "blur", "dark", "washed"])
    if kind == "blur":
        return img.filter(ImageFilter.GaussianBlur(radius=rng.uniform(7, 14)))
    if kind == "dark":
        return ImageEnhance.Brightness(img).enhance(rng.uniform(0.04, 0.12))
    washed = ImageEnhance.Brightness(img).enhance(rng.uniform(2.6, 3.5))
    return washed.filter(ImageFilter.GaussianBlur(radius=rng.uniform(2, 5)))


# ---------------------------------------------------------------- main ---
def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--raw", required=True, help="folder with one sub-folder per source")
    ap.add_argument("--out", required=True, help="output data folder (will be replaced)")
    ap.add_argument("--max-per-class", type=int, default=1800, help="cap per class after dedupe")
    ap.add_argument("--max-source-share", type=float, default=0.40,
                    help="no source may be more than this share of a class (after dedupe)")
    ap.add_argument("--cross-max-per-class", type=int, default=500)
    ap.add_argument("--exclude", nargs="*", default=[],
                    help="folders whose images (and look-alikes) must never be used, e.g. web_test")
    ap.add_argument("--synthetic-unknown", type=float, default=0.20,
                    help="synthetic bad-photo images, as a fraction of each split's unknown count")
    ap.add_argument("--workers", type=int, default=os.cpu_count() or 2)
    args = ap.parse_args()

    rng = random.Random(SEED)
    raw, out = Path(args.raw), Path(args.out)
    stage = out.parent / (out.name + "_staging")
    for p in (out, stage):
        if p.exists():
            shutil.rmtree(p)
    stage.mkdir(parents=True)
    t0 = time.time()
    src_by_name = {s["name"]: s for s in SOURCES}
    trust = {s["name"]: int(s.get("label_trust", 1)) for s in SOURCES}

    # 1. map folders -> classes ---------------------------------------------
    banner("1/7  Mapping folders to classes")
    jobs, report_rows = [], []
    for src in SOURCES:
        items, report = scan_source(src, raw)
        for (folder, status), n in sorted(report.items()):
            report_rows.append((src["name"], folder, status, n))
        if not (raw / src["name"]).exists():
            print(f"  {src['name']:<18} not downloaded, skipped")
            continue
        found = {c: len(v) for c, v in items.items()}
        print(f"  {src['name']:<18} [{src['role']:<5} trust {trust[src['name']]}] "
              f"{found if found else '0 mapped images  <-- check UNMAPPED folders below'}")
        for cls, paths in items.items():
            rng.shuffle(paths)
            # take extra because some will be duplicates or excluded
            for p in paths[: int(src["max_per_class"] * 1.5)]:
                jobs.append((len(jobs), p, src["name"], cls, str(stage)))

    with open(out.parent / "mapping_report.csv", "w", newline="", encoding="utf-8") as f:
        w = csv.writer(f)
        w.writerow(["source", "folder", "class_or_status", "images"])
        w.writerows(report_rows)
    unmapped = [r for r in report_rows if r[2] == "UNMAPPED"]
    if unmapped:
        print("\n  UNMAPPED folders (images ignored; add a rule in sources.py if they belong to a class):")
        for s, folder, _, n in unmapped[:40]:
            print(f"    {s:<18} {n:6d}  {folder}")
        if len(unmapped) > 40:
            print(f"    ... {len(unmapped) - 40} more in mapping_report.csv")

    # 2. load / resize / hash ------------------------------------------------
    banner(f"2/7  Loading, resizing and hashing {len(jobs)} images with {args.workers} workers")
    records, too_small, errors = [], 0, []
    with ProcessPoolExecutor(max_workers=args.workers) as pool:
        for i, rec in enumerate(pool.map(process_one, jobs, chunksize=32), 1):
            if i % 2000 == 0:
                print(f"  {i}/{len(jobs)}  ({(time.time() - t0) / 60:.1f} min)", flush=True)
            if rec is None:
                too_small += 1
            elif "error" in rec:
                errors.append(rec["error"])
            else:
                records.append(rec)
    print(f"  loaded {len(records)}, too small {too_small}, unreadable {len(errors)}")
    for e in errors[:5]:
        print(f"    e.g. {e}")

    # 3. never train on the web test (or look-alikes of it) ----------------
    banner("3/7  Removing look-alikes of the --exclude folders (web_test)")
    excluded = Counter()
    excl_images = 0
    for folder in args.exclude:
        folder = Path(folder)
        if not folder.is_dir():
            print(f"  {folder}: not found, nothing to exclude")
            continue
        table, bad = hash_folder(folder)
        excl_images += len(table)
        print(f"  {folder}: {len(table)} images hashed ({bad} unreadable)")
        if not len(table):
            continue
        keep = []
        for rec in records:
            if min_distance(np.array(rec["hashes"], dtype=np.uint64), table).min() <= HASH_DISTANCE:
                excluded[rec["source"]] += 1
            else:
                keep.append(rec)
        records = keep
    if excluded:
        for s, n in excluded.most_common():
            print(f"    removed from {s:<18} {n}  (same photo as a web_test image)")
    elif args.exclude:
        print("  no training image matched a web_test image")

    # 4. dedupe in label-trust order ------------------------------------------
    banner("4/7  Removing duplicates and resolving label clashes (pHash, rotation/mirror aware)")
    role_rank = {"train": 0, "cross": 1}
    records.sort(key=lambda r: (-trust[r["source"]], role_rank[src_by_name[r["source"]]["role"]], r["idx"]))
    before = len(records)
    records, dup_same, clash_counts, clashes = dedupe(records, trust)
    print(f"  kept {len(records)} of {before}")
    for s, n in dup_same.most_common():
        print(f"    duplicates dropped from {s:<18} {n}")
    if clash_counts:
        print("  Same photo, different label (first = dropped copy, second = copy compared with):")
        for k, n in clash_counts.most_common():
            print(f"    {n:5d}  {k}")
        save_clash_report(clashes, out.parent)
        print(f"  Look at {out.parent / 'label_clashes.jpg'}: each row is one photo found in two sources "
              "(KEPT / dropped under each copy).")

    # 5. per-source cap, source share cap, per-class cap --------------------
    banner(f"5/7  Balancing (no source above {args.max_source_share:.0%} of a class)")
    by_cls_src = defaultdict(lambda: defaultdict(list))
    for r in records:
        by_cls_src[r["cls"]][r["source"]].append(r)
    in_dist, cross = defaultdict(list), defaultdict(list)
    per_class_source = {}
    for c in CLASSES:
        train_groups, cross_groups = {}, {}
        for s, recs in by_cls_src.get(c, {}).items():
            rng.shuffle(recs)
            recs = recs[: src_by_name[s]["max_per_class"]]
            (cross_groups if src_by_name[s]["role"] == "cross" else train_groups)[s] = recs
        train_groups = cap_source_share(train_groups, args.max_source_share)
        pool = [r for recs in train_groups.values() for r in recs]
        rng.shuffle(pool)
        in_dist[c] = pool[: args.max_per_class]
        cpool = [r for recs in cross_groups.values() for r in recs]
        rng.shuffle(cpool)
        cross[c] = cpool[: args.cross_max_per_class]
        per_class_source[c] = dict(Counter(r["source"] for r in in_dist[c]).most_common())
        total = max(len(in_dist[c]), 1)
        shares = ", ".join(f"{s} {n} ({n / total:.0%})" for s, n in per_class_source[c].items())
        print(f"  {c:<24} {len(in_dist[c]):5d}  cross {len(cross[c]):4d}   {shares}")
    missing = [c for c in CLASSES if not in_dist.get(c)]
    if missing:
        sys.exit(f"\n! No training images for {missing}. Check the downloads and sources.py rules.")

    # 6. split ---------------------------------------------------------------
    banner("6/7  Splitting 70/15/15 (stratified by class and source) and writing files")
    from sklearn.model_selection import train_test_split

    flat = [r for c in CLASSES for r in in_dist[c]]
    train, rest = train_test_split(flat, test_size=0.30, stratify=strat_keys(flat, MIN_STRATUM),
                                   random_state=SEED)
    val, test = train_test_split(rest, test_size=0.50, stratify=strat_keys(rest, 2), random_state=SEED)
    splits = {"train": train, "val": val, "test": test, "test_cross": [r for c in cross for r in cross[c]]}

    counts = {s: Counter() for s in splits}
    sources_per_split = {s: Counter() for s in splits}
    class_source_per_split = {s: defaultdict(Counter) for s in splits}
    for split, recs in splits.items():
        for r in recs:
            dest = out / split / r["cls"]
            dest.mkdir(parents=True, exist_ok=True)
            shutil.move(r["staged"], dest / f"{r['source']}__{r['stem']}_{r['idx']}.jpg")
            counts[split][r["cls"]] += 1
            sources_per_split[split][r["source"]] += 1
            class_source_per_split[split][r["cls"]][r["source"]] += 1

    # 7. synthetic unknowns --------------------------------------------------
    banner("7/7  Adding synthetic bad-photo images to 'unknown'")
    for split in ("train", "val", "test"):
        leaves = [r for r in splits[split] if r["cls"] != UNKNOWN]
        n = min(int(counts[split][UNKNOWN] * args.synthetic_unknown), len(leaves))
        dest = out / split / UNKNOWN
        for i, r in enumerate(rng.sample(leaves, n)):
            src_file = out / split / r["cls"] / f"{r['source']}__{r['stem']}_{r['idx']}.jpg"
            with Image.open(src_file) as img:
                make_bad_photo(img.convert("RGB"), rng).save(dest / f"synthetic__{r['idx']}_{i}.jpg", quality=90)
        counts[split][UNKNOWN] += n
        sources_per_split[split]["synthetic"] += n
        class_source_per_split[split][UNKNOWN]["synthetic"] += n
        print(f"  {split:<5} +{n}")
    shutil.rmtree(stage, ignore_errors=True)

    # summary ----------------------------------------------------------------
    banner("Dataset summary (images per class)")
    print(f"  {'class':<26}" + "".join(f"{s:>11}" for s in splits))
    for c in CLASSES:
        print(f"  {c:<26}" + "".join(f"{counts[s][c]:>11}" for s in splits))
    print(f"  {'TOTAL':<26}" + "".join(f"{sum(counts[s].values()):>11}" for s in splits))
    small = [c for c in CLASSES if counts["train"][c] < 400]
    if small:
        print(f"\n  Note: few training images for {small}. Class weights will help, "
              "but adding the optional SAR-CLD-2024 zip (README step 4) is recommended.")

    summary = dict(
        dataset_version=DATASET_VERSION,
        classes=CLASSES,
        counts={s: dict(counts[s]) for s in splits},
        sources_per_split={s: dict(sources_per_split[s]) for s in splits},
        class_source_per_split={s: {c: dict(v) for c, v in class_source_per_split[s].items()} for s in splits},
        duplicates_removed=dict(dup_same),
        duplicate_label_conflicts=dict(clash_counts),
        label_clashes_total=len(clashes),
        excluded_web_test_lookalikes=dict(excluded),
        exclude_folders_images=excl_images,
        images_considered=len(jobs),
        images_after_dedupe=len(records),
        hash_distance=HASH_DISTANCE,
        max_source_share=args.max_source_share,
        max_per_class=args.max_per_class,
        store_short_side=STORE_SHORT_SIDE,
        synthetic_unknown_fraction=args.synthetic_unknown,
        sources=[{**{k: s.get(k) for k in ("name", "kaggle", "manual_zip", "role", "licence", "url", "citation")},
                  "label_trust": trust[s["name"]]}
                 for s in SOURCES if (raw / s["name"]).exists()],
        crops={c: crop_of(c) for c in CLASSES},
    )
    write_json(out / "dataset_summary.json", summary)
    for name in ("mapping_report.csv", "label_clashes.csv", "label_clashes.jpg"):
        if (out.parent / name).exists():
            shutil.copy(out.parent / name, out / name)
    print(f"\nDone in {(time.time() - t0) / 60:.1f} min -> {out}")


if __name__ == "__main__":
    main()
