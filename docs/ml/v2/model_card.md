# Model card: Fasal Doctor leaf disease classifier

Run `run_20261128` · created 2026-11-28T19:44:45Z · file `fasal_model.tflite` (6.05 MB, sha256 `603f27fca118be71...`)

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
- **τ (min confidence) = 0.60, δ (min margin) = 0.15** (tuned on the validation set; also stored in `model_meta.json`).

## Training data

Public datasets only (no own field photos). Every source is listed below; licences are as shown on the source page and must be re-checked before publishing.

| source | role | label trust | licence | link |
|---|---|---|---|---|
| `wheat_kushagra` | train | 1 | CC0: Public Domain | https://www.kaggle.com/datasets/kushagra3204/wheat-plant-diseases |
| `wheat_cgiar` | train | 2 | Unknown on Kaggle (ICLR 2020 CGIAR challenge data, CIMMYT) | https://www.kaggle.com/datasets/shadabhussain/cgiar-computer-vision-for-crop-disease |
| `wheat_yr19` | train | 2 | Unknown on Kaggle (Yellow-Rust-19) | https://www.kaggle.com/datasets/tolgahayit/yellowrust19-yellow-rust-disease-in-wheat |
| `wheat_getch` | train | 3 | Kaggle copy: data files (c) original authors; original record: CC BY 4.0 (Mendeley Data wgd66f8n6h) | https://www.kaggle.com/datasets/olyadgetch/wheat-leaf-dataset |
| `wheat_jaya` | train | 1 | CC0: Public Domain | https://www.kaggle.com/datasets/jayaprakashpondy/wheat-leaf-disease |
| `wheat_yilikal` | train | 1 | CC BY 4.0 | https://www.kaggle.com/datasets/yilikalfikru/wheat-leaf-disease-dataset-for-dl-classification |
| `wheat_yr2223` | train | 1 | Community Data License Agreement - Permissive 1.0 | https://www.kaggle.com/datasets/shantkumar/yellowrust-2223-dataset |
| `wheat_sabaunnisa` | train | 1 | Other (specified on the Kaggle page) | https://www.kaggle.com/datasets/sabaunnisa/wheat-rust-disease |
| `wheat_iari` | cross | 3 | Kaggle copy: CC0; original record: CC BY 4.0 (Mendeley Data th422bg4yd) | https://www.kaggle.com/datasets/jocelyndumlao/wheat-nitrogen-deficiency-and-leaf-rust-image |
| `wheat_fieldplant` | cross | 2 | CC BY-NC 4.0 (non-commercial use only) | https://www.kaggle.com/datasets/alexzcheny/testdataset |
| `cotton_noon` | train | 2 | Unknown on Kaggle (collected in Pakistan; cite the paper) | https://www.kaggle.com/datasets/seroshkarim/cotton-leaf-disease-dataset |
| `cotton_janmejay` | train | 1 | CC0: Public Domain | https://www.kaggle.com/datasets/janmejaybhoi/cotton-disease-dataset |
| `cotton_sarcld` | train | 3 | CC BY 4.0 (Mendeley Data) | https://data.mendeley.com/datasets/b3jy2p6k8w |
| `cotton_dhamur` | cross | 1 | ODbL (database); contents (c) original authors | https://www.kaggle.com/datasets/dhamur/cotton-plant-disease |
| `unk_plantvillage` | train | 1 | PlantVillage images; Kaggle lists Unknown (original: Hughes & Salathe 2015) | https://www.kaggle.com/datasets/emmarex/plantdisease |
| `unk_natural` | train | 1 | CC BY-NC-SA 4.0 (non-commercial use only) | https://www.kaggle.com/datasets/prasunroy/natural-images |

**Data hygiene**
- 22052 candidate images were loaded; 15651 remained after perceptual-hash de-duplication (pHash, Hamming distance ≤ 5, also matching rotated/mirrored copies). Sources were processed in label-trust order, so each photo is used once, from its most trusted source.
- **Same photo with different labels** (392 pairs): the label of the more trusted source was kept and the other copy dropped; on equal trust both copies were dropped. Full list: `label_clashes.csv` (the example sheet `label_clashes.jpg` is not published because it shows third-party dataset images).
  - 208 × wheat_kushagra:wheat_brown_rust = wheat_getch:wheat_yellow_rust -> kept wheat_getch label
  - 119 × wheat_yilikal:wheat_yellow_rust = wheat_iari:wheat_brown_rust -> kept wheat_iari label
  - 40 × wheat_iari:wheat_brown_rust = wheat_iari:wheat_healthy -> both dropped (equal trust)
  - 16 × wheat_yilikal:wheat_yellow_rust = wheat_iari:wheat_healthy -> kept wheat_iari label
  - 5 × cotton_sarcld:cotton_healthy = cotton_sarcld:cotton_leaf_curl -> both dropped (equal trust)
  - 2 × wheat_yilikal:wheat_yellow_rust = wheat_cgiar:wheat_brown_rust -> kept wheat_cgiar label
  - 2 × wheat_sabaunnisa:wheat_yellow_rust = wheat_cgiar:wheat_brown_rust -> kept wheat_cgiar label
- The 74 `web_test` photos were hashed first; 74 training-source images that were the same photo were removed ({'wheat_kushagra': 18, 'wheat_cgiar': 11, 'wheat_yilikal': 17, 'cotton_noon': 28}), so the web test is truly unseen.
- Balancing: no source is more than 40% of a class (or 1/k + 5% when a class has only k < 3 sources); training also weights images so sources inside a class count more evenly.
- Split 70/15/15 (train/val/test), stratified by class and source, after de-duplication.
- `test_cross`: whole sources never seen in training (role `cross` above), as a stand-in for real field photos.
- `unknown` = other plants (PlantVillage), everyday objects/people (Natural Images) and synthetic bad photos (heavy blur, very dark, washed out; 20% of each split's unknown count).

| class | train | val | test | test_cross |
|---|---|---|---|---|
| `wheat_healthy` | 1259 | 270 | 271 | 368 |
| `wheat_brown_rust` | 1096 | 234 | 236 | 318 |
| `wheat_yellow_rust` | 1260 | 271 | 269 | 80 |
| `cotton_healthy` | 455 | 98 | 97 | 438 |
| `cotton_leaf_curl` | 122 | 26 | 27 | 0 |
| `cotton_bacterial_blight` | 86 | 18 | 18 | 439 |
| `unknown` | 1303 | 279 | 278 | 0 |
| **total** | 5581 | 1196 | 1196 | 1643 |

## Training recipe

- MobileNetV3-Large, ImageNet weights, `include_preprocessing=True`, input 224×224.
- Stage 1: frozen backbone, 10 epochs, Adam LR 0.001.
- Stage 2: top 30% of the backbone unfrozen (BatchNorm frozen), LR ×0.1, early stopping on validation macro-F1 (patience 5); 26 epochs in total.
- Label smoothing 0.1, dropout 0.3, batch 32, class-balanced sample weights.
- Augmentation: v2: random crop/zoom (25-100% area, aspect 0.7-1.4), flips, 90-degree rotations, free rotation +-25 deg (50%), brightness +-0.25, contrast and saturation 0.6-1.4, hue +-0.02 (kept small: hue separates yellow from brown rust), white-balance gains 0.88-1.12 (50%), gamma 0.7-1.4 (40%), Gaussian blur sigma 0.6-2.2 (35%), low resolution 72-168 px (25%), Gaussian noise (25%), JPEG quality 30-95 (50%), cut-out of one 1/8-1/4 side patch (25%).
- Source balancing inside each class: weight ∝ (1 / images of that source)^0.5, clipped to 0.5–2×.
- Environment: TensorFlow 2.21.0, Keras 3.13.2, Google Colab free GPU; training took 58.7 min. Best validation macro-F1 0.975.

## Results

| metric | test (in-distribution) | test_cross (unseen sources) |
|---|---|---|
| images | 1196 | 1643 |
| accuracy (7-way) | 96.6% | 55.8% |
| **macro-F1** | **0.960** | **0.533** |
| accuracy with crop chosen | 96.7% | 55.9% |
| app: photos answered (coverage) | 96.9% | 74.6% |
| app: answers correct | 97.9% | 70.9% |
| app: bad photos / other plants wrongly accepted | 0.7% | n/a |

Target: macro-F1 ≥ 0.92 on the in-distribution test set → this model **meets** it. The cross-dataset score is reported as is; it is expected to be lower because those photos come from other countries, cameras and backgrounds.

**Per class (test)**

| class | precision | recall | F1 | n |
|---|---|---|---|---|
| `wheat_healthy` | 0.974 | 0.978 | 0.976 | 271 |
| `wheat_brown_rust` | 0.956 | 0.928 | 0.942 | 236 |
| `wheat_yellow_rust` | 0.949 | 0.974 | 0.962 | 269 |
| `cotton_healthy` | 0.980 | 1.000 | 0.990 | 97 |
| `cotton_leaf_curl` | 0.897 | 0.963 | 0.929 | 27 |
| `cotton_bacterial_blight` | 0.900 | 1.000 | 0.947 | 18 |
| `unknown` | 0.989 | 0.964 | 0.976 | 278 |

**Per class (test_cross)**

| class | precision | recall | F1 | n |
|---|---|---|---|---|
| `wheat_healthy` | 0.898 | 1.000 | 0.946 | 368 |
| `wheat_brown_rust` | 0.250 | 0.013 | 0.024 | 318 |
| `wheat_yellow_rust` | 0.184 | 0.838 | 0.301 | 80 |
| `cotton_healthy` | 0.984 | 0.573 | 0.724 | 438 |
| `cotton_bacterial_blight` | 0.962 | 0.515 | 0.671 | 439 |

Figures: `confusion_matrix_test.png`, `confusion_matrix_test_cross.png`, `web_test_confusion.png`, `training_curves.png`, `reliability_diagram.png`.

**Per-source accuracy, wheat classes (test)**

| class | source | n | 7-way | crop chosen | most common mistake |
|---|---|---|---|---|---|
| `wheat_healthy` | `wheat_cgiar` | 10 | 80.0% | 80.0% | wheat_brown_rust |
| `wheat_healthy` | `wheat_getch` | 8 | 87.5% | 87.5% | wheat_yellow_rust |
| `wheat_healthy` | `wheat_jaya` | 49 | 98.0% | 98.0% | unknown |
| `wheat_healthy` | `wheat_kushagra` | 73 | 100.0% | 100.0% |  |
| `wheat_healthy` | `wheat_sabaunnisa` | 21 | 100.0% | 100.0% |  |
| `wheat_healthy` | `wheat_yilikal` | 34 | 100.0% | 100.0% |  |
| `wheat_healthy` | `wheat_yr19` | 25 | 100.0% | 100.0% |  |
| `wheat_healthy` | `wheat_yr2223` | 51 | 96.1% | 96.1% | wheat_yellow_rust |
| `wheat_brown_rust` | `wheat_cgiar` | 45 | 77.8% | 77.8% | wheat_yellow_rust |
| `wheat_brown_rust` | `wheat_jaya` | 20 | 95.0% | 100.0% |  |
| `wheat_brown_rust` | `wheat_kushagra` | 94 | 95.7% | 95.7% | wheat_yellow_rust |
| `wheat_brown_rust` | `wheat_sabaunnisa` | 48 | 97.9% | 97.9% | wheat_yellow_rust |
| `wheat_brown_rust` | `wheat_yilikal` | 29 | 96.5% | 96.5% | wheat_yellow_rust |
| `wheat_yellow_rust` | `wheat_getch` | 17 | 100.0% | 100.0% |  |
| `wheat_yellow_rust` | `wheat_jaya` | 36 | 100.0% | 100.0% |  |
| `wheat_yellow_rust` | `wheat_kushagra` | 95 | 96.8% | 96.8% | wheat_brown_rust |
| `wheat_yellow_rust` | `wheat_sabaunnisa` | 23 | 95.7% | 95.7% | wheat_brown_rust |
| `wheat_yellow_rust` | `wheat_yilikal` | 23 | 100.0% | 100.0% |  |
| `wheat_yellow_rust` | `wheat_yr19` | 26 | 100.0% | 100.0% |  |
| `wheat_yellow_rust` | `wheat_yr2223` | 49 | 93.9% | 93.9% | wheat_brown_rust |

**Per-source accuracy, wheat classes (test_cross)**

| class | source | n | 7-way | crop chosen | most common mistake |
|---|---|---|---|---|---|
| `wheat_healthy` | `wheat_iari` | 368 | 100.0% | 100.0% |  |
| `wheat_brown_rust` | `wheat_iari` | 318 | 1.3% | 1.3% | wheat_yellow_rust |
| `wheat_yellow_rust` | `wheat_fieldplant` | 80 | 83.8% | 83.8% | wheat_brown_rust |

**web_test: internet photos collected by hand (Keras)**

74 photos, never trained on and never used to tune anything; prepared exactly like the app (τ 0.60, δ 0.15).

| class | n | 7-way | crop chosen | app answers | answers right | confident wrong | most common mistake |
|---|---|---|---|---|---|---|---|
| `wheat_healthy` | 18 | 88.9% | 88.9% | 77.8% | 85.7% | 2 | wheat_brown_rust |
| `wheat_brown_rust` | 19 | 100.0% | 100.0% | 100.0% | 100.0% | 0 |  |
| `wheat_yellow_rust` | 19 | 57.9% | 57.9% | 78.9% | 53.3% | 7 | wheat_brown_rust |
| `cotton_leaf_curl` | 18 | 88.9% | 88.9% | 83.3% | 100.0% | 0 | cotton_bacterial_blight |
| **all leaf photos** | 74 | 83.8% | 83.8% | 85.1% | 85.7% | 9 | |

**web_test: internet photos collected by hand (TFLite (the file the app ships))**

74 photos, never trained on and never used to tune anything; prepared exactly like the app (τ 0.60, δ 0.15).

| class | n | 7-way | crop chosen | app answers | answers right | confident wrong | most common mistake |
|---|---|---|---|---|---|---|---|
| `wheat_healthy` | 18 | 88.9% | 88.9% | 77.8% | 85.7% | 2 | wheat_brown_rust |
| `wheat_brown_rust` | 19 | 100.0% | 100.0% | 100.0% | 100.0% | 0 |  |
| `wheat_yellow_rust` | 19 | 57.9% | 57.9% | 78.9% | 53.3% | 7 | wheat_brown_rust |
| `cotton_leaf_curl` | 18 | 88.9% | 88.9% | 83.3% | 100.0% | 0 | cotton_bacterial_blight |
| **all leaf photos** | 74 | 83.8% | 83.8% | 85.1% | 85.7% | 9 | |

**Calibration and robustness (test)**

- Expected calibration error (ECE, 15 bins): 0.098
- Accuracy under image changes: clean 96.6%, blur_sigma2 95.4%, dark_x0.5 96.3%, bright_x1.4 95.0%, rotate_90 96.7%

## TFLite parity

- Interpreter: ai_edge_litert (LiteRT); file size 6.05 MB (target ≤ 10 MB).
- Test accuracy: Keras 96.6% vs TFLite 96.6% (drop 0.0 points; target ≤ 1) → **PASS**.
- Top-1 agreement with Keras 100.0%; largest probability difference 0.0154.
- With Pillow (Android-like) preprocessing: 96.6%.
- Median latency on the Colab CPU (2 threads): 6.9 ms. Phone latency must be measured on the device (target < 300 ms on a mid-range phone).

## Limitations and risks

- No field photos from Pakistani farms were used; real photos (mixed backgrounds, several leaves, dust, glare) are harder. The cross-dataset numbers are the best available estimate of this gap.
- Some sources were photographed in labs or on plain backgrounds; the model may partly rely on background.
- Only 6 diseases/healthy classes. Any other disease may be forced into the closest class or `unknown`; the τ/δ rule and the crop chooser reduce, but do not remove, confident wrong answers.
- Brown rust and yellow rust can look alike on old or mixed infections; check the confusion matrix.
- Treatment advice shown by the app is generic and must be reviewed by an agriculture expert; the model output alone must never be used to decide pesticide use.
- `web_test` is small and hand-collected; it shows the direction of real-world performance, not a precise rate.

## Citations

- Kushagra, Wheat Plant Diseases dataset, Kaggle (14,155 images, 15 classes).
- ICLR 2020 Workshop Challenge #1: CGIAR Computer Vision for Crop Disease (Zindi); images by CIMMYT and partners.
- Hayit T. et al., Determination of the severity level of yellow rust disease in wheat by using convolutional neural networks, J. Plant Pathology, 2021 (Yellow-Rust-19).
- Getachew H. (Hawi Getachew), Wheat Leaf Dataset, Mendeley Data, 2021, doi:10.17632/wgd66f8n6h.1
- Jayaprakash Pondy, Wheat Leaf Disease dataset, Kaggle.
- Yilikal Fikru, Wheat Leaf Disease Dataset for DL Classification, Kaggle (CC BY 4.0).
- Shant Kumar, YellowRust_22-23 dataset, Kaggle (CDLA-Permissive-1.0).
- Saba Unnisa, Wheat Rust Disease dataset, Kaggle.
- Arya S. (Sunny Arya), Wheat nitrogen deficiency and leaf rust image dataset, Mendeley Data, 2020, doi:10.17632/th422bg4yd.1 (IARI, rabi 2019-20)
- Field-acquired Plant Disease Dataset (wheat stripe rust originals), Kaggle alexzcheny/testdataset.
- Noon S.K., Amjad M. et al., Computationally light deep learning framework to recognize cotton leaf diseases, J. Intelligent & Fuzzy Systems, 2021.
- Janmejay Bhoi, Cotton Disease Dataset, Kaggle.
- Bishshash P., Shikder M.H. et al., SAR-CLD-2024: A Comprehensive Dataset for Cotton Leaf Disease Detection, Mendeley Data, doi:10.17632/b3jy2p6k8w
- Dhamur, Cotton Plant Disease dataset, Kaggle.
- Hughes D.P., Salathe M., An open access repository of images on plant health, arXiv:1511.08060, 2015.
- Roy P. et al., Effects of Degradations on Deep Neural Network Architectures, arXiv:1807.10108, 2018 (Natural Images).
- Howard A. et al., Searching for MobileNetV3, ICCV 2019.
