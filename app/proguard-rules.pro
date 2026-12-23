# R8 keep rules for the release build (optimization.enable = true in app/build.gradle.kts).
#
# Most libraries ship their own consumer rules inside the AAR, and R8 applies them automatically:
# Firebase (Auth, Firestore, AI Logic, App Check), Room (keeps the generated *_Impl classes),
# Hilt/Dagger, WorkManager (keeps worker constructors), Navigation, CameraX, Credential Manager.
# AAPT2 also adds rules for every class named in XML (layouts, manifest, navigation graph).
# The rules below cover only what those miss.

# ---- Crash reports: keep file names and line numbers so stack traces stay readable ----
# (decode obfuscated names with app/build/outputs/mapping/release/mapping.txt)
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ---- LiteRT (TensorFlow Lite runtime) ----
# The native library calls back into Java classes by name over JNI. LiteRT's own rules keep only
# @UsedByReflection members, so keep the whole runtime API to be safe (it is small).
-keep class org.tensorflow.lite.** { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}
# Optional delegates (GPU, NNAPI extras) that this app does not include.
-dontwarn org.tensorflow.lite.gpu.**
-dontwarn org.tensorflow.lite.**

# ---- osmdroid (OpenStreetMap) ----
# osmdroid ships no consumer rules. It references optional classes (e.g. for MBTiles / SQLite
# archives) that are not on the classpath.
-dontwarn org.osmdroid.**

# ---- App code ----
# Firestore documents are written and read as plain maps (ScanDocument.kt, OutbreakRemoteDataSource.kt),
# not with toObject(), so no model classes need keeping. JSON assets are parsed with org.json.
