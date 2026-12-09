// ElectribeSim — unofficial electribe sampler simulator
rootProject.name = "ElectribeSim"

pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}

dependencyResolutionManagement {
    repositories { google(); mavenCentral() }
}

// Pure Kotlin/JVM modules: build and test anywhere (no Android SDK needed).
include(":hardware-simulator", ":firmware-simulator", ":engine-jni")

// The Android app is only included when an Android SDK is available.
val localProps = file("local.properties")
val hasAndroidSdk = System.getenv("ANDROID_HOME") != null || System.getenv("ANDROID_SDK_ROOT") != null ||
    (localProps.exists() && localProps.readText().contains("sdk.dir"))
if (hasAndroidSdk) include(":app") else println("ElectribeSim: no Android SDK found -> building JVM modules only")
