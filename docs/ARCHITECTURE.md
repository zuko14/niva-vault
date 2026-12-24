# Architecture

Single-activity Kotlin app, Jetpack Compose UI, two Gradle modules.

```
:crypto  (pure Kotlin/JVM, no Android dependency, unit-tested on any JVM)
   Aead, Hkdf, PinKdf, ChunkedStream + DecryptingReader, KeyWrap/MasterKey/FileKeys,
   RecoveryKey, KeyEnvelope, BackupContainer
:app
   security/   KeystoreGateway (DeviceKeyStore), VaultKeys, Lockout, BiometricAuth
   session/    SessionManager (lock state, auto-lock), VaultSession (everything that exists only while unlocked)
   data/       Room entities + DAOs, VaultDatabase (SQLCipher), VaultRepository
   storage/    ObjectStore, ImportEngine, ExportEngine, BackupEngine, Settings, FileTypes, VaultFileProvider
   media/      ThumbnailCache (memory only), MediaDecoding, EncryptedFileDataSource (Media3), DecryptedFiles
   ui/         theme (design system), components, setup, lock, library, files, viewer, albums, privacy
```

## Lifecycle of a session
1. `SessionManager.state` is `NeedsSetup`, `Locked` or `Open(session)`.
2. Unlock (PIN, biometric or recovery) yields a `MasterKey`. `SessionManager.open()` derives the database key, opens
   SQLCipher and creates a `VaultSession` (repository, thumbnail cache, import/export/backup engines, coroutine scope).
3. `NivaRoot` swaps the whole UI tree on state change, with no cross-fade on lock, so vault content is never drawn
   during a lock transition. `key(session)` guarantees fresh ViewModels and nav state per unlock.
4. `lock()` sets state first, then `VaultSession.close()`: cancels work, clears decrypted caches, closes the
   database, wipes the master key array.
5. Auto-lock: `ProcessLifecycleOwner` onStop locks immediately or records the time; onStart compares with the chosen
   delay. `ACTION_SCREEN_OFF` locks when enabled. System pickers launched by Niva call `beginExternal()` /
   `endExternal()` so picking photos does not lock the vault.

## Storage layout (`noBackupFilesDir/vault/`)
- `keys.bin`: key envelope (no secrets in clear).
- `objects/<uuid>.c`: encrypted original. `objects/<uuid>.t`: encrypted thumbnail (≤512 px JPEG).
- `tmp/`: in-flight encrypted parts; cleared at every unlock by `reconcile()`.
- `databases/vault.db`: SQLCipher database (Room schema exported to `app/schemas/`).

## Import pipeline
Content URI → `DigestInputStream` (SHA-256 for duplicate detection) → `ChunkedStream` encrypting stream → temp file.
Duplicate? delete temp, reuse existing item (restored from trash if needed). Otherwise read metadata (EXIF date and
rotation, video duration/size/rotation/date) and build a thumbnail from the original URI, encrypt it, move both files
into place, then insert the row with the item key wrapped under the master key. A crash between move and insert leaves
an orphan that `reconcile()` deletes on next unlock. Originals are never modified or deleted.

## Item kinds
`MediaKind` is `PHOTO, VIDEO, AUDIO, DOCUMENT, FILE`, stored by ordinal. New kinds are only ever appended, so a 1.0
vault opens in 1.1 with no database migration. `FileTypes` decides the kind from the MIME type the system reports,
falling back to the file name when the system says only `application/octet-stream`. Photos and videos appear in the
Library and the swipe viewer; everything else appears in the Files tab. Albums, favourites, trash, export, stats and
backups treat every kind the same. `openItem()` routes a tap to the viewer, the audio player or the document screen.

## Viewing
- Grid: thumbnails decrypted on `Dispatchers.IO` (4 in parallel) into an LRU sized to ~1/6 of the heap.
- Photo: whole file decrypted into memory (≤96 MB, streaming above that) and decoded with `ImageDecoder`
  (API 28+, EXIF orientation applied) or `BitmapFactory`, down-sampled to ~2× screen; bytes wiped after decode.
- Video: ExoPlayer with `EncryptedFileDataSource`, which maps every read/seek to the containing 64 KiB chunk and
  decrypts it in memory. Player exists only for the settled pager page; released (key wiped) on swipe or lock.

- Audio: ExoPlayer with the same `EncryptedFileDataSource`, audio focus and "becoming noisy" handling. The player
  belongs to the screen; leaving it or locking releases it and wipes its key. No background service.
- PDF (Android 11+): the item is decrypted into an anonymous memory file (`memfd_create`), which has no path and is
  never written to flash, and handed to the system `PdfRenderer`. Pages render on demand under a lock (the renderer is
  single-threaded); the memory file closes when you leave. Older Android shows "Open with another app" instead.
- Text: the first 1 MB is decrypted into memory and shown line by line, not selectable.
- Open with another app: `VaultFileProvider` (not exported) serves one item per random token under a one-time read
  grant. Tokens expire after 10 minutes and are all revoked on lock. Bytes come from a memory file (Android 11+) or a
  pipe. Niva keeps the vault open while the chosen app is in front (like a system picker) and the screen is on.

## Backup
`.nivabak` = recovery-sealed master key + backup key wrapped under the master key + sealed JSON manifest (item
metadata and raw item keys) + the vault's ciphertext objects copied byte for byte. Restore re-wraps item keys under
the current vault's master key, verifies every object's chunks before accepting it, skips duplicates by hash and merges
albums by id. Opening requires the current vault (same master key) or the backup vault's recovery key.

## Decisions
| Decision | Why |
|---|---|
| Pure-JVM `:crypto` module | Security-critical code tested without a device, reusable, reviewable in isolation |
| SQLCipher for metadata | Vetted page-level encryption for the whole database (names, dates, albums), raw key from HKDF so no extra KDF delay |
| PBKDF2 + Keystore binding instead of Argon2 | Argon2 needs a native third-party library; Keystore binding already defeats offline brute force |
| Per-item keys + HKDF subkeys | Deleting an item destroys its key; content and thumbnail never share (key, nonce) |
| No WorkManager / services | Background work would require holding keys while locked; imports run in the unlocked session and stop on lock |
| Kinds stored by ordinal, append-only | Adding audio and files needed no migration; reordering would corrupt existing vaults, so a test pins the ordinals |
| memfd for PDF and hand-off | PdfRenderer and many apps need a seekable file; a memory file gives that without plaintext on storage |
| Manual DI (`AppContainer`) | Small app; avoids annotation processing and reflection |
| Material 3 only as a base | Custom design system on top (see DESIGN_SYSTEM.md) |
