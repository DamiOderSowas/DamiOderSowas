#include <chrono>
#include <cstdlib>
#include <new>

#include "TestFramework.h"

int g_failures = 0;
const char* g_currentTest = "";
bool g_countAllocs = false;
long g_allocCount = 0;

std::vector<TestCase>& testRegistry() {
    static std::vector<TestCase> r;
    return r;
}

void* operator new(std::size_t n) {
    if (g_countAllocs) ++g_allocCount;
    void* p = std::malloc(n ? n : 1);
    if (!p) throw std::bad_alloc();
    return p;
}
void* operator new[](std::size_t n) {
    if (g_countAllocs) ++g_allocCount;
    void* p = std::malloc(n ? n : 1);
    if (!p) throw std::bad_alloc();
    return p;
}
void operator delete(void* p) noexcept { std::free(p); }
void operator delete[](void* p) noexcept { std::free(p); }
void operator delete(void* p, std::size_t) noexcept { std::free(p); }
void operator delete[](void* p, std::size_t) noexcept { std::free(p); }

int main(int argc, char** argv) {
    const char* filter = argc > 1 ? argv[1] : nullptr;
    int run = 0, failedTests = 0;
    for (auto& t : testRegistry()) {
        if (filter && std::string(t.name).find(filter) == std::string::npos) continue;
        g_currentTest = t.name;
        const int before = g_failures;
        const auto t0 = std::chrono::steady_clock::now();
        t.fn();
        const double ms = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count();
        ++run;
        const bool ok = g_failures == before;
        if (!ok) ++failedTests;
        std::printf("[%s] %s (%.1f ms)\n", ok ? " OK " : "FAIL", t.name, ms);
    }
    std::printf("\n%d tests, %d failed, %d failed checks\n", run, failedTests, g_failures);
    return g_failures == 0 ? 0 : 1;
}
