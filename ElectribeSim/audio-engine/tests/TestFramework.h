// Tiny self-contained test framework (no external dependency needed offline).
#pragma once

#include <cmath>
#include <cstdio>
#include <functional>
#include <string>
#include <vector>

struct TestCase { const char* name; std::function<void()> fn; };
std::vector<TestCase>& testRegistry();
extern int g_failures;
extern const char* g_currentTest;

struct TestRegistrar {
    TestRegistrar(const char* n, std::function<void()> f) { testRegistry().push_back({n, std::move(f)}); }
};
#define TEST(name) \
    static void name(); \
    static TestRegistrar reg_##name(#name, name); \
    static void name()
#define CHECK(cond) do { if (!(cond)) { ++g_failures; std::printf("  FAIL %s:%d: %s\n", __FILE__, __LINE__, #cond); } } while (0)
#define CHECK_NEAR(a, b, tol) do { const double _a = (a), _b = (b); if (std::fabs(_a - _b) > (tol)) { ++g_failures; \
    std::printf("  FAIL %s:%d: %s = %g, expected %g +- %g\n", __FILE__, __LINE__, #a, _a, _b, (double)(tol)); } } while (0)

// allocation counter (operator new is overridden in test_main.cpp)
extern bool g_countAllocs;
extern long g_allocCount;
