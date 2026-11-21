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
        versionCode = 1
        versionName = "0.1.0"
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

// The Material icons artifacts (and icons-core through the Compose BOM) ask for kotlin-stdlib-common, a metadata-only
// multiplatform artifact that is empty on Android; leave it out of every configuration.
configurations.configureEach {
    exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib-common")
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

    testImplementation(libs.junit)
}
