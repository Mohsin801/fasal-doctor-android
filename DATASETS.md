# Datasets

These are the image datasets used to train and evaluate the Fasal Doctor model, v2 (`app/src/main/assets/fasal_model.tflite`).

- **No dataset images are included in this repository.** It holds only code, the trained model, and reports that list counts and file names.
- **Credit does not imply permission.** Listing a dataset here gives credit to its authors. It does not mean they gave permission for, or endorse, this project, and it gives you no rights to their images. Check each source page before you use the data.
- **Rights holders:** if you own images or data listed here and want something corrected or removed, please open a GitHub issue in this repository.

## Sources

The list comes from [`ml/scripts/sources.py`](ml/scripts/sources.py), and the image counts from [`docs/ml/v2/dataset_summary.json`](docs/ml/v2/dataset_summary.json). Counts are the images kept in v2 after de-duplication and balancing.

**Use:** "Training" sources were split 70/15/15 into training, validation and test sets. "Evaluation only" sources were never trained on; they form the cross-dataset test.

**Licence:** what the page of the copy we used showed in November 2026, unless a note says otherwise. "Unclear" means a licence or its terms could not be established. "Not verified" means we could not confirm the information.

### Wheat

| Dataset | Author | Licence | v2 images | Use |
|---|---|---|---|---|
| [Wheat Plant Diseases](https://www.kaggle.com/datasets/kushagra3204/wheat-plant-diseases) | Kushagra | CC0: Public Domain | 1,747 | Training |
| [CGIAR Computer Vision for Crop Disease](https://www.kaggle.com/datasets/shadabhussain/cgiar-computer-vision-for-crop-disease) | CIMMYT and partners [1] | **Unclear** [1] | 365 | Training |
| [Yellow-Rust-19](https://www.kaggle.com/datasets/tolgahayit/yellowrust19-yellow-rust-disease-in-wheat) | Hayit, Erbay, Varçın, Hayit, Akci [2] | **Not verified** | 341 | Training |
| [Wheat Leaf Dataset](https://www.kaggle.com/datasets/olyadgetch/wheat-leaf-dataset) | Hawi Getachew [3] | Kaggle copy: data files © original authors. Original record: CC BY 4.0 [3] | 174 | Training |
| [Wheat Leaf Disease](https://www.kaggle.com/datasets/jayaprakashpondy/wheat-leaf-disease) | Jayaprakash Pondy | CC0: Public Domain | 696 | Training |
| [Wheat Leaf Disease Dataset for DL Classification](https://www.kaggle.com/datasets/yilikalfikru/wheat-leaf-disease-dataset-for-dl-classification) | Yilikal Fikru | CC BY 4.0 | 575 | Training |
| [YellowRust_22-23](https://www.kaggle.com/datasets/shantkumar/yellowrust-2223-dataset) | Shant Kumar | CDLA-Permissive-1.0 | 660 | Training |
| [Wheat Rust Disease](https://www.kaggle.com/datasets/sabaunnisa/wheat-rust-disease) | Saba Unnisa | **Unclear** [4] | 608 | Training |
| [Wheat Nitrogen Deficiency and Leaf Rust Image Dataset](https://www.kaggle.com/datasets/jocelyndumlao/wheat-nitrogen-deficiency-and-leaf-rust-image) | Sunny Arya [5] | Kaggle copy: CC0. Original record: CC BY 4.0 [5] | 686 | Evaluation only |
| [Field-acquired Plant Disease Dataset](https://www.kaggle.com/datasets/alexzcheny/testdataset) | Not verified [6] | CC BY-NC 4.0 (non-commercial) | 80 | Evaluation only |

### Cotton

| Dataset | Author | Licence | v2 images | Use |
|---|---|---|---|---|
| [Cotton Leaf Disease Dataset](https://www.kaggle.com/datasets/seroshkarim/cotton-leaf-disease-dataset) | Noon, Amjad, Qureshi, Mannan [7] | Unknown on Kaggle | 274 | Training |
| [Cotton Disease Dataset](https://www.kaggle.com/datasets/janmejaybhoi/cotton-disease-dataset) | Janmejay Bhoi | CC0: Public Domain | 260 | Training |
| [SAR-CLD-2024](https://data.mendeley.com/datasets/b3jy2p6k8w) | Bishshash, Nirob, Shikder, Sarower [8] | CC BY 4.0 | 413 | Training |
| [Cotton Plant Disease](https://www.kaggle.com/datasets/dhamur/cotton-plant-disease) | Dhamur | ODbL (database); contents © original authors | 877 | Evaluation only |

### Other plants and objects (`unknown` class)

| Dataset | Author | Licence | v2 images | Use |
|---|---|---|---|---|
| [PlantVillage](https://www.kaggle.com/datasets/emmarex/plantdisease) (Kaggle copy by `emmarex`) | Hughes, Salathé [9] | Unknown on Kaggle (this copy) | 851 | Training |
| [Natural Images](https://www.kaggle.com/datasets/prasunroy/natural-images) | Roy et al. [10] | CC BY-NC-SA 4.0 (non-commercial) | 700 | Training |

**Total:** 9,307 images from 16 datasets: 7,664 from the 13 training sources and 1,643 from the 3 evaluation-only sources. Our scripts also made **309 synthetic** bad photos (blurred, dark or washed out) for the `unknown` class, which brings v2 to 9,616 images.

## Notes and citations

1. **CGIAR:** ICLR 2020 Workshop Challenge #1, CGIAR Computer Vision for Crop Disease, hosted on Zindi. The images are from CIMMYT and partners, and partly from Google Images. The Kaggle copy lists its licence as unknown.
2. **Yellow-Rust-19:** Hayit T., Erbay H., Varçın F., Hayit F., Akci N. (2021). Determination of the severity level of yellow rust disease in wheat by using convolutional neural networks. *Journal of Plant Pathology* 103(3), 923–934. [doi:10.1007/s42161-021-00886-2](https://doi.org/10.1007/s42161-021-00886-2)
3. **Wheat Leaf Dataset:** Getachew H. (2021). Wheat Leaf Dataset. Mendeley Data, V1. [doi:10.17632/wgd66f8n6h.1](https://doi.org/10.17632/wgd66f8n6h.1). The author and the CC BY 4.0 licence are from this DOI record. We used the Kaggle copy.
4. **Wheat Rust Disease:** Kaggle shows "Other (specified in description)", but we found no licence terms in the description.
5. **Wheat Nitrogen Deficiency and Leaf Rust:** Arya S. (2020). Wheat nitrogen deficiency and leaf rust image dataset. Mendeley Data, V1. [doi:10.17632/th422bg4yd.1](https://doi.org/10.17632/th422bg4yd.1). The author and the CC BY 4.0 licence are from this DOI record. We used the Kaggle copy, uploaded by `jocelyndumlao`, which shows CC0.
6. **Field-acquired Plant Disease Dataset:** cited by its source page, Kaggle [`alexzcheny/testdataset`](https://www.kaggle.com/datasets/alexzcheny/testdataset). The author's name is not verified. We used only the original wheat stripe rust photos.
7. **Cotton Leaf Disease Dataset:** Noon S.K., Amjad M., Qureshi M.A., Mannan A. (2021). Computationally light deep learning framework to recognize cotton leaf diseases. *Journal of Intelligent & Fuzzy Systems* 40(6). [doi:10.3233/JIFS-210516](https://doi.org/10.3233/JIFS-210516). The Kaggle copy was uploaded by `seroshkarim`.
8. **SAR-CLD-2024:** Bishshash P., Nirob M.A.S., Shikder M.H., Sarower A. (2024). SAR-CLD-2024: A Comprehensive Dataset for Cotton Leaf Disease Detection. Mendeley Data, V2. [doi:10.17632/b3jy2p6k8w.2](https://doi.org/10.17632/b3jy2p6k8w.2)
9. **PlantVillage:** Hughes D.P., Salathé M. (2015). An open access repository of images on plant health to enable the development of mobile disease diagnostics. [arXiv:1511.08060](https://arxiv.org/abs/1511.08060)
10. **Natural Images:** Roy P., Ghosh S., Bhattacharya S., Pal U. (2018). Effects of Degradations on Deep Neural Network Architectures. [arXiv:1807.10108](https://arxiv.org/abs/1807.10108)

**Where no paper or DOI is cited**, the author is the Kaggle uploader's name. Who took the original photos is not verified.

**Uploads overlap.** We found the same photos in more than one dataset, so a licence chosen by an uploader may not cover every photo in that upload. The pairs whose labels disagreed are in [`docs/ml/v2/label_clashes.csv`](docs/ml/v2/label_clashes.csv).

**Changes we made:** we selected classes, removed duplicates, capped the number of images per source, and resized, cropped and augmented the images for training.

**Web-photo test:** the 74 internet photos behind the "web photos" result were collected by hand for evaluation only. Their authors and licences are not verified, and the photos are not in this repository.

## What this means for the model

Some of the training data is non-commercial (CC BY-NC-SA 4.0), and some has an unknown, unclear or unverified licence. The model weights are therefore for **educational and non-commercial use only** and are not covered by the MIT License. See [License in the README](README.md#license).

Licence texts: [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/) · [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) · [CC BY-NC 4.0](https://creativecommons.org/licenses/by-nc/4.0/) · [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/) · [CDLA-Permissive-1.0](https://cdla.dev/permissive-1-0/) · [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/)
