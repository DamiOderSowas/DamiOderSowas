cmake_minimum_required(VERSION 3.18)
project(ElectribeSimEngine CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(E2_CORE_SOURCES
    src/Effects.cpp
    src/Engine.cpp
    src/Json.cpp
    src/KickDesigner.cpp
    src/Offline.cpp
    src/PatternIO.cpp
    src/Synth.cpp
    src/Tables.cpp
    src/Wav.cpp)

add_library(e2core STATIC ${E2_CORE_SOURCES})
set_target_properties(e2core PROPERTIES POSITION_INDEPENDENT_CODE ON)
target_include_directories(e2core PUBLIC ${CMAKE_CURRENT_SOURCE_DIR}/include)
if(NOT MSVC)
    target_compile_options(e2core PRIVATE -Wall -Wextra -Wno-unused-parameter)
endif()
if(CMAKE_SYSTEM_PROCESSOR MATCHES "aarch64|arm64")
    # NEON is always available on ARM64; let the compiler auto-vectorise the inner loops
    target_compile_options(e2core PRIVATE -O3 -ffast-math -fno-finite-math-only)
endif()

# JNI bridge: Android (with Oboe) or host JVM (offline only, for JVM integration tests)
if(ANDROID)
    find_package(oboe REQUIRED CONFIG)
    add_library(e2jni SHARED jni/e2jni.cpp jni/OboeOutput.cpp jni/CrashHandler.cpp)
    target_compile_definitions(e2jni PRIVATE E2_WITH_OBOE=1)
    target_link_libraries(e2jni PRIVATE e2core oboe::oboe android log)
else()
    find_package(JNI QUIET)
    if(JNI_FOUND)
        add_library(e2jni SHARED jni/e2jni.cpp jni/OboeOutput.cpp jni/CrashHandler.cpp)
        target_include_directories(e2jni PRIVATE ${JNI_INCLUDE_DIRS})
        target_link_libraries(e2jni PRIVATE e2core)
        set_target_properties(e2core PROPERTIES POSITION_INDEPENDENT_CODE ON)
    endif()
endif()

if(NOT ANDROID)
    option(E2_BUILD_TESTS "Build host tests and tools" ON)
    if(E2_BUILD_TESTS)
        enable_testing()
        add_executable(e2tests tests/test_main.cpp tests/test_engine.cpp tests/test_dsp.cpp tests/test_io.cpp tests/test_content.cpp)
        target_link_libraries(e2tests PRIVATE e2core)
        target_compile_definitions(e2tests PRIVATE E2_SOURCE_ROOT="${CMAKE_CURRENT_SOURCE_DIR}/..")
        add_test(NAME e2tests COMMAND e2tests)
        add_executable(e2render tools/render_cli.cpp)
        target_link_libraries(e2render PRIVATE e2core)
        add_executable(e2bench tools/bench.cpp)
        target_link_libraries(e2bench PRIVATE e2core)
    endif()
endif()
