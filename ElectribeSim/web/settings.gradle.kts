// Browser build of ElectribeSim (Kotlin/Wasm + Compose Multiplatform + the C++ engine via
// Emscripten). A separate Gradle build because it needs a newer Kotlin than the Android/JVM
// build; it compiles the same shared sources (hardware, firmware, ui) from the sibling modules.
pluginManagement { repositories { mavenCentral(); gradlePluginPortal(); google() } }
dependencyResolutionManagement { repositories { mavenCentral(); google() } }
rootProject.name = "electribesim-web"
