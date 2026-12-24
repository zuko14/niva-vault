# Testing

## Automated
| Suite | Where | Covers |
|---|---|---|
| `ChunkedStreamTest` | `:crypto` (JVM) | Round trips at chunk edge sizes (0, 1, 15, 16, 17, chunk±1, multiples), large payloads, ciphertext contains no plaintext, nonce uniqueness, wrong key, every single-bit flip, truncation at and inside chunk boundaries, chunk swap, header tampering, random-access reads, InputStream skip/mark, streaming to a real file in odd-sized writes, foreign files |
| `KeysTest` | `:crypto` (JVM) | HKDF against RFC 5869 test vector, key separation, item-key binding to id, PIN path and wrong PIN, recovery key format/parse/typos, recovery path, envelope encode/decode, backup container round trip with master key and recovery key, object skipping, wrong keys, manifest tampering, KDF calibration floor, wiped master key |
| `VaultKeysTest` | `:app` (Robolectric) | Create/unlock, wrong PIN, passphrase, recovery + PIN reset, wrong recovery key, Keystore key loss → recovery → re-binding, recovery regeneration, biometric enrol/unlock/disable with PIN fallback, no plaintext master key in key file |
| `LogicTest` | `:app` (Robolectric) | Library grouping/filter/search/sort, viewer index mapping, weak PIN rules, lockout escalation and clock rollback, formatting, EXIF/video date parsing, file kind classification (MIME and name fallback, stored ordinals pinned), preview and label rules, Files grouping/filters/search/sort |
| `VaultPipelineTest` | `:app` (Robolectric, native graphics) | Real JPEG import, duplicate detection, encrypted at rest (no JPEG signature or original bytes), exact decrypt round trip, temp dir empty, thumbnail decrypt, Media3 data source seek/EOF, albums, favourites, trash/restore, orphan reconcile, backup contains no plaintext, same-vault inspect, restore into a new vault with recovery key, wrong key rejected, re-restore idempotent, delete forever removes files, corrupted file detected, empty file skipped. `filesPipeline`: txt, csv, mp3, pdf, bin and jpg import with the right kinds, encrypted at rest, exact round trip, in-memory text preview, kept out of the Library, grouped in Files, stats, hand-off grant and revoke, backup and restore of every kind |
| Screenshot renders | `:app` (Robolectric + Roborazzi), one class per screen | Renders welcome, choose PIN, recovery key, lock (dark/light), library populated (dark/light) and empty, albums, viewer, privacy (dark/light), security model, Files (dark/light), audio player, text document, file details to PNG for visual review |
| Manifest/APK checks | CI | Fails the build if INTERNET / network state permissions appear in either APK; dumps manifest; verifies signature |

Run locally (needs Android SDK for `:app`): `./gradlew :crypto:test :app:testDebugUnitTest -Proborazzi.test.record=true`.
Crypto only, no SDK: `./gradlew -PcryptoOnly=true :crypto:test`.

## Results
See PROJECT_STATUS.md for the latest run. Nothing is marked passed until a run has actually passed.

## Manual checklist for a real phone
1. First launch → setup → recovery key → fingerprint prompt.
2. Import 20 photos and a 1 GB video from the photo picker; leave the app mid-import (should keep going while the
   picker is open; locks and stops if you leave Niva).
3. Scroll the grid fast; pinch to 5 columns and back.
4. Open a photo, zoom 6×, pan, double-tap; swipe down to close.
5. Play the video, seek repeatedly, change speed, rotate the phone.
6. Lock with the power button; reopen; check the app switcher shows a blank preview.
7. Try a screenshot inside Niva (should be blocked).
8. Change fingerprints in Android settings → Niva asks for PIN and turns fingerprint unlock off.
9. Make a backup to a USB drive or folder; erase the vault; restore with the recovery key.
10. Fill storage nearly full and import (should stop cleanly with a message).
11. Files › Add › Audio: add a voice note and a song with cover art; play, seek, change speed, skip to the next one,
    leave and come back (it should resume where you left it). Turn the screen off: playback stops and Niva locks.
12. Files › Add › Documents: add a PDF (several pages) and a .txt; read both; tap a PDF page and zoom.
13. Files › Add › Any file: add a .docx or .zip; "Open with another app" shows the warning, then the chooser.
14. Install the 1.1 update over 1.0: photos, albums and settings are still there.
