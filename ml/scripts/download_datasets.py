"""Step 1: download every dataset in sources.py into <raw_dir>/<source name>/.

Kaggle sources use the Kaggle API (needs ~/.kaggle/kaggle.json).
Manual sources are unzipped from <manual_dir>/<manual_zip> if you put the zip there.
A source that is already downloaded (has a .done marker) is skipped, so the
script is safe to run again after a Colab disconnect.

Usage:
  python download_datasets.py --raw /content/work/raw --manual /content/drive/MyDrive/FasalDoctor-ML/manual
  python download_datasets.py --raw ... --only wheat_kushagra cotton_noon
"""

from __future__ import annotations

import argparse
import shutil
import subprocess
import sys
import time
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from fasal_common import banner  # noqa: E402
from sources import SOURCES  # noqa: E402


def folder_size_gb(path: Path) -> float:
    return sum(f.stat().st_size for f in path.rglob("*") if f.is_file()) / 1e9


def kaggle_download(slug: str, dest: Path) -> None:
    """Download and unzip with the kaggle CLI; fall back to kagglehub."""
    dest.mkdir(parents=True, exist_ok=True)
    cli = shutil.which("kaggle")
    if cli:
        cmd = [cli, "datasets", "download", "-d", slug, "-p", str(dest), "--unzip"]
        print("  $", " ".join(cmd), flush=True)
        result = subprocess.run(cmd)
        if result.returncode == 0:
            return
        print("  kaggle CLI failed, trying kagglehub ...", flush=True)
    import kagglehub  # preinstalled on Colab

    cached = Path(kagglehub.dataset_download(slug))
    print(f"  kagglehub cache: {cached}; moving into {dest}", flush=True)
    for item in cached.iterdir():
        shutil.move(str(item), str(dest / item.name))


def unzip_nested(dest: Path) -> None:
    """Some datasets contain zips inside the zip; extract them in place."""
    for _ in range(2):
        zips = [z for z in dest.rglob("*.zip")]
        if not zips:
            return
        for z in zips:
            print(f"  unzipping inner archive {z.relative_to(dest)}", flush=True)
            try:
                with zipfile.ZipFile(z) as zf:
                    zf.extractall(z.parent / z.stem)
                z.unlink()
            except zipfile.BadZipFile:
                print(f"  ! {z.name} is not a valid zip, left as is")


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--raw", required=True, help="folder for downloaded datasets (use local Colab disk)")
    ap.add_argument("--manual", default=None, help="folder with manually downloaded zips (optional)")
    ap.add_argument("--only", nargs="*", default=None, help="download only these source names")
    args = ap.parse_args()

    raw = Path(args.raw)
    raw.mkdir(parents=True, exist_ok=True)
    free_gb = shutil.disk_usage(raw).free / 1e9
    print(f"Free disk space: {free_gb:.0f} GB (about 32 GB is needed)")
    if free_gb < 32:
        print("! Low disk space. Delete old folders in /content or restart the runtime.")

    summary = []
    for src in SOURCES:
        name = src["name"]
        if args.only and name not in args.only:
            continue
        dest = raw / name
        done = dest / ".done"
        banner(f"{name}  ({src.get('kaggle') or src.get('manual_zip')})")
        if done.exists():
            print("  already downloaded, skipping")
            summary.append((name, "cached", folder_size_gb(dest)))
            continue

        start = time.time()
        try:
            if "kaggle" in src:
                kaggle_download(src["kaggle"], dest)
            else:
                zip_path = Path(args.manual or "") / src["manual_zip"]
                if not args.manual or not zip_path.exists():
                    print(f"  optional source: {zip_path} not found, skipping (see ml/README.md)")
                    summary.append((name, "skipped (optional, no zip)", 0.0))
                    continue
                dest.mkdir(parents=True, exist_ok=True)
                print(f"  extracting {zip_path}", flush=True)
                with zipfile.ZipFile(zip_path) as zf:
                    zf.extractall(dest)
            unzip_nested(dest)
        except Exception as e:  # keep going; prepare_dataset.py works with what exists
            print(f"  ! FAILED: {e}")
            summary.append((name, f"FAILED: {e}", 0.0))
            continue

        done.write_text("ok")
        size = folder_size_gb(dest)
        print(f"  done in {(time.time() - start) / 60:.1f} min, {size:.2f} GB")
        summary.append((name, "downloaded", size))

    banner("Download summary")
    for name, status, size in summary:
        print(f"  {name:<20} {status:<32} {size:6.2f} GB")
    failed = [s for s in summary if s[1].startswith("FAILED")]
    if failed:
        print("\nSome downloads failed. Check kaggle.json and your internet, then run this cell again.")
        print("Already finished sources will be skipped.")


if __name__ == "__main__":
    main()
