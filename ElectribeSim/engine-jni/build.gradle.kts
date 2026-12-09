plugins { `java-library`; id("org.jetbrains.kotlin.jvm") }

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }

dependencies {
    api(project(":firmware-simulator"))
    testImplementation(kotlin("test"))
}

// Host build of the JNI library (no Oboe) so the bridge is tested on the JVM.
val hostNativeDir = layout.buildDirectory.dir("host-native")
val configureHostNative by tasks.registering(Exec::class) {
    val src = rootDir.resolve("audio-engine")
    inputs.file(src.resolve("CMakeLists.txt"))
    outputs.file(hostNativeDir.map { it.file("CMakeCache.txt") })
    commandLine("cmake", "-S", src.absolutePath, "-B", hostNativeDir.get().asFile.absolutePath,
        "-DCMAKE_BUILD_TYPE=Release", "-DE2_BUILD_TESTS=OFF")
}
val buildHostNative by tasks.registering(Exec::class) {
    dependsOn(configureHostNative)
    inputs.dir(rootDir.resolve("audio-engine/src")); inputs.dir(rootDir.resolve("audio-engine/include")); inputs.dir(rootDir.resolve("audio-engine/jni"))
    outputs.file(hostNativeDir.map { it.file("libe2jni.so") })
    commandLine("cmake", "--build", hostNativeDir.get().asFile.absolutePath, "--target", "e2jni", "-j", "4")
}

tasks.test {
    useJUnitPlatform()
    dependsOn(buildHostNative)
    systemProperty("e2.root", rootDir.absolutePath)
    systemProperty("e2.jniLib", hostNativeDir.get().file("libe2jni.so").asFile.absolutePath)
    testLogging { events("failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
