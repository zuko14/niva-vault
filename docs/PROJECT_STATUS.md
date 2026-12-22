# Project status

_Last updated: 22 Dec 2026_

## Summary
v1.0 is built and tested in CI. The repo is public (needed for free GitHub Actions minutes). The latest build publishes a
**debug-signed test build** as a GitHub pre-release. A signed release needs a release key added as two repository
secrets (see BUILD.md).

## Verified (GitHub Actions, ubuntu-latest)
- `:crypto` tests pass (ChunkedStreamTest, KeysTest).
- `:app` unit and end-to-end tests pass on Robolectric (VaultKeysTest, LogicTest, VaultPipelineTest): real JPEG import,
  encryption at rest, duplicates, thumbnails, Media3 data source seeking, albums, trash, orphan cleanup, encrypted backup,
  restore into a new vault with the recovery key, corruption detection.
- All 14 screenshot renders succeed and were reviewed (welcome, PIN, recovery key, lock, library, albums, viewer,
  privacy, security model; dark and light).
- Debug and release APKs build; merged manifests request only USE_BIOMETRIC, USE_FINGERPRINT, VIBRATE (and the
  AndroidX dynamic-receiver permission); no network permission; allowBackup=false.

## Not verified
- Nothing has run on a real phone or emulator: real Android Keystore and BiometricPrompt, SQLCipher on device,
  FLAG_SECURE behaviour, video playback of real camera files, large imports, performance and memory.
- Use TESTING.md's manual checklist on a phone.

## Next
1. Release signing key → signed release that updates in place.
2. Device testing and fixes.
