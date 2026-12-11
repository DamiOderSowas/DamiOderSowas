import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    kotlin("multiplatform") version "2.1.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.21"
    id("org.jetbrains.compose") version "1.7.3"
}

val shared = rootDir.parentFile
val generated = layout.buildDirectory.dir("generated/webcontent")

kotlin {
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        moduleName = "electribesim"
        browser { commonWebpackConfig { outputFileName = "app.js" } }
        binaries.executable()
    }
    sourceSets {
        val wasmJsMain by getting {
            kotlin.srcDirs(
                "src/wasmJsMain/kotlin",
                shared.resolve("hardware-simulator/src/main/kotlin"),
                shared.resolve("firmware-simulator/src/main/kotlin"),
                shared.resolve("ui/src/main/kotlin"),
            )
            resources.srcDir(generated)
            dependencies {
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.ui)
            }
        }
    }
}

// assets.json + soundbank.pack from the app's assets (web/tools/pack_content.py)
val packContent by tasks.registering(Exec::class) {
    val assets = shared.resolve("app/src/main/assets")
    inputs.dir(assets); outputs.files(generated.map { it.file("assets.json") }, generated.map { it.file("soundbank.pack") })
    commandLine("python3", file("tools/pack_content.py"), assets, generated.get().asFile)
}

// e2engine.mjs: the C++ engine compiled with Emscripten (needs emcc on PATH)
val buildEngine by tasks.registering(Exec::class) {
    inputs.dir(shared.resolve("audio-engine/src")); inputs.dir(shared.resolve("audio-engine/include")); inputs.dir("engine")
    outputs.file(generated.map { it.file("e2engine.mjs") })
    commandLine("bash", file("engine/build_engine.sh"), generated.get().asFile)
}

tasks.named("wasmJsProcessResources") { dependsOn(packContent, buildEngine) }
