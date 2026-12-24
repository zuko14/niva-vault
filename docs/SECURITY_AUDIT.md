# Security audit

Scope: source review of this repository at the first build, plus automated artifact checks in CI.
Status legend: ✅ verified by test or CI artifact · 🔍 verified by code review · ⏳ needs a real device.

| Check | Result | How |
|---|---|---|
| Media encrypted before it touches storage | ✅ | `VaultPipelineTest`: stored file has NIVA header, no JPEG signature, no original byte runs; tmp empty after import |
| Thumbnails encrypted, never cached decrypted on disk | ✅ 🔍 | Thumbnail stream KIND_THUMBNAIL; `ThumbnailCache` is memory-only and cleared on lock |
| Video playback writes no plaintext | 🔍 | `EncryptedFileDataSource` decrypts per chunk into memory; no cache data source is configured |
| Metadata protected | 🔍 | Room on SQLCipher with HKDF-derived raw key (on-device check of the DB header ⏳) |
| Unique nonces | ✅ 🔍 | Per-file random key; nonce = random prefix + chunk counter + final flag; seal() uses fresh random nonces |
| Authenticated encryption, tamper/truncation detected | ✅ | Bit-flip, truncation, swap, header tests |
| No custom primitives | 🔍 | Only JCA AES-GCM, HMAC-SHA256, PBKDF2 |
| Master key never stored unwrapped | ✅ | `keyFileHoldsNoPlaintextMasterKey`; envelope fields reviewed |
| Keystore binding for PIN path | 🔍 ⏳ | `KeystoreGateway` AES-256-GCM, non-exportable; unit tests use a software fake |
| Biometric key invalidated on enrolment change, PIN fallback | 🔍 ✅ | `setInvalidatedByBiometricEnrollment(true)`; fallback tested with fake |
| Keystore loss doesn't silently destroy data | ✅ | `lostKeystoreKeyFallsBackToRecoveryWithoutDataLoss` |
| No network permission | CI | aapt2 permission dump on both APKs fails build on INTERNET/ACCESS_NETWORK_STATE (⏳ first run) |
| No Android backup | 🔍 | `allowBackup=false`, `fullBackupContent=false`, extraction rules exclude all domains, `noBackupFilesDir` |
| FLAG_SECURE / recents | 🔍 ⏳ | Set before content in `MainActivity`; `setRecentsScreenshotEnabled(false)` on 33+ |
| Exported components | 🔍 | Only the launcher activity is exported. `VaultFileProvider` (1.1) is `exported=false` with `grantUriPermissions`; no services or receivers declared |
| Audio, documents and other files encrypted at rest (1.1) | ✅ | `filesPipeline`: txt, csv, mp3, pdf, bin and jpg stored without original byte runs and decrypted back byte for byte |
| File previews write no plaintext (1.1) | 🔍 ⏳ | Audio through `EncryptedFileDataSource`; PDF from a `memfd` memory file; text into memory only, not selectable |
| Hand-off grants scoped and revoked (1.1) | ✅ 🔍 | Random 128-bit token per item, read-only, 10-minute expiry; `revokeAll()` on lock tested; warning dialog before every hand-off |
| Files included in backups (1.1) | ✅ | `filesPipeline` backs up and restores all kinds into a new vault with the recovery key; no plaintext in the backup |
| Logging of sensitive data | 🔍 | No logging in the codebase; R8 strips `android.util.Log` in release |
| Secrets in git | 🔍 | `.gitignore` excludes keystores and `keystore.properties`; signing values only from env/CI secrets |
| Destructive actions confirmed | 🔍 | Trash, delete forever, empty trash, delete album, erase vault (typed ERASE), export warning |
| Originals never deleted | 🔍 | Import only reads source URIs |
| Backup has no plaintext | ✅ | Pipeline test scans the backup for original byte runs |

## Findings and fixes during review
1. Video key wiped too early: `EncryptedFileDataSource.Factory` kept a reference to an array the caller wiped.
   Fixed: the factory copies the key and wipes its own copy on release.
2. Restore stream misalignment: a failed item could leave its thumbnail object unread and shift every later object.
   Fixed: both objects are always consumed before verification.
3. Import progress could stay "running" after cancel. Fixed with `finally`.

4. (1.1) A file with no specific MIME type could be mis-sorted. `FileTypes.resolveMime` now ignores the generic
   type and uses the name.

## Known limitations
- "Open with another app" gives that app a plaintext copy it may keep. Niva warns before every hand-off.
- Audio stops when Niva locks, including when the screen turns off (no background playback, by design).
- Lockout counter is stored in app preferences (resettable with root).
- Decrypted bytes may remain in the managed heap until garbage collection.
- File count and approximate sizes in app storage are visible to someone with access to the data folder.
- Dependencies are pinned versions from Google, JetBrains and Zetetic (SQLCipher); no dependency review beyond that.
