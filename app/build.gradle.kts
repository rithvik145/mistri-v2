import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.example.mistri"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.mistri"
        minSdk = 29
        targetSdk = 37
        versionCode = 3
        versionName = "3.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // The release key lives outside the repository (../signing next to this project, or the path in the
    // MISTRI_KEYSTORE_PROPERTIES environment variable) so it is never committed.
    val keystoreProperties = (System.getenv("MISTRI_KEYSTORE_PROPERTIES")?.let(::File) ?: rootProject.file("../signing/keystore.properties"))
        .takeIf { it.isFile }
        ?.let { file -> Properties().apply { file.inputStream().use(::load) } to file.parentFile }
    signingConfigs {
        if (keystoreProperties != null) {
            val (props, dir) = keystoreProperties
            create("release") {
                storeFile = File(dir, props.getProperty("storeFile"))
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfigs.findByName("release")?.let { signingConfig = it }
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    // On-device text recognition for reading motor nameplates. The Latin model is bundled, so no download is needed.
    implementation(libs.mlkit.text.recognition)
    // On-device image and sound models (machine type from a photo, sound embeddings), run with LiteRT (TensorFlow Lite).
    implementation(libs.litert)
    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}