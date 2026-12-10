// Minimal native crash reporter: on SIGSEGV/SIGABRT/SIGBUS/SIGFPE/SIGILL it writes the
// signal, fault address and a symbolised backtrace to a text file, then hands the signal
// back to the previous handler (so Android still produces its normal tombstone).
// On Android, sigaction() goes through ART's sigchain: ART's own fault handling (implicit
// null checks, stack overflow) runs first, so only real native crashes reach this handler.
// Never installed in host JVM tests (the JVM uses SIGSEGV internally).
// The app shows that file on the next start (CrashLog.kt). Device logs (logcat) are not
// reachable for remote debugging, and ApplicationExitInfo needs Android 11+.
#include <jni.h>

#include <dlfcn.h>
#include <fcntl.h>
#include <signal.h>
#include <unistd.h>
#include <unwind.h>

#include <cstdint>
#include <cstdio>
#include <cstring>

namespace {

char gPath[512] = {0};
struct sigaction gOld[32];
const int kSignals[] = {SIGSEGV, SIGABRT, SIGBUS, SIGFPE, SIGILL};

struct Trace { uintptr_t* pcs; int n; int max; };

_Unwind_Reason_Code unwindCb(_Unwind_Context* ctx, void* arg) {
    auto* t = static_cast<Trace*>(arg);
    uintptr_t pc = _Unwind_GetIP(ctx);
    if (pc && t->n < t->max) t->pcs[t->n++] = pc;
    return t->n < t->max ? _URC_NO_REASON : _URC_END_OF_STACK;
}

void put(int fd, const char* s) { if (s) { ssize_t r = write(fd, s, strlen(s)); (void)r; } }

void handler(int sig, siginfo_t* info, void* uctx) {
    int fd = gPath[0] ? open(gPath, O_WRONLY | O_CREAT | O_TRUNC, 0600) : -1;
    if (fd >= 0) {
        char line[640];
        snprintf(line, sizeof line, "Native crash: signal %d (%s), code %d, fault addr %p\nBacktrace:\n",
                 sig, strsignal(sig), info ? info->si_code : 0, info ? info->si_addr : nullptr);
        put(fd, line);
        uintptr_t pcs[48];
        Trace t{pcs, 0, 48};
        _Unwind_Backtrace(unwindCb, &t);
        for (int i = 0; i < t.n; ++i) {
            Dl_info di{};
            if (dladdr(reinterpret_cast<void*>(pcs[i]), &di) && di.dli_fname) {
                const char* lib = strrchr(di.dli_fname, '/');
                lib = lib ? lib + 1 : di.dli_fname;
                uintptr_t off = pcs[i] - reinterpret_cast<uintptr_t>(di.dli_fbase);
                snprintf(line, sizeof line, "  #%02d %s+0x%zx %s\n", i, lib, static_cast<size_t>(off),
                         di.dli_sname ? di.dli_sname : "");
            } else {
                snprintf(line, sizeof line, "  #%02d %p\n", i, reinterpret_cast<void*>(pcs[i]));
            }
            put(fd, line);
        }
        close(fd);
    }
    // Restore the previous handler (on Android: debuggerd, via ART's sigchain). For a hardware
    // fault, returning re-executes the faulting instruction, which then reaches that handler with
    // the original context; signals raised in software (abort()) are re-raised.
    if (sig >= 0 && sig < 32) sigaction(sig, &gOld[sig], nullptr);
    (void)uctx;
    if (!info || info->si_code <= 0) raise(sig);
}

}  // namespace

extern "C" JNIEXPORT void JNICALL
Java_de_electribesim_engine_NativeEngine_nInstallCrashHandler(JNIEnv* env, jclass, jstring path) {
    const char* p = env->GetStringUTFChars(path, nullptr);
    strncpy(gPath, p, sizeof gPath - 1);
    env->ReleaseStringUTFChars(path, p);
    static bool installed = false;
    if (installed) return;
    installed = true;
    // own stack so stack overflows can be reported too
    static char altStack[64 * 1024];
    stack_t ss{};
    ss.ss_sp = altStack; ss.ss_size = sizeof altStack; ss.ss_flags = 0;
    sigaltstack(&ss, nullptr);
    struct sigaction sa{};
    sa.sa_sigaction = handler;
    sa.sa_flags = SA_SIGINFO | SA_ONSTACK;
    sigemptyset(&sa.sa_mask);
    for (int s : kSignals) sigaction(s, &sa, &gOld[s]);
}
