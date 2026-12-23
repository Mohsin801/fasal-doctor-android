# Fasal Doctor (فصل ڈاکٹر)

An Android app that helps farmers in Pakistan check **wheat and cotton leaves** for disease. The farmer photographs a leaf, an on-device model finds the likely disease **without internet**, and the app shows the result and treatment advice in **Urdu** (or English), with voice.

Semester project for the Mobile Application Development course, BSCS-7A, 2026. Built only on free services: no paid APIs, no credit card, no Play Store.

> ⚠️ Fasal Doctor is a decision aid, not a diagnosis. Always confirm with your local agriculture officer before you spray.

## Features

- **Offline disease detection.** A MobileNetV3 model (LiteRT, 6 MB) runs on the phone. The farmer first picks the crop, and the model then checks for:
  - **Wheat:** healthy, brown (leaf) rust, yellow (stripe) rust
  - **Cotton:** healthy, leaf curl virus, bacterial blight
  - It also has an `unknown` class for other plants, objects and blurry or dark photos. Unsure results ask for a retake instead of guessing.
- **Wheat-rust safety rule.** The two rusts look alike in field photos. When the model is unsure between them, the app says "Wheat rust (likely X)" and gives the shared rust advice.
- **Camera and gallery.** CameraX with a leaf guide, flash and tap-to-focus. The Photo Picker needs no storage permission.
- **Results.** Symptoms, treatment and prevention, read aloud with Android text-to-speech (Urdu or English).
- **History.** Every scan is saved on the phone (Room), with crop filters and swipe-to-delete with undo. Photos never leave the phone.
- **Accounts.** Google Sign-In (Credential Manager), email and password, or a guest account that can later be upgraded without losing history.
- **Cloud sync.** Scan metadata (no photos) syncs to Firestore, so history survives a reinstall.
- **Outbreak map.** An OpenStreetMap map of Pakistan's districts, coloured by the number of disease reports in the last 30 or 90 days. The district is picked on the phone from coarse location. Only weekly district counters are stored, never coordinates.
- **AI assistant.** A Gemini chat about crops and diseases, with streaming replies, "Ask about this result", and a cap of 20 questions per account per day. Questions are sent to Google's Gemini to get an answer. Chat history is saved on the phone and is not synced to Firestore, but Android's own backup may include it.
- **Urdu first.** Right-to-left layout with the Noto Nastaliq Urdu font, plus English, and light and dark themes.

## Screenshots

| Home | Scan | Result (Urdu) |
|---|---|---|
| ![Home](docs/screenshots/02_home_recent_scans_end_ur_dark.png) | ![Scan](docs/screenshots/03_scan_controls_ur_dark.png) | ![Result Urdu](docs/screenshots/04_result_sections_ur.png) |

| Result (English) | AI assistant |
|---|---|
| ![Result English](docs/screenshots/06_result_bullets_en_light.png) | ![Assistant](docs/screenshots/07_chat_bullets_en_light.png) |

## Tech stack

| Area | Technology |
|---|---|
| Language and build | Kotlin 2.4, AGP 9.4.1 (built-in Kotlin), Gradle version catalog, KSP, Java 17 |
| Android | minSdk 24, targetSdk/compileSdk 37, edge-to-edge |
| UI | XML Views + ViewBinding, Material 3, Navigation Component (single activity, bottom navigation), Coil, Shimmer |
| Dependency injection | Hilt (including `@HiltWorker`) |
| Async | Kotlin Coroutines and Flow |
| On-device ML | LiteRT (TensorFlow Lite) 2.4.1, MobileNetV3-Large, float16 |
| Camera | CameraX, Photo Picker, ExifInterface |
| Local data | Room (source of truth), DataStore |
| Background work | WorkManager (sync and outbreak reports) |
| Firebase (Spark plan) | Authentication, Cloud Firestore, App Check, AI Logic (Gemini Developer API) |
| Map | osmdroid (OpenStreetMap), geoBoundaries district polygons |
| Voice | Android TextToSpeech |
| ML training | Python, TensorFlow/Keras on Google Colab (see [`ml/README.md`](ml/README.md)) |
| Tests | JUnit 4, Robolectric, kotlinx-coroutines-test |

## Architecture

The app uses **MVVM** with Clean Architecture layers. It is a single Gradle module, with the layers as packages under `pk.fasaldoctor.app`:

```
presentation/<feature>/   Fragment (View) + ViewModel (StateFlow) + adapters
        │  calls
domain/                   Pure Kotlin: models, repository interfaces, use cases
        ▲  implements
data/                     Room, DataStore, LiteRT classifier, Firestore, AI Logic,
                          WorkManager workers, repository implementations
core/                     Hilt modules, connectivity, locale, UI helpers
```

- **View → ViewModel:** Fragments observe the ViewModel's `StateFlow` with lifecycle-aware collection and send user events to it. ViewModels never touch Android views.
- **ViewModel → domain:** ViewModels call use cases (for example `ClassifyLeafUseCase` and `SendChatMessageUseCase`), which depend only on repository interfaces.
- **Offline first:** Room is the source of truth. `SyncWorker` uploads pending scans and downloads newer ones when online. Guests are not synced.
- **One class per external service:** `AuthRepository` (Firebase Auth), `ScanRemoteDataSource` and `OutbreakRemoteDataSource` (Firestore), and `GeminiChatDataSource` (AI Logic).
- **Navigation:** One `MainActivity` hosts a `NavHostFragment` and a `BottomNavigationView` (Home, Scan, History, Assistant, Profile). Each tab keeps its own back stack.

## Setup

### Requirements
- An Android Studio version that supports **AGP 9.4.1**
- JDK 17 or newer
- Android SDK 37
- An Android phone (API 24+) for the camera

### 1. Create your own Firebase project (free Spark plan)
The repo does not include any Firebase configuration. **The build fails until you add your own `app/google-services.json`.**

1. In the [Firebase console](https://console.firebase.google.com/), create a project. You do not need Google Analytics, and you should stay on the **Spark** plan.
2. **Add an Android app** with package name `pk.fasaldoctor.app`.
   - Add your debug **SHA-1**, which `./gradlew signingReport` prints. Google Sign-In needs it.
3. Download **`google-services.json`** and put it in `app/`. It is git-ignored; never commit it.
4. **Authentication → Sign-in method:** enable **Google**, **Email/Password** and **Anonymous**.
   - If you added the SHA-1 after downloading the file, download it again so it contains the Web OAuth client.
5. **Firestore Database:** create a database, then paste [`firebase/firestore.rules`](firebase/firestore.rules) into **Rules** and publish.
6. **AI Logic** (for the assistant): enable it and choose the **Gemini Developer API** (free tier).
   - The model name is set in `GeminiChatDataSource.MODEL_NAME`.
7. **App Check:**
   - Register the app (any provider; the app uses the **debug provider**, see Limitations).
   - Install and open the app, go to **Settings**, tap **App version** 7 times and copy the token.
   - Add the token under **App Check → Apps → ⋮ → Manage debug tokens**.
   - Then you can enforce App Check for AI Logic.

You don't need Cloud Storage, Cloud Functions or a Maps API key.

### 2. Build and run
```bash
./gradlew assembleDebug        # app/build/outputs/apk/debug/
./gradlew installDebug         # install on a connected phone
./gradlew testDebugUnitTest    # JVM unit tests
```

### 3. Release build (optional)
1. Create a keystore, then create a git-ignored `keystore.properties` in the repo root with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`.
2. Run `./gradlew assembleRelease`. R8 is on and the APK is named `FasalDoctor-<version>-release.apk`.
3. Add the release SHA-1 and SHA-256 to Firebase, or Google Sign-In fails in release builds.

### 4. Retrain the model (optional)
See [`ml/README.md`](ml/README.md). It covers downloading the datasets, de-duplicating, training on free Colab, exporting to TFLite and the evaluation reports in [`docs/ml/`](docs/ml/).

## Model results

The app ships model **v2**: MobileNetV3-Large, 224×224, float16, 6.05 MB, trained on public datasets only. The full details are in the [model card](docs/ml/v2/model_card.md).

| Test set | Images | Accuracy | Macro-F1 |
|---|---|---|---|
| **Test** (same sources as training, unseen images) | 1,196 | **96.6%** | **0.960** |
| **Cross-dataset** (whole sources never seen in training) | 1,643 | 55.8% | 0.533 |

**Web photos:** we hand-collected 74 internet photos. They were never trained on, and look-alikes were removed from the training data. Accuracy is measured with the crop chosen, as in the app.

| Class | Photos | v1 | **v2 (shipped)** |
|---|---|---|---|
| Wheat healthy | 18 | 88.9% | 88.9% |
| Wheat brown rust | 19 | 100.0% | 100.0% |
| Wheat yellow rust | 19 | 5.3% | 57.9% |
| Cotton leaf curl | 18 | 83.3% | 88.9% |
| **All web photos** | **74** | **68.9%** | **83.8%** |

With the app's confidence rule, v2 answers 85.1% of web photos, and 85.7% of those answers are right. The rest ask for a retake. With the wheat-rust safety rule, no web photo of yellow rust is confidently named brown rust. The model took about 20–40 ms per photo on the phone; this figure comes from two scans on one phone and is not a benchmark. The full comparison is in [`docs/ml/v2/web_test_v1_vs_v2.md`](docs/ml/v2/web_test_v1_vs_v2.md).

## Limitations

- **Narrow scope.** It handles only wheat and cotton, with three conditions each. Other diseases (for example stem rust, septoria, fusarium wilt), pests and severity are out of scope.
- **Real-world accuracy is lower than the test score.** Accuracy drops to about 56% on unseen datasets.
  - The two wheat rusts are still often confused on field photos, which is why the "Wheat rust (likely X)" rule exists.
  - The web-photo test is small (74 photos) and does not cover healthy cotton or bacterial blight.
  - No photos from our own fields were used.
- **Advice is general.** The treatment texts were written from public sources and are not reviewed by an agronomist. Chemical advice is generic; follow the product label and your local agriculture officer.
- **App Check uses the debug provider in every build, release included.** The APK is sideloaded, not installed from the Play Store, so Play Integrity cannot be used.
  - Each phone's debug token must be added by hand in the Firebase console.
  - A registered token is a bearer secret: anyone who extracts it can call AI Logic as that phone. On the Spark plan this can only use up the free Gemini quota, never cost money. Delete tokens you no longer need.
  - **This is not suitable for production.** A Play Store build should switch to the Play Integrity provider.
- **Free-tier limits.** The assistant depends on the Gemini free tier, so it can be busy or rate-limited. The app also caps each account at 20 questions per day.
- **Voice.** Urdu speech needs Google's Urdu text-to-speech voice on the phone. The app offers to install it, but some phones lack it.
- **Map data.** District boundaries are from 2019 (126 districts). Outbreak counts are unverified self-reports from app users. Guest scans are counted on the map but not synced.

## Dataset credits

The model was trained and evaluated on 16 public datasets (9,307 images in v2), plus 309 synthetic images made by our scripts. Their licences are mixed: some are non-commercial, and some are unknown, unclear or not verified.
**No dataset images are included in this repository.** Authors, links, licences, image counts and citations for every source are in **[DATASETS.md](DATASETS.md)**.

Other third-party content in the app:

| Content | Licence |
|---|---|
| [Noto Nastaliq Urdu](https://github.com/notofonts/nastaliq) font (line metrics adjusted by `tools/fonts/fix_nastaliq_metrics.py`) | SIL Open Font License 1.1 ([text](app/src/main/assets/licenses/noto_nastaliq_urdu_OFL.txt)) |
| District boundaries: [geoBoundaries](https://www.geoboundaries.org) gbOpen PAK ADM2 | CC BY 4.0 ([details](app/src/main/assets/licenses/geoboundaries_PAK_ADM2.txt)) |
| Map tiles: © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors | ODbL |
| Open-source libraries (AndroidX, Material, Firebase SDKs, LiteRT, osmdroid, Coil, Hilt, …) | Each under its own licence, mostly Apache 2.0 |

## License

**Our source code** is released under the [MIT License](LICENSE). This includes the Kotlin, XML, Gradle and Python code and our documentation.

**The model weights are NOT under the MIT License.** This applies to `app/src/main/assets/fasal_model.tflite`.
- They are provided for **educational and non-commercial use only**.
- The model was trained on datasets with **mixed licences, some non-commercial (CC BY-NC-SA 4.0) and some unknown, unclear or not verified** (see [DATASETS.md](DATASETS.md)).
- If you need a model for commercial use, retrain it on data whose licences allow that.

The fonts, district boundaries and map tiles stay under their own licences, listed above.

## Team

- **Muhammad Mohsin Hassan**
- **Abdullah Zamir**
- **Zaid Bin Aamir**
