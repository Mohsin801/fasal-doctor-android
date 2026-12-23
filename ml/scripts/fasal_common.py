"""Shared constants and small helpers for the Fasal Doctor ML scripts.

This file has no TensorFlow import, so the dataset scripts stay light.
The class order below IS the model's output order and the order of labels.txt.
Never reorder it after a model has been trained.
"""

from __future__ import annotations

import json
import os
from pathlib import Path

import numpy as np

# ---------------------------------------------------------------- classes ---
CLASSES: list[str] = [
    "wheat_healthy",
    "wheat_brown_rust",       # = leaf rust
    "wheat_yellow_rust",      # = stripe rust
    "cotton_healthy",
    "cotton_leaf_curl",       # = cotton leaf curl virus (CLCuV)
    "cotton_bacterial_blight",
    "unknown",                # not a leaf, another plant, too blurry or too dark
]
UNKNOWN = "unknown"
UNKNOWN_INDEX = CLASSES.index(UNKNOWN)

CROPS: dict[str, list[str]] = {
    "wheat": ["wheat_healthy", "wheat_brown_rust", "wheat_yellow_rust"],
    "cotton": ["cotton_healthy", "cotton_leaf_curl", "cotton_bacterial_blight"],
}

# ------------------------------------------------------------ image sizes ---
IMG_SIZE = 224          # model input is IMG_SIZE x IMG_SIZE x 3, RGB, 0-255
STORE_SHORT_SIDE = 256  # prepared JPEGs are stored with this shorter side

SPLITS = ["train", "val", "test", "test_cross"]
IMAGE_EXTS = {".jpg", ".jpeg", ".png", ".bmp", ".webp", ".jfif", ".tif", ".tiff", ".gif"}

SEED = 42

# v2: label-trust clash resolution, per-source share cap, new wheat sources, web_test
# exclusion (see sources.py). The notebook stores the prepared data as data_<version>.zip.
DATASET_VERSION = "v2"

# What the app does before the model (ImageStorage.kt + ImagePreprocessor.kt).
APP_MAX_SIDE = 1280
APP_JPEG_QUALITY = 90

# Fallback thresholds. evaluate.py tunes them on val.
DEFAULT_TAU = 0.70    # minimum top probability
DEFAULT_DELTA = 0.20  # minimum gap between top and second probability


def crop_of(label: str) -> str | None:
    """Return 'wheat' / 'cotton' for a disease label, None for unknown."""
    for crop, labels in CROPS.items():
        if label in labels:
            return crop
    return None


def crop_indices(crop: str) -> list[int]:
    """Class indices the app considers when the user picked this crop."""
    return [CLASSES.index(c) for c in CROPS[crop]] + [UNKNOWN_INDEX]


def app_decision(probs: np.ndarray, crop: str, tau: float, delta: float):
    """Mimic what the Android app does with one prediction.

    The app keeps only the chosen crop's 3 classes + unknown, renormalises,
    and accepts the top class only if it is not unknown, its probability is
    >= tau and it beats the runner-up by >= delta. Otherwise it asks for a
    retake.

    Returns (accepted: bool, predicted_class_index: int, top_prob: float).
    """
    idx = crop_indices(crop)
    p = probs[idx].astype(np.float64)
    total = p.sum()
    p = p / total if total > 0 else np.full_like(p, 1.0 / len(p))
    order = np.argsort(-p)
    top, second = order[0], order[1]
    pred = idx[top]
    accepted = (pred != UNKNOWN_INDEX) and p[top] >= tau and (p[top] - p[second]) >= delta
    return bool(accepted), int(pred), float(p[top])


# ------------------------------------------------------ app-like loading ---
def load_app_like(path: str | os.PathLike) -> np.ndarray:
    """Prepare any photo exactly like the Android app, with Pillow.

    EXIF rotation -> longest side at most 1280 px -> JPEG quality 90 (the app stores the
    photo that way, then reads it back) -> centre square -> 224x224 bilinear.
    Returns float32 [224, 224, 3] with values 0..255. Used for web_test, where photos come
    in every size and format (PNG with transparency, WebP, GIF...).
    """
    import io

    from PIL import Image, ImageOps

    with Image.open(path) as im:
        im.seek(0)  # first frame of a GIF
        img = ImageOps.exif_transpose(im)
        if img.mode in ("RGBA", "LA", "P"):
            img = img.convert("RGBA")
            bg = Image.new("RGB", img.size, (255, 255, 255))
            bg.paste(img, mask=img.getchannel("A"))
            img = bg
        else:
            img = img.convert("RGB")
    w, h = img.size
    if max(w, h) > APP_MAX_SIDE:
        r = APP_MAX_SIDE / max(w, h)
        img = img.resize((max(1, int(w * r)), max(1, int(h * r))), Image.Resampling.BILINEAR)
    buf = io.BytesIO()
    img.save(buf, "JPEG", quality=APP_JPEG_QUALITY)
    buf.seek(0)
    with Image.open(buf) as jpg:
        img = jpg.convert("RGB")
    w, h = img.size
    s = min(w, h)
    left, top = (w - s) // 2, (h - s) // 2
    img = img.crop((left, top, left + s, top + s)).resize((IMG_SIZE, IMG_SIZE), Image.Resampling.BILINEAR)
    return np.asarray(img, dtype=np.float32)


# ---------------------------------------------------------- file helpers ---
def list_split(data_dir: str | os.PathLike, split: str):
    """Return (paths, label_indices) for data/<split>/<class>/*.jpg, sorted."""
    root = Path(data_dir) / split
    paths, labels = [], []
    for i, cls in enumerate(CLASSES):
        folder = root / cls
        if not folder.is_dir():
            continue
        for f in sorted(folder.iterdir()):
            if f.suffix.lower() in IMAGE_EXTS:
                paths.append(str(f))
                labels.append(i)
    return paths, np.asarray(labels, dtype=np.int64)


def source_of(path: str) -> str:
    """Prepared files are named '<source>__<original name>.jpg'."""
    name = Path(path).name
    return name.split("__", 1)[0] if "__" in name else "?"


def read_json(path, default=None):
    path = Path(path)
    if not path.exists():
        return default
    with open(path, encoding="utf-8") as f:
        return json.load(f)


def write_json(path, obj):
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        json.dump(obj, f, indent=2, ensure_ascii=False)


def banner(text: str):
    print("\n" + "=" * 70 + f"\n{text}\n" + "=" * 70, flush=True)
