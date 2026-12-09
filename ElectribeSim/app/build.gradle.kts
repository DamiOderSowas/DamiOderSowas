// Android app: thin shell around the shared UI (../ui/src/main/kotlin), the firmware
// simulator, the JNI bridge and the C++ engine (built with CMake + Oboe via prefab).
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "de.electribesim.app"
    compileSdk = 35
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "de.electribesim.app"
        minSdk = 28
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_shared", "-DE2_BUILD_TESTS=OFF")
                cppFlags += listOf("-O3")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug") // local test builds only
        }
    }

    externalNativeBuild { cmake { path = file("../audio-engine/CMakeLists.txt"); version = "3.22.1" } }

    buildFeatures { compose = true; prefab = true }

    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }

    sourceSets["main"].java.srcDirs("src/main/kotlin", "../ui/src/main/kotlin")

    // WAVs are read with AAssetManager in buffer mode: keep them uncompressed
    androidResources { noCompress += listOf("wav") }
    packaging { jniLibs { useLegacyPackaging = false } }
}

dependencies {
    implementation(project(":engine-jni"))      // -> firmware-simulator -> hardware-simulator
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("com.google.oboe:oboe:1.9.0")
    testImplementation(kotlin("test"))
}
