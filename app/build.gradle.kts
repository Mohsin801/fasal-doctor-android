import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.navigation.safeargs)
    // Reads app/google-services.json (git-ignored; download it from the Firebase console).
    alias(libs.plugins.google.services)
}

/** Keys `keystore.properties` must define (non-blank) for release signing. */
val releaseSigningKeys = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")

/**
 * Release signing, read from the git-ignored `keystore.properties` in the repo root (null when absent).
 * A file that exists but lacks a key fails the build, naming only the missing keys (never a value).
 */
val releaseSigning: Properties? = rootProject.file("keystore.properties")
    .takeIf { it.isFile }
    ?.let { file -> Properties().apply { file.inputStream().use(::load) } }
    ?.also { props ->
        val missing = releaseSigningKeys.filter { props.getProperty(it).isNullOrBlank() }
        if (missing.isNotEmpty()) {
            throw GradleException(
                "keystore.properties is missing or has an empty value for: ${missing.joinToString()}. " +
                    "Add these keys, or delete keystore.properties to build an unsigned release APK.",
            )
        }
    }

val appVersionName = "1.0.1"

// APK names: FasalDoctor-1.0.1-release.apk / FasalDoctor-1.0.1-debug.apk
base {
    archivesName = "FasalDoctor-$appVersionName"
}

android {
    namespace = "pk.fasaldoctor.app"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "pk.fasaldoctor.app"
        minSdk = 24
        targetSdk = 37
        versionCode = 2
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        // The release keystore and its passwords live outside git (keystore.properties is git-ignored).
        // Without that file the release APK is built unsigned and cannot be installed.
        if (releaseSigning != null) {
            create("release") {
                storeFile = rootProject.file(releaseSigning.getProperty("storeFile"))
                storePassword = releaseSigning.getProperty("storePassword")
                keyAlias = releaseSigning.getProperty("keyAlias")
                keyPassword = releaseSigning.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // R8: shrinks, optimises and obfuscates the code, and removes unused resources.
            // includeDefault (on by default) adds proguard-android-optimize.txt; app rules are below.
            optimization {
                enable = true
            }
            proguardFiles("proguard-rules.pro")
            // Phones only: drops the x86_64 LiteRT libraries (emulators/Chromebooks), about 4 MB.
            // Debug builds keep every ABI so the emulator still works.
            ndk {
                // A sideloaded phone APK; ChromeOS (x86_64) is not a target.
                //noinspection ChromeOsAbiSupport
                abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            }
            if (releaseSigning != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
    androidResources {
        // Ship only the app's own languages; drops unused library translations from the APK.
        localeFilters += listOf("en", "ur")
        // The classifier memory-maps the model straight from the APK, so it must stay uncompressed.
        noCompress += "tflite"
    }
    testOptions {
        // Robolectric tests inflate real layouts, themes and fonts.
        unitTests.isIncludeAndroidResources = true
    }
}

ksp {
    // Exported Room schemas are committed, so later phases can write and test migrations.
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    // AndroidX core
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.viewpager2)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.recyclerview)

    // Local database (scan history)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Camera + on-device ML
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.litert)

    // Firebase Auth + Firestore (Spark plan) + Google sign-in through Credential Manager
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)
    implementation(libs.kotlinx.coroutines.play.services)

    // AI assistant: Firebase AI Logic with the Gemini Developer API backend (free tier; never Vertex AI).
    // App Check is enforced for AI Logic. Every build (release too) uses the debug provider: the APK is
    // sideloaded, so Play Integrity cannot vouch for it. Each phone's token is registered in the console.
    implementation(libs.firebase.ai)
    implementation(libs.firebase.appcheck.debug)

    // Background sync of scan metadata to Firestore
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    // Outbreak map: osmdroid (OpenStreetMap tiles, no Google Maps SDK) + coarse location
    implementation(libs.osmdroid)
    implementation(libs.play.services.location)

    // Navigation
    implementation(libs.androidx.navigation.fragment)
    implementation(libs.androidx.navigation.ui)

    // UI
    implementation(libs.material)
    implementation(libs.coil)
    implementation(libs.shimmer)

    // DI
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    // Tests
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.org.json)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
