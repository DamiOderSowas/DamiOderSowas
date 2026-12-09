// Shared Compose UI. Compiled here for Compose Desktop (JVM) so it can be built,
// rendered and screenshot-tested without an Android SDK; the :app module compiles
// the same sources (src/main/kotlin) against Jetpack Compose for Android.
plugins {
    `java-library`
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
}

val composeDesktop = "1.5.12"
val skiko = "0.7.85.4"

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }

dependencies {
    api(project(":engine-jni"))
    // Compose Desktop 1.5.x: resolvable from Maven Central alone (newer versions need Google Maven).
    // The Android app uses current Jetpack Compose; the shared code only uses APIs present in both.
    implementation("org.jetbrains.compose.foundation:foundation-desktop:$composeDesktop")
    implementation("org.jetbrains.compose.ui:ui-desktop:$composeDesktop")
    implementation("org.jetbrains.skiko:skiko-awt-runtime-linux-x64:$skiko")
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
    dependsOn(":engine-jni:buildHostNative")
    systemProperty("e2.jniLib", project(":engine-jni").layout.buildDirectory.file("host-native/libe2jni.so").get().asFile.absolutePath)
    systemProperty("e2.root", rootDir.absolutePath)
    systemProperty("e2.shots", layout.buildDirectory.dir("screenshots").get().asFile.absolutePath)
    systemProperty("skiko.renderApi", "SOFTWARE")
    testLogging { events("failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
