plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.lumen.editor"
    compileSdk = 37

    defaultConfig {
        applicationId = "app.lumen.editor"
        minSdk = 29
        targetSdk = 37
        versionCode = 14
        versionName = "0.6.3"
        // 64-bit ARM only: ONNX Runtime adds 26–45 MB per ABI, and nearly every current phone (and the Apple-silicon emulator) is arm64.
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    // Release key from ~/.gradle/gradle.properties (LUMEN_STORE_FILE, LUMEN_STORE_PASSWORD, LUMEN_KEY_ALIAS, LUMEN_KEY_PASSWORD), never from the repo.
    val releaseKey = listOf("LUMEN_STORE_FILE", "LUMEN_STORE_PASSWORD", "LUMEN_KEY_ALIAS", "LUMEN_KEY_PASSWORD")
        .associateWith { providers.gradleProperty(it).orNull }
    val hasReleaseKey = releaseKey.values.all { !it.isNullOrBlank() } && file(releaseKey.getValue("LUMEN_STORE_FILE")!!).isFile

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = file(releaseKey.getValue("LUMEN_STORE_FILE")!!)
                storePassword = releaseKey.getValue("LUMEN_STORE_PASSWORD")
                keyAlias = releaseKey.getValue("LUMEN_KEY_ALIAS")
                keyPassword = releaseKey.getValue("LUMEN_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        // A separate id lets the debug build sit next to the signed release build on a device.
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Without the release key (another machine, CI) fall back to the debug key so the build still works.
            signingConfig = signingConfigs.getByName(if (hasReleaseKey) "release" else "debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    buildFeatures {
        compose = true
    }

    // ONNX models are read whole from assets; storing them uncompressed avoids an inflate copy.
    androidResources {
        noCompress += listOf("onnx", "task", "tflite")
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    // Tool and group icons (Material icons, Apache-2.0); R8 keeps only the ones used.
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    // On-device inference for background removal (MIT).
    implementation(libs.onnxruntime.android)
    implementation(libs.mediapipe.tasks.vision)
    // Camera screen (10 §10.3): frames go through the develop shader for live looks; full-resolution capture.
    implementation(libs.camerax.core)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)

    testImplementation(libs.junit)
}
