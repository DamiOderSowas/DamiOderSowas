# CLAUDE.md

See `AGENTS.md` for rules, contracts and commands – they apply unchanged.

Additional notes:
- The Android SDK may be unavailable in cloud sessions (dl.google.com blocked). The JVM/desktop builds cover
  firmware, JNI and UI; state clearly in reports when the `:app` module was not compiled.
- Keep commits per phase; run `./gradlew test` and `e2tests` before committing.
