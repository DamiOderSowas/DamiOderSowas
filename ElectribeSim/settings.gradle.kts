// ElectribeSim — unofficial electribe sampler simulator
rootProject.name = "ElectribeSim"

// The Android app is only included when an Android SDK is available.
val localProps = file("local.properties")
val hasAndroidSdk = System.getenv("ANDROID_HOME") != null || System.getenv("ANDROID_SDK_ROOT") != null ||
    (localProps.exists() && localProps.readText().contains("sdk.dir"))

pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}

dependencyResolutionManagement {
    // google() also serves androidx artifacts that Compose Desktop depends on
    repositories { google(); mavenCentral() }
}

// Pure JVM modules (+ Compose Desktop build of the shared UI): build and test anywhere.
include(":hardware-simulator", ":firmware-simulator", ":engine-jni", ":ui")

if (hasAndroidSdk) include(":app") else println("ElectribeSim: no Android SDK found -> building JVM modules only")
