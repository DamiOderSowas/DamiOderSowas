#!/usr/bin/env bash
# Builds the engine for the browser: web/engine/build/e2engine.mjs (ES module, wasm embedded).
# Needs Emscripten (emcc) on PATH. Used by CI and by web/build.gradle.kts.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
eng="$here/../../audio-engine"
out="${1:-$here/build}"
mkdir -p "$out"
em++ -std=c++17 -O3 -ffast-math -fno-finite-math-only -I"$eng/include" \
  "$eng"/src/{Effects,Engine,Json,KickDesigner,Offline,PatternIO,Synth,Tables,Wav}.cpp "$here/e2web.cpp" \
  -sMODULARIZE=1 -sEXPORT_ES6=1 -sEXPORT_NAME=createE2 -sSINGLE_FILE=1 \
  -sENVIRONMENT=web,worker,worklet -sALLOW_MEMORY_GROWTH=1 -sMAXIMUM_MEMORY=2GB -sINITIAL_MEMORY=64MB \
  -sFILESYSTEM=1 -lidbfs.js -sINCOMING_MODULE_JS_API=print,printErr \
  -sEXPORTED_RUNTIME_METHODS=FS,IDBFS,HEAPU8,HEAP32,HEAPF32,UTF8ToString,stringToNewUTF8,lengthBytesUTF8 \
  -sEXPORTED_FUNCTIONS=_malloc,_free \
  -o "$out/e2engine.mjs"
echo "built $out/e2engine.mjs ($(wc -c < "$out/e2engine.mjs") bytes)"
