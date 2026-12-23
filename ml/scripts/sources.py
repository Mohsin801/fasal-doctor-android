"""Where the training images come from, and how their folders map to our classes.

Every source is a dict:
  name         short id; also the prefix of every prepared file name
  kaggle       Kaggle dataset slug (owner/dataset), downloaded with the Kaggle API
  manual_zip   instead of `kaggle`: a zip you download yourself and put in
               MyDrive/FasalDoctor-ML/manual/ (the source is skipped if it is missing)
  role         "train"  -> used for train/val/test (split 70/15/15)
               "cross"  -> whole source held out as test_cross (cross-dataset test)
  max_per_class  at most this many images per class are taken from this source
  label_trust  1 (default) = labels from an unknown or compiled upload, 2 = a published or
               challenge dataset, 3 = labelled by the original authors with a paper/DOI.
               When the same photo appears in two sources with DIFFERENT labels, the copy
               from the more trusted source is kept with its label and the other copy is
               dropped; on equal trust both are dropped (we cannot tell which is right).
  skip_folders folder names (whole name, case-insensitive) whose images are ignored in
               this source, e.g. pre-augmented copies
  rules        list of (folder phrase, class or None). For every image we look at
               its folder names from the deepest one upwards. The first folder that
               matches a phrase decides the class; None means "skip these images".
               Phrases match whole words after lower-casing and turning _ - . into
               spaces, so "brown rust" matches "Brown_Rust" and "brown-rust".
               A phrase starting with "=" must equal the whole folder name ("=s").
               "*" matches any folder (used for the unknown sources).
  licence, url, citation   for the model card, the report and the About screen

If prepare_dataset.py reports a source with 0 mapped images, look at the
"UNMAPPED folders" table it prints and add a rule here.
Licences are as shown on each page in Nov 2026; re-check before submission.

Dataset v2 (retrain after the phone test, Nov 2026)
  * wheat_getch (Ethiopian field photos labelled by the authors) moved from cross to
    train with label_trust 3: 208 kushagra "Brown Rust" images were copies of its
    STRIPE rust photos, i.e. field stripe rust labelled as brown rust.
  * more stripe/yellow rust sources with field and web photos (jaya, yilikal,
    yr2223, sabaunnisa); YR19 capped lower; prepare_dataset.py also caps every
    source at a share of each class (--max-source-share).
  * new wheat cross test: IARI field photos (leaf rust + healthy, India) and
    Field-acquired Plant Disease Dataset stripe rust (original photos only).
"""

SOURCES = [
    # ------------------------------------------------------------- wheat ---
    dict(
        name="wheat_kushagra",
        kaggle="kushagra3204/wheat-plant-diseases",
        role="train",
        max_per_class=1200,
        label_trust=1,  # its "Brown Rust" folder holds stripe-rust copies (see the v2 note above)
        rules=[
            ("brown rust", "wheat_brown_rust"),
            ("leaf rust", "wheat_brown_rust"),
            ("yellow rust", "wheat_yellow_rust"),
            ("stripe rust", "wheat_yellow_rust"),
            ("healthy", "wheat_healthy"),
        ],
        licence="CC0: Public Domain",
        url="https://www.kaggle.com/datasets/kushagra3204/wheat-plant-diseases",
        citation="Kushagra, Wheat Plant Diseases dataset, Kaggle (14,155 images, 15 classes).",
    ),
    dict(
        name="wheat_cgiar",
        kaggle="shadabhussain/cgiar-computer-vision-for-crop-disease",
        role="train",
        max_per_class=1000,
        label_trust=2,
        rules=[
            ("healthy wheat", "wheat_healthy"),
            ("healthy", "wheat_healthy"),
            ("leaf rust", "wheat_brown_rust"),
            ("stem rust", None),  # not one of our classes
        ],
        licence="Unknown on Kaggle (ICLR 2020 CGIAR challenge data, CIMMYT)",
        url="https://www.kaggle.com/datasets/shadabhussain/cgiar-computer-vision-for-crop-disease",
        citation="ICLR 2020 Workshop Challenge #1: CGIAR Computer Vision for Crop Disease (Zindi); images by CIMMYT and partners.",
    ),
    dict(
        name="wheat_yr19",
        kaggle="tolgahayit/yellowrust19-yellow-rust-disease-in-wheat",
        role="train",
        max_per_class=350,  # lab-style close-ups: v1 learned their style, not the disease
        label_trust=2,
        rules=[
            ("=0", "wheat_healthy"),       # no disease
            ("=s", "wheat_yellow_rust"),   # susceptible
            ("=ms", "wheat_yellow_rust"),  # moderately susceptible
            ("=r", None), ("=mr", None), ("=mrms", None),  # mixed / unclear
        ],
        licence="Unknown on Kaggle (Yellow-Rust-19)",
        url="https://www.kaggle.com/datasets/tolgahayit/yellowrust19-yellow-rust-disease-in-wheat",
        citation="Hayit T. et al., Determination of the severity level of yellow rust disease in wheat by using convolutional neural networks, J. Plant Pathology, 2021 (Yellow-Rust-19).",
    ),
    dict(
        name="wheat_getch",
        kaggle="olyadgetch/wheat-leaf-dataset",
        role="train",  # v2: was "cross", but kushagra contains copies of it
        max_per_class=800,
        label_trust=3,  # labelled by the authors (Mendeley, DOI)
        rules=[
            ("stripe rust", "wheat_yellow_rust"),
            ("yellow rust", "wheat_yellow_rust"),
            ("healthy", "wheat_healthy"),
            ("septoria", None),
        ],
        licence="Kaggle copy: data files (c) original authors; original record: CC BY 4.0 (Mendeley Data wgd66f8n6h)",
        url="https://www.kaggle.com/datasets/olyadgetch/wheat-leaf-dataset",
        citation="Getachew H. (Hawi Getachew), Wheat Leaf Dataset, Mendeley Data, 2021, doi:10.17632/wgd66f8n6h.1",
    ),
    dict(
        name="wheat_jaya",
        kaggle="jayaprakashpondy/wheat-leaf-disease",
        role="train",
        max_per_class=900,
        label_trust=1,  # compiled from several sources, partly web photos
        rules=[
            ("brown rust", "wheat_brown_rust"),
            ("yellow rust", "wheat_yellow_rust"),
            ("healthy", "wheat_healthy"),
            ("loose smut", None),
            ("septoria", None),
        ],
        licence="CC0: Public Domain",
        url="https://www.kaggle.com/datasets/jayaprakashpondy/wheat-leaf-disease",
        citation="Jayaprakash Pondy, Wheat Leaf Disease dataset, Kaggle.",
    ),
    dict(
        name="wheat_yilikal",
        kaggle="yilikalfikru/wheat-leaf-disease-dataset-for-dl-classification",
        role="train",
        max_per_class=700,
        label_trust=1,
        rules=[
            ("stripe rust", "wheat_yellow_rust"),
            ("leaf rust", "wheat_brown_rust"),
            ("healthy", "wheat_healthy"),
            ("fhb", None),
            ("septoria", None),
        ],
        licence="CC BY 4.0",
        url="https://www.kaggle.com/datasets/yilikalfikru/wheat-leaf-disease-dataset-for-dl-classification",
        citation="Yilikal Fikru, Wheat Leaf Disease Dataset for DL Classification, Kaggle (CC BY 4.0).",
    ),
    dict(
        name="wheat_yr2223",
        kaggle="shantkumar/yellowrust-2223-dataset",
        role="train",
        max_per_class=600,  # 5,000 per class with many near-copies; dedupe + this cap keep it small
        label_trust=1,
        rules=[
            ("=rust", "wheat_yellow_rust"),  # "yellow rust and healthy leaves dataset of wheat"
            ("healthy", "wheat_healthy"),
        ],
        licence="Community Data License Agreement - Permissive 1.0",
        url="https://www.kaggle.com/datasets/shantkumar/yellowrust-2223-dataset",
        citation="Shant Kumar, YellowRust_22-23 dataset, Kaggle (CDLA-Permissive-1.0).",
    ),
    dict(
        name="wheat_sabaunnisa",
        kaggle="sabaunnisa/wheat-rust-disease",
        role="train",
        max_per_class=500,
        label_trust=1,
        rules=[
            ("stripe rust", "wheat_yellow_rust"),
            ("leaf rust", "wheat_brown_rust"),
            ("healthy", "wheat_healthy"),
            ("stem rust", None),
        ],
        licence="Other (specified on the Kaggle page)",
        url="https://www.kaggle.com/datasets/sabaunnisa/wheat-rust-disease",
        citation="Saba Unnisa, Wheat Rust Disease dataset, Kaggle.",
    ),
    # Wheat cross test (never trained on): field photos from other places and cameras.
    dict(
        name="wheat_iari",
        kaggle="jocelyndumlao/wheat-nitrogen-deficiency-and-leaf-rust-image",
        role="cross",  # IARI field, India, phone camera (Sony IMX363)
        max_per_class=400,
        label_trust=3,
        rules=[
            ("=diseased", "wheat_brown_rust"),  # WheatLeafRust/*/diseased = leaf rust
            ("=control", "wheat_healthy"),
            ("*", None),  # nitrogen-deficiency images, if present
        ],
        licence="Kaggle copy: CC0; original record: CC BY 4.0 (Mendeley Data th422bg4yd)",
        url="https://www.kaggle.com/datasets/jocelyndumlao/wheat-nitrogen-deficiency-and-leaf-rust-image",
        citation="Arya S. (Sunny Arya), Wheat nitrogen deficiency and leaf rust image dataset, Mendeley Data, 2020, doi:10.17632/th422bg4yd.1 (IARI, rabi 2019-20)",
    ),
    dict(
        name="wheat_fieldplant",
        kaggle="alexzcheny/testdataset",
        role="cross",
        max_per_class=400,
        label_trust=2,
        skip_folders=["dataset"],  # "Dataset/" holds augmented copies; use "OriginalData/" only
        rules=[
            ("stripe rust", "wheat_yellow_rust"),
            ("*", None),  # cedar apple rust, soybean bacterial blight
        ],
        licence="CC BY-NC 4.0 (non-commercial use only)",
        url="https://www.kaggle.com/datasets/alexzcheny/testdataset",
        citation="Field-acquired Plant Disease Dataset (wheat stripe rust originals), Kaggle alexzcheny/testdataset.",
    ),
    # ------------------------------------------------------------ cotton ---
    dict(
        name="cotton_noon",
        kaggle="seroshkarim/cotton-leaf-disease-dataset",
        role="train",
        max_per_class=1500,
        label_trust=2,
        rules=[
            ("bacterial blight", "cotton_bacterial_blight"),
            ("curl virus", "cotton_leaf_curl"),
            ("leaf curl", "cotton_leaf_curl"),
            ("healthy", "cotton_healthy"),
            ("fussarium wilt", None), ("fusarium wilt", None),
        ],
        licence="Unknown on Kaggle (collected in Pakistan; cite the paper)",
        url="https://www.kaggle.com/datasets/seroshkarim/cotton-leaf-disease-dataset",
        citation="Noon S.K., Amjad M. et al., Computationally light deep learning framework to recognize cotton leaf diseases, J. Intelligent & Fuzzy Systems, 2021.",
    ),
    dict(
        name="cotton_janmejay",
        kaggle="janmejaybhoi/cotton-disease-dataset",
        role="train",
        max_per_class=1000,
        rules=[
            ("fresh cotton leaf", "cotton_healthy"),
            ("diseased cotton leaf", None),  # disease not named, cannot be used
            ("fresh cotton plant", None),    # whole plants, not leaves
            ("diseased cotton plant", None),
        ],
        licence="CC0: Public Domain",
        url="https://www.kaggle.com/datasets/janmejaybhoi/cotton-disease-dataset",
        citation="Janmejay Bhoi, Cotton Disease Dataset, Kaggle.",
    ),
    dict(
        name="cotton_sarcld",
        manual_zip="sar_cld_2024.zip",  # optional, see ml/README.md step 4
        role="train",
        max_per_class=1000,
        label_trust=3,
        rules=[
            ("bacterial blight", "cotton_bacterial_blight"),
            ("curl virus", "cotton_leaf_curl"),
            ("leaf curl", "cotton_leaf_curl"),
            ("healthy", "cotton_healthy"),
            ("*", None),  # herbicide damage, jassids, reddening, variegation
        ],
        licence="CC BY 4.0 (Mendeley Data)",
        url="https://data.mendeley.com/datasets/b3jy2p6k8w",
        citation="Bishshash P., Shikder M.H. et al., SAR-CLD-2024: A Comprehensive Dataset for Cotton Leaf Disease Detection, Mendeley Data, doi:10.17632/b3jy2p6k8w",
    ),
    dict(
        name="cotton_dhamur",
        kaggle="dhamur/cotton-plant-disease",
        role="cross",  # different country and camera, never seen in training
        max_per_class=500,
        rules=[
            ("bacterial blight", "cotton_bacterial_blight"),
            ("healthy", "cotton_healthy"),
            ("*", None),  # aphids, army worm, powdery mildew, target spot
        ],
        licence="ODbL (database); contents (c) original authors",
        url="https://www.kaggle.com/datasets/dhamur/cotton-plant-disease",
        citation="Dhamur, Cotton Plant Disease dataset, Kaggle.",
    ),
    # ----------------------------------------------------------- unknown ---
    dict(
        name="unk_plantvillage",
        kaggle="emmarex/plantdisease",
        role="train",
        max_per_class=1400,
        rules=[("*", "unknown")],  # pepper, potato, tomato leaves = "other plant"
        licence="PlantVillage images; Kaggle lists Unknown (original: Hughes & Salathe 2015)",
        url="https://www.kaggle.com/datasets/emmarex/plantdisease",
        citation="Hughes D.P., Salathe M., An open access repository of images on plant health, arXiv:1511.08060, 2015.",
    ),
    dict(
        name="unk_natural",
        kaggle="prasunroy/natural-images",
        role="train",
        max_per_class=700,
        rules=[("*", "unknown")],  # people, cars, animals, flowers, fruit...
        licence="CC BY-NC-SA 4.0 (non-commercial use only)",
        url="https://www.kaggle.com/datasets/prasunroy/natural-images",
        citation="Roy P. et al., Effects of Degradations on Deep Neural Network Architectures, arXiv:1807.10108, 2018 (Natural Images).",
    ),
]

# Folders whose name contains one of these words are skipped everywhere.
# Pre-augmented copies would leak between train and test.
IGNORE_FOLDER_WORDS = ["augment", "augmented", "__macosx"]
