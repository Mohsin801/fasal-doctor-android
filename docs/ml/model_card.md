# Model card: Fasal Doctor leaf disease classifier

Run `run_20261128` · created 2026-11-28T15:52:32Z · file `fasal_model.tflite` (6.05 MB, sha256 `615e25fcfe9b2acb...`)

## Intended use

On-device (offline) screening of a **single wheat or cotton leaf photo** taken by a farmer in Pakistan. The user first picks the crop; the app then considers only that crop's three classes plus `unknown`. Results are shown as a *likely* diagnosis with a disclaimer. It is a decision aid, not a replacement for an agriculture extension officer. **Out of scope:** other crops, other wheat/cotton diseases (e.g. stem rust, septoria, fusarium wilt), pests, whole-field or drone images, severity estimation.

## Classes (model output order = `labels.txt`)

| # | label | meaning |
|---|---|---|
| 0 | `wheat_healthy` | healthy wheat leaf |
| 1 | `wheat_brown_rust` | wheat leaf (brown) rust, *Puccinia triticina* |
| 2 | `wheat_yellow_rust` | wheat stripe (yellow) rust, *Puccinia striiformis* |
| 3 | `cotton_healthy` | healthy cotton leaf |
| 4 | `cotton_leaf_curl` | cotton leaf curl virus disease (CLCuD) |
| 5 | `cotton_bacterial_blight` | cotton bacterial blight, *Xanthomonas citri* pv. *malvacearum* |
| 6 | `unknown` | not a wheat/cotton leaf, another plant, or a photo too blurry/dark to judge |

## Model and input contract (for the Android app)

- Architecture: MobileNetV3-Large (ImageNet) + GAP + Dropout + Dense softmax; float16-quantised weights.
- Input: `float32[1, 224, 224, 3]`, RGB, raw **0–255** values (normalisation is inside the model).
- Preprocessing: Apply EXIF rotation, centre-crop to a square, resize to 224x224 (bilinear), feed raw 0-255 RGB floats. Do NOT divide by 255 or normalise: the model does it.
- Output: `float32[1, 7]` softmax probabilities in `labels.txt` order.
- Decision rule: Keep only the chosen crop's labels + unknown, renormalise to sum 1. Show the result only if the top label is not unknown, its probability >= min_confidence and it is at least min_margin above the second; otherwise ask for a retake.
- **τ (min confidence) = 0.85, δ (min margin) = 0.15** (tuned on the validation set; also stored in `model_meta.json`).

## Training data

Public datasets only (no own field photos). Every source is listed below; licences are as shown on the source page and must be re-checked before publishing.

| source | role | licence | link |
|---|---|---|---|
| `wheat_kushagra` | train | CC0: Public Domain | https://www.kaggle.com/datasets/kushagra3204/wheat-plant-diseases |
| `wheat_cgiar` | train | Unknown on Kaggle (ICLR 2020 CGIAR challenge data, CIMMYT) | https://www.kaggle.com/datasets/shadabhussain/cgiar-computer-vision-for-crop-disease |
| `wheat_yr19` | train | Unknown on Kaggle (Yellow-Rust-19) | https://www.kaggle.com/datasets/tolgahayit/yellowrust19-yellow-rust-disease-in-wheat |
| `wheat_getch` | cross | Kaggle copy: data files (c) original authors; original record: CC BY 4.0 (Mendeley Data wgd66f8n6h) | https://www.kaggle.com/datasets/olyadgetch/wheat-leaf-dataset |
| `cotton_noon` | train | Unknown on Kaggle (collected in Pakistan; cite the paper) | https://www.kaggle.com/datasets/seroshkarim/cotton-leaf-disease-dataset |
| `cotton_janmejay` | train | CC0: Public Domain | https://www.kaggle.com/datasets/janmejaybhoi/cotton-disease-dataset |
| `cotton_sarcld` | train | CC BY 4.0 (Mendeley Data) | https://data.mendeley.com/datasets/b3jy2p6k8w |
| `cotton_dhamur` | cross | ODbL (database); contents (c) original authors | https://www.kaggle.com/datasets/dhamur/cotton-plant-disease |
| `unk_plantvillage` | train | PlantVillage images; Kaggle lists Unknown (original: Hughes & Salathe 2015) | https://www.kaggle.com/datasets/emmarex/plantdisease |
| `unk_natural` | train | CC BY-NC-SA 4.0 (non-commercial use only) | https://www.kaggle.com/datasets/prasunroy/natural-images |

**Data hygiene**
- 12929 candidate images were loaded; 10019 remained after perceptual-hash de-duplication (pHash, Hamming distance ≤ 5, also matching rotated/mirrored copies). Training sources were processed first, so copies of training images were removed from the cross test.
- Same picture with conflicting labels (dropped): {'cotton_leaf_curl vs cotton_healthy': 5, 'wheat_brown_rust vs wheat_yellow_rust': 208}
- Split 70/15/15 (train/val/test), stratified by class, after de-duplication.
- `test_cross`: whole sources never seen in training (role `cross` above), as a stand-in for real field photos.
- `unknown` = other plants (PlantVillage), everyday objects/people (Natural Images) and synthetic bad photos (heavy blur, very dark, washed out; 20% of each split's unknown count).

| class | train | val | test | test_cross |
|---|---|---|---|---|
| `wheat_healthy` | 984 | 211 | 211 | 0 |
| `wheat_brown_rust` | 1066 | 229 | 228 | 0 |
| `wheat_yellow_rust` | 1260 | 270 | 270 | 0 |
| `cotton_healthy` | 620 | 132 | 133 | 374 |
| `cotton_leaf_curl` | 358 | 77 | 77 | 0 |
| `cotton_bacterial_blight` | 214 | 46 | 46 | 385 |
| `unknown` | 1512 | 324 | 324 | 0 |
| **total** | 6014 | 1289 | 1289 | 759 |

## Training recipe

- MobileNetV3-Large, ImageNet weights, `include_preprocessing=True`, input 224×224.
- Stage 1: frozen backbone, 10 epochs, Adam LR 0.001.
- Stage 2: top 30% of the backbone unfrozen (BatchNorm frozen), LR ×0.1, early stopping on validation macro-F1 (patience 5); 19 epochs in total.
- Label smoothing 0.1, dropout 0.3, batch 32, class-balanced sample weights.
- Augmentation: random crop/zoom (40–100% area), horizontal/vertical flips, 90° rotations, brightness/contrast/saturation/hue jitter, Gaussian blur (20%), JPEG re-compression (30%).
- Environment: TensorFlow 2.21.0, Keras 3.13.2, Google Colab free GPU; training took 14.3 min. Best validation macro-F1 0.940.

## Results

| metric | test (in-distribution) | test_cross (unseen sources) |
|---|---|---|
| images | 1289 | 759 |
| accuracy (7-way) | 93.2% | 41.8% |
| **macro-F1** | **0.945** | **0.581** |
| accuracy with crop chosen | 91.0% | 41.8% |
| app: photos answered (coverage) | 82.7% | 30.2% |
| app: answers correct | 97.2% | 96.9% |
| app: bad photos / other plants wrongly accepted | 0.0% | n/a |

Target: macro-F1 ≥ 0.92 on the in-distribution test set → this model **meets** it. The cross-dataset score is reported as is; it is expected to be lower because those photos come from other countries, cameras and backgrounds.

**Per class (test)**

| class | precision | recall | F1 | n |
|---|---|---|---|---|
| `wheat_healthy` | 0.932 | 0.981 | 0.956 | 211 |
| `wheat_brown_rust` | 0.769 | 0.947 | 0.849 | 228 |
| `wheat_yellow_rust` | 0.981 | 0.748 | 0.849 | 270 |
| `cotton_healthy` | 0.985 | 1.000 | 0.993 | 133 |
| `cotton_leaf_curl` | 1.000 | 0.974 | 0.987 | 77 |
| `cotton_bacterial_blight` | 1.000 | 0.978 | 0.989 | 46 |
| `unknown` | 0.994 | 0.997 | 0.995 | 324 |

**Per class (test_cross)**

| class | precision | recall | F1 | n |
|---|---|---|---|---|
| `cotton_healthy` | 0.965 | 0.444 | 0.608 | 374 |
| `cotton_bacterial_blight` | 0.944 | 0.392 | 0.554 | 385 |

Figures: `confusion_matrix_test.png`, `confusion_matrix_test_cross.png`, `training_curves.png`, `reliability_diagram.png`.

**Calibration and robustness (test)**

- Expected calibration error (ECE, 15 bins): 0.053
- Accuracy under image changes: clean 93.2%, blur_sigma2 89.6%, dark_x0.5 90.5%, bright_x1.4 92.4%, rotate_90 94.7%

## TFLite parity

- Interpreter: ai_edge_litert (LiteRT); file size 6.05 MB (target ≤ 10 MB).
- Test accuracy: Keras 93.2% vs TFLite 93.0% (drop 0.16 points; target ≤ 1) → **PASS**.
- Top-1 agreement with Keras 99.8%; largest probability difference 0.0205.
- With Pillow (Android-like) preprocessing: 93.2%.
- Median latency on the Colab CPU (2 threads): 6.9 ms. Phone latency must be measured on the device (target < 300 ms on a mid-range phone).

## Limitations and risks

- No field photos from Pakistani farms were used; real photos (mixed backgrounds, several leaves, dust, glare) are harder. The cross-dataset numbers are the best available estimate of this gap.
- Some sources were photographed in labs or on plain backgrounds; the model may partly rely on background.
- Only 6 diseases/healthy classes. Any other disease may be forced into the closest class or `unknown`; the τ/δ rule and the crop chooser reduce, but do not remove, confident wrong answers.
- Brown rust and yellow rust can look alike on old or mixed infections; check the confusion matrix.
- Treatment advice shown by the app is generic and reviewed by an expert; the model output alone must never be used to decide pesticide use.

## Citations

- Kushagra, Wheat Plant Diseases dataset, Kaggle (14,155 images, 15 classes).
- ICLR 2020 Workshop Challenge #1: CGIAR Computer Vision for Crop Disease (Zindi); images by CIMMYT and partners.
- Hayit T. et al., Determination of the severity level of yellow rust disease in wheat by using convolutional neural networks, J. Plant Pathology, 2021 (Yellow-Rust-19).
- Getachew H. (Hawi Getachew), Wheat Leaf Dataset, Mendeley Data, 2021, doi:10.17632/wgd66f8n6h.1
- Noon S.K., Amjad M. et al., Computationally light deep learning framework to recognize cotton leaf diseases, J. Intelligent & Fuzzy Systems, 2021.
- Janmejay Bhoi, Cotton Disease Dataset, Kaggle.
- Bishshash P., Shikder M.H. et al., SAR-CLD-2024: A Comprehensive Dataset for Cotton Leaf Disease Detection, Mendeley Data, doi:10.17632/b3jy2p6k8w
- Dhamur, Cotton Plant Disease dataset, Kaggle.
- Hughes D.P., Salathe M., An open access repository of images on plant health, arXiv:1511.08060, 2015.
- Roy P. et al., Effects of Degradations on Deep Neural Network Architectures, arXiv:1807.10108, 2018 (Natural Images).
- Howard A. et al., Searching for MobileNetV3, ICCV 2019.
