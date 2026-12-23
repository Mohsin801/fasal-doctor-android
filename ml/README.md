# Fasal Doctor ML (Phase 2): train the model in free Google Colab

This folder trains the leaf-disease model that the app runs offline. You run
everything in **free Google Colab** with a T4 GPU. Nothing here costs money.

> **Dataset v2 (retrain, Nov 2026).** The phone test showed every internet photo of
> stripe (yellow) rust predicted as brown rust. Cause: 208 kushagra "Brown Rust"
> images were copies of Ethiopian *stripe rust* photos (getch), so the model learned
> field stripe rust as brown rust, while most of its yellow rust came from YR19 lab
> close-ups. v2 fixes the labels by source trust, adds stripe-rust sources, caps every
> source's share of a class, uses stronger augmentation, adds a new wheat cross test,
> reports per-source accuracy for every wheat class, and scores your own `web_test`
> photos. See **"Retrain v2: what to do"** below.

```
ml/
├─ README.md                      this guide
├─ requirements.txt               extra Python packages (for reference; the notebook installs them)
├─ notebooks/train_fasal_doctor.ipynb   the notebook you run in Colab
└─ scripts/                       the code the notebook calls
   ├─ sources.py                  which datasets, and which folders map to which class
   ├─ fasal_common.py             class list (= model output order), shared helpers
   ├─ download_datasets.py        step 4: Kaggle downloads
   ├─ prepare_dataset.py          step 5: map, exclude web_test, de-duplicate + fix label clashes, balance, split
   ├─ tf_data.py                  image loading + augmentation
   ├─ train.py                    step 7: two-stage MobileNetV3-Large training
   ├─ evaluate.py                 step 8: metrics, confusion matrices, thresholds
   ├─ export_tflite.py            step 9: fasal_model.tflite + labels.txt + model_meta.json
   ├─ evaluate_tflite.py          step 10: TFLite vs Keras parity check (+ web_test with the app's file)
   ├─ web_test.py                 your internet photos: listing, app-like loading, per-class report
   ├─ compare_web_test.py         v1 vs v2 (or any exported models) on web_test, incl. the app's wheat-rust rule
   └─ model_card.py               step 11: model_card.md
```

**The 7 classes**, in model output order: `wheat_healthy`, `wheat_brown_rust`,
`wheat_yellow_rust`, `cotton_healthy`, `cotton_leaf_curl`,
`cotton_bacterial_blight`, `unknown`.

---

## Step-by-step guide (first time: about 2–3 hours, mostly waiting)

### Step 1: Make a Kaggle account and get `kaggle.json` (5 min, once)
1. Go to <https://www.kaggle.com> and sign up (free; Google sign-in is fine).
2. Click your **profile picture** (top right) → **Settings**.
3. Scroll to the **API** section. Click **Create New Token**. Your browser downloads a
   file called **`kaggle.json`**. If Kaggle shows two options, pick the one that
   downloads `kaggle.json` (it may be called *Create Legacy API Key*).
   If Kaggle only shows you a token text, copy it; you can paste it in step 3 of the notebook instead.
4. Keep this file private. It is like a password. **Never put it in the git repo**
   (`.gitignore` already blocks `ml/kaggle.json`).

### Step 2: Create the Drive folder (2 min, once)
1. Open <https://drive.google.com> with the same Google account you will use for Colab.
2. In **My Drive**, click **New → New folder** and name it exactly **`FasalDoctor-ML`**.

### Step 3: Upload the scripts to Drive (2 min; again whenever the scripts change)
1. Open `FasalDoctor-ML`, then click **New → Folder upload**.
2. Choose the repo's **`ml/scripts`** folder
   (`<repo>/ml/scripts`).
3. You should now have `MyDrive/FasalDoctor-ML/scripts/train.py` and the other `.py` files.
   If you upload again later, delete the old `scripts` folder first so you don't get `scripts (1)`.

### Step 4 (optional, recommended): add the SAR-CLD-2024 cotton dataset (5 min)
Cotton leaf curl has only ~420 images on Kaggle. This free dataset adds more.
1. Open <https://data.mendeley.com/datasets/b3jy2p6k8w> and click **Download All** (about 1–2 GB zip).
2. Rename the zip to **`sar_cld_2024.zip`**.
3. Upload it to **`MyDrive/FasalDoctor-ML/manual/`** (create the `manual` folder if needed).

If you skip this, everything still works; the notebook just prints "optional source ... skipping".

### Step 4b (recommended): your web_test photos (10 min)
Internet photos you collected yourself, as a stand-in for what farmers will photograph.
They are **never trained on** and never used to pick thresholds or the best epoch;
step 5 even removes any training image that is the same photo.
1. In `MyDrive/FasalDoctor-ML/` make a folder **`web_test`**.
2. Inside it, make one folder per class, named **exactly** like the labels:
   `wheat_yellow_rust`, `wheat_brown_rust`, `wheat_healthy`, `cotton_leaf_curl`
   (also allowed: `cotton_healthy`, `cotton_bacterial_blight`, and `unknown` for non-leaf photos).
3. Put the photos in (jpg, png, webp are fine; 10+ per class is better than 5).
   Only use photos whose disease you are sure of (e.g. from an extension-service page).

### Step 5: Open the notebook in Colab (2 min)
1. Go to <https://colab.research.google.com>.
2. **File → Upload notebook** → choose `ml/notebooks/train_fasal_doctor.ipynb` from the repo.
3. **Runtime → Change runtime type → Hardware accelerator: T4 GPU → Save.**

### Step 6: Run the cells from top to bottom
Click the ▶ button on each cell (or Shift+Enter) and wait until it finishes before
starting the next one. A spinning circle means it is still working.

| Notebook cell | What happens | Time (free T4) |
|---|---|---|
| **1. Connect Drive** | Asks permission to use your Drive: click **Connect to Google Drive** and allow. Prints the GPU name (should say *Tesla T4*). | 1 min |
| **2. Install packages** | Installs imagehash, kaggle, LiteRT. Prints the TensorFlow version. | 1–2 min |
| **3. Kaggle key** | Click **Choose files** and pick `kaggle.json`. A private copy is saved in your Drive folder so next time it is automatic. | 1 min |
| **3b. web_test** | Counts your `web_test` photos per class and warns about wrongly named folders. Optional. | 1 min |
| **4. Download** | Downloads the 15 Kaggle datasets below (~24 GB) to the Colab machine. | 20–40 min |
| **5. Prepare** | Maps folders to classes, removes `web_test` look-alikes, removes duplicates and fixes label clashes (shows `label_clashes.jpg`), balances sources, splits 70/15/15, makes `test_cross`, adds synthetic bad photos. Saves `data_v2.zip` to Drive. | 15–30 min |
| **6. Look at images** | Shows 6 random training images per class. Check they look right! | 1 min |
| **7. Train** | Stage 1 (frozen backbone) then stage 2 (fine-tuning). One line per epoch. Shows training curves. | 40–80 min |
| **8. Evaluate** | Accuracy and macro-F1, confusion matrices, **per-source accuracy for every wheat class**, the **web_test** table; chooses τ and δ on val. | 4–8 min |
| **9. Export** | Makes `fasal_model.tflite` (float16), `labels.txt`, `model_meta.json` (same format as before, so the app needs no change). | 1–3 min |
| **10. Check TFLite** | Runs the .tflite on every test image and compares with Keras. Must say **PASS**. Then scores `web_test` with the exact file the app ships. | 3–8 min |
| **11. Model card** | Writes `model_card.md` and downloads one zip with everything to your PC. | 1 min |

### If Colab disconnects
Everything important is saved in Drive (`FasalDoctor-ML/data_v2.zip` and
`FasalDoctor-ML/outputs/<run>/`), but the Colab machine itself is wiped.
(The old `data.zip` is the v1 dataset; the notebook never uses it, and you can delete it.)
1. Reconnect (Runtime → Change runtime type → T4 GPU if needed).
2. Run cell **1** with the old run name in `RUN_NAME` (the folder name in `FasalDoctor-ML/outputs/`, e.g. `run_20261130_1405`) and cell **2**. With `RUN_NAME` empty, cell 1 always starts a new run folder named after the date and time, so an earlier run is never overwritten.
3. Run the **⟲ restore** cell instead of cells 3–5.
4. Continue from the cell that was interrupted. (If training was interrupted, run cell 7 again.)

Free Colab gives a limited number of GPU hours per day. If it says no GPU is
available, wait a few hours and try again.

---

## Datasets that are downloaded

| Source (Kaggle) | Used for | Role | Licence (check before publishing) |
|---|---|---|---|
| [kushagra3204/wheat-plant-diseases](https://www.kaggle.com/datasets/kushagra3204/wheat-plant-diseases) (6.6 GB) | wheat healthy, brown rust, yellow rust | train | CC0 |
| [shadabhussain/cgiar-computer-vision-for-crop-disease](https://www.kaggle.com/datasets/shadabhussain/cgiar-computer-vision-for-crop-disease) (3.2 GB) | wheat healthy, leaf (brown) rust | train | unknown, cite ICLR 2020 CGIAR challenge |
| [tolgahayit/yellowrust19-yellow-rust-disease-in-wheat](https://www.kaggle.com/datasets/tolgahayit/yellowrust19-yellow-rust-disease-in-wheat) (1.6 GB) | wheat healthy (class 0), yellow rust (S, MS) | train | unknown, cite Hayit et al. 2021 |
| [olyadgetch/wheat-leaf-dataset](https://www.kaggle.com/datasets/olyadgetch/wheat-leaf-dataset) (1.5 GB) | wheat healthy, stripe rust (Ethiopian field photos) | train (v2; trust 3) | © original authors (Mendeley) |
| [jayaprakashpondy/wheat-leaf-disease](https://www.kaggle.com/datasets/jayaprakashpondy/wheat-leaf-disease) (1.7 GB) | wheat healthy, brown rust, yellow rust (compiled, partly web photos) | train (v2) | CC0 |
| [yilikalfikru/wheat-leaf-disease-dataset-for-dl-classification](https://www.kaggle.com/datasets/yilikalfikru/wheat-leaf-disease-dataset-for-dl-classification) (2.2 GB) | wheat healthy, leaf rust, stripe rust | train (v2) | CC BY 4.0 |
| [shantkumar/yellowrust-2223-dataset](https://www.kaggle.com/datasets/shantkumar/yellowrust-2223-dataset) (0.4 GB) | wheat healthy, yellow rust | train (v2) | CDLA-Permissive 1.0 |
| [sabaunnisa/wheat-rust-disease](https://www.kaggle.com/datasets/sabaunnisa/wheat-rust-disease) (0.1 GB) | wheat healthy, leaf rust, stripe rust | train (v2) | Other (see page) |
| [jocelyndumlao/wheat-nitrogen-deficiency-and-leaf-rust-image](https://www.kaggle.com/datasets/jocelyndumlao/wheat-nitrogen-deficiency-and-leaf-rust-image) (0.3 GB) | wheat healthy, leaf rust (IARI field, India) | **cross test only** (v2) | CC0 |
| [alexzcheny/testdataset](https://www.kaggle.com/datasets/alexzcheny/testdataset) (0.8 GB) | wheat stripe rust (field, original photos only) | **cross test only** (v2) | CC BY-NC 4.0 |
| [seroshkarim/cotton-leaf-disease-dataset](https://www.kaggle.com/datasets/seroshkarim/cotton-leaf-disease-dataset) (0.2 GB, Pakistan) | cotton healthy, curl virus, bacterial blight | train | unknown, cite Noon et al. 2021 |
| [janmejaybhoi/cotton-disease-dataset](https://www.kaggle.com/datasets/janmejaybhoi/cotton-disease-dataset) (0.2 GB) | cotton healthy ("fresh cotton leaf") | train | CC0 |
| [dhamur/cotton-plant-disease](https://www.kaggle.com/datasets/dhamur/cotton-plant-disease) (4.4 GB) | cotton healthy, bacterial blight | **cross test only** | ODbL / © original authors |
| [emmarex/plantdisease](https://www.kaggle.com/datasets/emmarex/plantdisease) (0.3 GB) | `unknown` (pepper/potato/tomato leaves) | train | PlantVillage, cite Hughes & Salathé 2015 |
| [prasunroy/natural-images](https://www.kaggle.com/datasets/prasunroy/natural-images) (0.2 GB) | `unknown` (people, cars, animals…) | train | CC BY-NC-SA 4.0 |
| SAR-CLD-2024 (Mendeley, optional zip) | cotton healthy, curl virus, bacterial blight | train | CC BY 4.0 |

Images of other diseases (stem rust, septoria, fusarium wilt, pests…) are skipped.
Each source has a **label trust** in `scripts/sources.py` (3 = labelled by the authors
with a DOI, 2 = published/challenge set, 1 = compiled upload). When the same photo
appears in two sources with different labels, the more trusted label wins; on equal
trust both copies are dropped. Every source is also capped at 40% of a class.
"Cross test only" sources are never used for training: their score (`test_cross`)
is the honest stand-in for real field photos, so expect it to be lower.

**If a source shows "0 mapped images"** in step 5, its folder names differ from
what `scripts/sources.py` expects. Step 5 prints an **UNMAPPED folders** table
(also saved as `mapping_report.csv`). Add a rule for those folder names in
`sources.py`, upload the scripts again (step 3) and re-run step 5. Folders like
`test` (unlabelled images) being unmapped is normal.

---

## What you get, and what to copy back into the project

Everything is in `MyDrive/FasalDoctor-ML/outputs/<run>/`, and cell 11 downloads
`fasal_model_<run>.zip`. Unzip it on your PC, then copy:

| File | Copy to | Why |
|---|---|---|
| `app_assets/fasal_model.tflite` | `app/src/main/assets/` | the model the app runs (≤ 10 MB) |
| `app_assets/labels.txt` | `app/src/main/assets/` | class names, in output order |
| `app_assets/model_meta.json` | `app/src/main/assets/` | input format + thresholds τ/δ the app reads |
| `report/model_card.md`, `report/*.png` | `docs/ml/` | Project report: metrics, confusion matrices, curves |

Do **not** copy `best_model.keras`, `*.weights.h5`, `predictions_*.npz` or `data.zip`
into the repo; they are large and stay in Drive.

## Targets
- **Macro-F1 ≥ 0.92** on `test` (in-distribution). Shown at the end of cell 8.
- `test_cross` is reported as is (it will be lower; that is expected and honest).
- **TFLite within 1 percentage point** of Keras accuracy (cell 10 prints PASS/FAIL).
- Model **≤ 10 MB** (cell 9). Phone latency **< 300 ms** is measured in Phase 3.

## How the app must feed the model
Centre-crop the photo to a square, resize to **224×224** (bilinear), and pass RGB
values **0–255 as float32** with shape `[1, 224, 224, 3]`. **Do not divide by 255**;
the model normalises inside (`include_preprocessing=True`). The output is 7
softmax probabilities in `labels.txt` order. The app keeps only the chosen crop's
3 classes + `unknown`, renormalises, and accepts the answer only if the top class
is not `unknown`, its probability ≥ τ and it beats the second by ≥ δ. Otherwise it
shows the "retake photo" sheet. τ and δ are in `model_meta.json`.

## Troubleshooting
| Problem | Fix |
|---|---|
| `Scripts not found` in cell 1 | Check the Drive path is exactly `MyDrive/FasalDoctor-ML/scripts/train.py`. |
| `GPU: NONE` | Runtime → Change runtime type → T4 GPU. If none is free, try later. |
| `401 Unauthorized` / `403` on download | Wrong or old `kaggle.json`: make a new token, delete `FasalDoctor-ML/kaggle.json` in Drive, run cell 3 again. |
| Disk full | Runtime → Disconnect and delete runtime, then start again (downloads restart). |
| Out of memory in training | In cell 7 add `--batch 16` at the end of the `train.py` line. |
| Macro-F1 below 0.92 | Look at the confusion matrix: which classes are mixed up? Add the SAR-CLD zip (step 4), check the sample images in cell 6, or train longer: `--epochs-finetune 35`. |
| `EXPORT FAILED` in cell 9 | The export now refuses files under 2 MB, NaN outputs, or answers that differ from Keras, so no broken model is saved. Read the cell 9 output to see which check failed. Trying TF 2.19 can also help: `!pip install -q tensorflow==2.19.1`, restart the session, run cells 1, 2, ⟲ restore, 9, 10, 11. |
| TFLite parity FAIL in cell 10 | Make sure cell 9 ran with the latest `export_tflite.py` (it prints `Export method: keras.export.ExportArchive`). Then re-run cell 10. |
| Only re-export (no retraining) | Upload the changed scripts to `FasalDoctor-ML/scripts/` (choose **Replace existing file**), then run cells 1 (with the old `RUN_NAME`), 2, ⟲ restore, 9, 10, 11. Never re-run cell 7 unless you want a new model. |

---

## Retrain v2: what to do

1. **Drive → `FasalDoctor-ML`**: delete the old **`scripts`** folder, then upload the repo's
   `ml/scripts` folder again (step 3). Cell 1 stops with a message if the old scripts are still there.
2. Upload your **`web_test`** folder (step 4b).
3. Colab: **File → Upload notebook** → the repo's `ml/notebooks/train_fasal_doctor.ipynb`
   (the new version; replace the old one if Colab asks). Runtime → T4 GPU.
4. Run cells **1, 2, 3, 3b, 4, 5, 6, 7, 8, 9, 10, 11** in order, with `RUN_NAME` empty.
   Do **not** run the ⟲ restore cell (there is no v2 data yet). Downloads restart because the Colab disk is new.
5. In cell 5, look at `label_clashes.jpg`: each row is one photo found in two sources. Check
   that the KEPT label looks right (e.g. long yellow-orange stripes = stripe/yellow rust).
6. Write down the results: the test and test_cross macro-F1, the two **per-source wheat tables** (cell 8),
   the **web_test** table from cell 10 (TFLite), and the parity result.
7. Only if the web_test yellow-rust row is good: copy `app_assets/*` into `app/src/main/assets/`.

---

## v2 follow-ups

**Compare models on web_test (runs on any PC, no GPU needed).** v2 is in the app; for v1, use the `app_assets` folder of the v1 run (not published in this repo):

```bash
python ml/scripts/compare_web_test.py --web-test <your web_test folder> \
    --model v1=<v1 app_assets folder> --model v2=app/src/main/assets --out docs/ml/v2
```

You need `tensorflow` (or `ai-edge-litert`), `pillow`, `matplotlib` and `seaborn`. It writes `web_test_v1_vs_v2.md`, `.json` and `.csv`.

**Check the IARI "brown rust" labels (Colab, about 2 min).** v2 calls 92% of these images yellow rust, and `label_clashes.csv` lists the same photos labelled stripe rust in another dataset.

1. Run cell **1** with `RUN_NAME` = `run_20261128`.
2. Paste the code below into a new cell and run it.

It saves `iari_check_grid.jpg` in the run folder. Rows 1–3 are IARI "brown rust" and row 4 is IARI healthy, with the v2 prediction under each image.

How to read it:
- Yellow-orange pustules in **stripes along the veins** mean stripe (yellow) rust.
- **Scattered, round** orange-brown pustules mean leaf (brown) rust.

```python
#@title IARI check: 24 "brown rust" + 8 healthy test_cross images with the v2 prediction
import os, random, subprocess, numpy as np
from PIL import Image, ImageDraw, ImageOps
if not os.path.isdir(f"{DATA}/test_cross"):
    subprocess.run(["unzip", "-q", "-o", DATA_ZIP, "-d", WORK], check=True)
pred = {}
if os.path.exists(f"{RUN}/predictions_test_cross.npz"):
    z = np.load(f"{RUN}/predictions_test_cross.npz")
    names = open(f"{RUN}/labels.txt").read().split()
    pred = {os.path.basename(str(p)): (names[int(q.argmax())], float(q.max())) for p, q in zip(z["paths"], z["probs"])}

def pick(cls, n):
    folder = f"{DATA}/test_cross/{cls}"
    files = sorted(f for f in os.listdir(folder) if f.startswith("wheat_iari__"))
    random.Random(0).shuffle(files)
    return [(cls, f"{folder}/{f}") for f in files[:n]]

items = pick("wheat_brown_rust", 24) + pick("wheat_healthy", 8)
T, CAP, COLS = 300, 36, 8
sheet = Image.new("RGB", (COLS * T, -(-len(items) // COLS) * (T + CAP)), "white")
draw = ImageDraw.Draw(sheet)
for i, (cls, path) in enumerate(items):
    x, y = (i % COLS) * T, (i // COLS) * (T + CAP)
    with Image.open(path) as im:
        sheet.paste(ImageOps.fit(im.convert("RGB"), (T, T)), (x, y))
    draw.text((x + 4, y + T + 2), f"IARI label: {cls[6:]}", fill="black")
    if os.path.basename(path) in pred:
        p, conf = pred[os.path.basename(path)]
        draw.text((x + 4, y + T + 18), f"v2: {p.replace('wheat_', '')} {conf:.0%}", fill="darkred")
out = f"{RUN}/iari_check_grid.jpg"
sheet.save(out, quality=90)
from IPython.display import Image as Show, display
display(Show(out))
print("Saved", out)
```
