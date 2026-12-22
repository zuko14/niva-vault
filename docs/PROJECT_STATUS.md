# Project status

_Last updated: 22 Dec 2026_

## Summary
All planned v1.0 code is written and pushed. **No APK has been built yet.** The first GitHub Actions run was refused
by GitHub before it started ("recent account payments have failed or your spending limit needs to be increased"),
and this development environment cannot download the Android SDK. Signing secrets are not configured yet.

## What is verified
- The `:crypto` main source compiles with Kotlin 2.1 on JDK 21 (local). Its tests could not finish locally because
  Maven Central rate-limited the download of JUnit; they run in CI.
- Nothing in `:app` has been compiled yet. Expect a few compile fixes on the first CI run.

## What is not verified yet
- Android compilation, unit/end-to-end/screenshot tests, APK, merged manifest, any on-device behaviour.

## Next steps
1. Get a working build route (GitHub billing, public repo, or SDK access here).
2. Fix compile errors, get tests green, review screenshots, refine visuals.
3. Configure a release signing key as CI secrets; publish a signed release.
4. Test on a real phone with the manual checklist in TESTING.md.
