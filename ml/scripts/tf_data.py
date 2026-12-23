"""tf.data input pipelines shared by train.py, evaluate.py and export_tflite.py.

Preprocessing contract (the Android app must do exactly the same):
  decode JPEG -> RGB -> centre-crop to a square -> resize to 224x224 (bilinear)
  -> float32 in 0..255. NO normalisation: MobileNetV3 has it built in
  (include_preprocessing=True), which avoids the classic double-normalisation bug.
"""

from __future__ import annotations

import numpy as np
import tensorflow as tf

from fasal_common import CLASSES, IMG_SIZE, SEED

AUTOTUNE = tf.data.AUTOTUNE


def decode(path: tf.Tensor) -> tf.Tensor:
    img = tf.io.decode_image(tf.io.read_file(path), channels=3, expand_animations=False)
    img.set_shape([None, None, 3])
    return tf.cast(img, tf.float32)


def center_square_resize(img: tf.Tensor, size: int = IMG_SIZE) -> tf.Tensor:
    shape = tf.shape(img)
    h, w = shape[0], shape[1]
    s = tf.minimum(h, w)
    img = tf.image.crop_to_bounding_box(img, (h - s) // 2, (w - s) // 2, s, s)
    return tf.image.resize(img, [size, size], method="bilinear")


def load_eval(path: tf.Tensor) -> tf.Tensor:
    return center_square_resize(decode(path))


# ------------------------------------------------------------ augmentation ---
# v2: stronger, so the model cannot tell sources apart by their style (camera, light,
# colour cast, sharpness, framing) and has to look at the lesions. Hue is the exception:
# yellow (stripe) rust and orange-brown (leaf) rust differ mainly in hue, so hue jitter
# stays tiny while brightness, contrast, saturation, gamma and white balance vary a lot.
def _gaussian_kernel(sigma, size: int = 9) -> tf.Tensor:
    x = tf.range(-(size // 2), size // 2 + 1, dtype=tf.float32)
    g = tf.exp(-(x ** 2) / (2.0 * tf.cast(sigma, tf.float32) ** 2))
    g = g / tf.reduce_sum(g)
    k = tf.tensordot(g, g, axes=0)[:, :, None, None]
    return tf.tile(k, [1, 1, 3, 1])


def gaussian_blur(img: tf.Tensor, sigma) -> tf.Tensor:
    """img: HxWx3 float. sigma may be a Python float or a scalar tensor (up to ~2.5)."""
    out = tf.nn.depthwise_conv2d(img[None], _gaussian_kernel(sigma), [1, 1, 1, 1], "SAME")
    return out[0]


def _uniform(lo: float, hi: float) -> tf.Tensor:
    return tf.random.uniform([], lo, hi)


def _maybe(prob: float, fn, x):
    return tf.cond(tf.random.uniform([]) < prob, lambda: fn(x), lambda: x)


def rotate(img: tf.Tensor, degrees) -> tf.Tensor:
    """Rotate HxWx3 around the centre, filling the corners by reflection."""
    angle = tf.cast(degrees, tf.float32) * (3.14159265 / 180.0)
    h = tf.cast(tf.shape(img)[0], tf.float32)
    w = tf.cast(tf.shape(img)[1], tf.float32)
    cos, sin = tf.cos(angle), tf.sin(angle)
    # output -> input mapping for a rotation about the image centre
    x0 = (w - 1) / 2.0 - cos * (w - 1) / 2.0 + sin * (h - 1) / 2.0
    y0 = (h - 1) / 2.0 - sin * (w - 1) / 2.0 - cos * (h - 1) / 2.0
    transform = tf.stack([cos, -sin, x0, sin, cos, y0, 0.0, 0.0])[None]
    out = tf.raw_ops.ImageProjectiveTransformV3(
        images=img[None], transforms=transform, output_shape=tf.shape(img)[:2],
        fill_value=0.0, interpolation="BILINEAR", fill_mode="REFLECT")
    return out[0]


def white_balance(x: tf.Tensor) -> tf.Tensor:
    """Per-channel gains: warm/cool light and phone white-balance differences."""
    gains = tf.random.uniform([3], 0.88, 1.12)
    return x * gains / tf.reduce_mean(gains)


def low_resolution(x: tf.Tensor) -> tf.Tensor:
    """Down- then up-sample: small web pictures and cheap cameras."""
    side = tf.random.uniform([], 72, 168, dtype=tf.int32)
    small = tf.image.resize(x[None], [side, side], method="area")
    return tf.image.resize(small, [IMG_SIZE, IMG_SIZE], method="bilinear")[0]


def cutout(x: tf.Tensor) -> tf.Tensor:
    """Grey out one small patch (fingers, other leaves, glare covering part of the leaf)."""
    size = tf.random.uniform([], IMG_SIZE // 8, IMG_SIZE // 4, dtype=tf.int32)
    cy = tf.random.uniform([], 0, IMG_SIZE - size, dtype=tf.int32)
    cx = tf.random.uniform([], 0, IMG_SIZE - size, dtype=tf.int32)
    mask = tf.pad(tf.ones([size, size, 1]), [[cy, IMG_SIZE - cy - size], [cx, IMG_SIZE - cx - size], [0, 0]])
    return x * (1.0 - mask) + mask * _uniform(0.3, 0.7)


def load_train(path: tf.Tensor) -> tf.Tensor:
    """Field-style augmentation (v2): crop/zoom, flips, rotations, strong colour and
    exposure changes, blur, low resolution, noise, JPEG artefacts and cut-out."""
    img = decode(path)
    begin, size, _ = tf.image.sample_distorted_bounding_box(
        tf.shape(img),
        bounding_boxes=tf.constant([[[0.0, 0.0, 1.0, 1.0]]]),
        min_object_covered=0.25,
        aspect_ratio_range=(0.7, 1.4),
        area_range=(0.25, 1.0),
        max_attempts=20,
        use_image_if_no_bounding_boxes=True,
    )
    img = tf.slice(img, begin, size)
    img = tf.image.resize(img, [IMG_SIZE, IMG_SIZE], method="bilinear")

    img = tf.image.random_flip_left_right(img)
    img = tf.image.random_flip_up_down(img)
    img = tf.image.rot90(img, k=tf.random.uniform([], 0, 4, dtype=tf.int32))
    img = _maybe(0.5, lambda t: rotate(t, _uniform(-25.0, 25.0)), img)

    x = img / 255.0
    x = tf.image.random_brightness(x, 0.25)
    x = tf.image.random_contrast(x, 0.6, 1.4)
    x = tf.image.random_saturation(x, 0.6, 1.4)
    x = tf.image.random_hue(x, 0.02)  # small on purpose: hue separates yellow from brown rust
    x = tf.clip_by_value(x, 0.0, 1.0)
    x = _maybe(0.5, white_balance, x)
    x = _maybe(0.4, lambda t: tf.pow(tf.clip_by_value(t, 1e-4, 1.0), _uniform(0.7, 1.4)), x)
    x = tf.clip_by_value(x, 0.0, 1.0)

    x = _maybe(0.35, lambda t: gaussian_blur(t, _uniform(0.6, 2.2)), x)
    x = _maybe(0.25, low_resolution, x)
    x = _maybe(0.25, lambda t: t + tf.random.normal(tf.shape(t), stddev=_uniform(0.005, 0.04)), x)
    x = tf.clip_by_value(x, 0.0, 1.0)
    x = _maybe(0.5, lambda t: tf.image.random_jpeg_quality(t, 30, 95), x)
    x = _maybe(0.25, cutout, x)
    x = tf.reshape(x, [IMG_SIZE, IMG_SIZE, 3])
    return tf.clip_by_value(x, 0.0, 1.0) * 255.0


# Human-readable summary for train_config.json and the model card.
AUGMENTATION_SUMMARY = (
    "v2: random crop/zoom (25-100% area, aspect 0.7-1.4), flips, 90-degree rotations, free rotation "
    "+-25 deg (50%), brightness +-0.25, contrast and saturation 0.6-1.4, hue +-0.02 (kept small: hue "
    "separates yellow from brown rust), white-balance gains 0.88-1.12 (50%), gamma 0.7-1.4 (40%), "
    "Gaussian blur sigma 0.6-2.2 (35%), low resolution 72-168 px (25%), Gaussian noise (25%), JPEG "
    "quality 30-95 (50%), cut-out of one 1/8-1/4 side patch (25%)"
)


# ----------------------------------------------------------------- datasets ---
def make_train_ds(paths, labels, sample_weights: np.ndarray, batch_size: int) -> tf.data.Dataset:
    """Yields (image, one_hot, sample_weight). The per-image weights balance the classes and,
    within a class, the sources (see train.py)."""
    n = len(CLASSES)
    ds = tf.data.Dataset.from_tensor_slices(
        (list(paths), np.asarray(labels, np.int32), np.asarray(sample_weights, np.float32)))
    ds = ds.shuffle(len(paths), seed=SEED, reshuffle_each_iteration=True)
    ds = ds.map(lambda p, y, w: (load_train(p), tf.one_hot(y, n), w), num_parallel_calls=AUTOTUNE)
    return ds.batch(batch_size, drop_remainder=True).prefetch(AUTOTUNE)


def make_eval_ds(paths, labels, batch_size: int, cache: bool = False) -> tf.data.Dataset:
    """Yields (image, one_hot) in file order (no shuffling)."""
    n = len(CLASSES)
    ds = tf.data.Dataset.from_tensor_slices((list(paths), np.asarray(labels, np.int32)))
    # Rounded to uint8 like an Android Bitmap; also keeps the cache small.
    ds = ds.map(lambda p, y: (tf.saturate_cast(tf.round(load_eval(p)), tf.uint8), tf.one_hot(y, n)),
                num_parallel_calls=AUTOTUNE)
    if cache:
        ds = ds.cache()
    ds = ds.map(lambda x, y: (tf.cast(x, tf.float32), y))
    return ds.batch(batch_size).prefetch(AUTOTUNE)


def load_eval_rounded(path: tf.Tensor) -> tf.Tensor:
    """Eval image rounded to whole 0..255 values, as float32 (Android-like)."""
    return tf.round(tf.clip_by_value(load_eval(path), 0.0, 255.0))


def make_image_ds(paths, batch_size: int) -> tf.data.Dataset:
    ds = tf.data.Dataset.from_tensor_slices(list(paths)).map(load_eval_rounded, num_parallel_calls=AUTOTUNE)
    return ds.batch(batch_size).prefetch(AUTOTUNE)
