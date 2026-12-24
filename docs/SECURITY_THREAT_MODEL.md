# Security threat model

## Assets
1. Photo and video content.
2. Metadata: file names, capture dates, dimensions, albums, favourites.
3. The fact that specific items exist (count and sizes are only partially hidden, see below).
4. The master key and everything that can unwrap it (PIN, recovery key, biometric key).

## Key hierarchy

```
PIN / passphrase ──PBKDF2-HMAC-SHA256 (≈450 ms, ≥120k iters, per-vault salt)──► PIN-KEK
                                                     │ AES-256-GCM wrap ("master:pin")
                                                     ▼
                                          inner blob ──AES-256-GCM, Android Keystore key "niva.device.v1"──► pinBlob
Recovery key (160-bit random) ──HKDF-SHA256(salt)──► RK-KEK ──AES-256-GCM wrap ("master:recovery")──► recoveryBlob
Keystore key "niva.biometric.v1" (strong biometric per use, invalidated on enrolment change) ──AES-GCM──► biometricBlob

MASTER KEY (256-bit random, never stored unwrapped)
  ├─ HKDF "niva/v1/database"  ──► SQLCipher raw key (metadata database)
  ├─ HKDF "niva/v1/item-wrap" ──► wraps each per-item FILE KEY (AES-GCM, AAD = "item:<id>")
  └─ HKDF "niva/v1/backup"    ──► wraps a random per-backup key

FILE KEY (256-bit random per item)
  ├─ HKDF "niva/v1/content"   ──► content stream key
  └─ HKDF "niva/v1/thumbnail" ──► thumbnail stream key
```

All of `pinBlob`, `recoveryBlob`, `biometricBlob` and salts live in `noBackupFilesDir/vault/keys.bin`
(written atomically). None of them is usable without a secret.

## Encrypted file format ("NIVA" stream v1)
Chunked AES-256-GCM, 64 KiB plaintext chunks, nonce = 7-byte random prefix ‖ 32-bit chunk index ‖ final flag,
16-byte header as AAD for every chunk. This is the STREAM online-AEAD construction (as used by Tink streaming AEAD
and age). It provides authenticity per chunk, detects reordering, truncation and header tampering, and supports
random access, which is how video seeking works without decrypting to disk. Specification and tests:
`crypto/src/main/kotlin/app/niva/crypto/ChunkedStream.kt`.

No algorithm was invented. Primitives come from the platform JCA provider (Conscrypt/BoringSSL on Android).

## Threats and mitigations

| # | Threat | Mitigation | Residual risk |
|---|---|---|---|
| T1 | Someone copies the app's data folder (backup extraction, forensic image of a powered-off or locked phone without root) | All content, thumbnails and metadata encrypted; master key wrapped; PIN path additionally bound to a non-exportable Keystore key, so offline PIN brute force needs the device | File count and approximate sizes visible |
| T2 | Offline brute force of a 6-digit PIN from copied files | Impossible without the Keystore key (hardware-bound). Weak PINs (repeats, runs) are refused | If an attacker can use the Keystore on the device (root), 10^6 PINs × ~450 ms ≈ 5 days on that device. Passphrase recommended for high threat |
| T3 | Guessing through the app UI | Escalating lockout after 5 wrong attempts (30 s → 30 min) | Lockout state is in app prefs; root can reset it. Documented, not a crypto control |
| T4 | Shoulder-surfing / screenshots / screen recording / app switcher thumbnails | `FLAG_SECURE` on the only activity; `setRecentsScreenshotEnabled(false)` on API 33+; video `SurfaceView.setSecure(true)` | Physical cameras |
| T5 | Phone left unlocked with the app open | Auto-lock on leaving the app (immediately by default, or 30 s / 1 / 5 min), lock on screen off, "Lock now" | Within the chosen grace period the vault stays open |
| T6 | Plaintext leaking to disk (caches, temp files, logs) | Imports are encrypted while streamed; thumbnails decrypted only into an in-memory LRU cleared on lock; video decrypted per chunk in memory; no logging calls in release (R8 strips `android.util.Log`) | The JVM/ART heap may retain decrypted bytes until GC; swap/zram is OS-managed |
| T7 | Android cloud backup / device-to-device transfer copying data | `allowBackup=false`, data-extraction rules exclude every domain, keys stored in `noBackupFilesDir` | — |
| T8 | Network exfiltration (malicious or careless dependency) | No network permission; manifest merge strips INTERNET/ACCESS_NETWORK_STATE; CI fails the build if they appear; Privacy screen verifies at runtime | A compromised OS can still exfiltrate |
| T9 | Tampered or corrupted vault files | Every chunk authenticated; decryption fails loudly; restore verifies each object before accepting it | Corruption means loss of that item (keep backups) |
| T10 | Wrapped item key swapped between rows | Item-key wrap AAD includes the item id | — |
| T11 | Biometric spoofing / biometric change by an attacker | Only class-3 (strong) biometrics; key invalidated by new enrolment; PIN still works | Android biometric security is device-dependent |
| T12 | Loss of PIN | Recovery key | If both are lost: permanent loss, by design |
| T13 | Keystore key loss (rare OEM bugs, some OS updates) | Detected (`NeedsRecovery`), recovery key unlocks and re-binds a new device key | Needs the recovery key |
| T15 | Plaintext leaking while previewing files (PDF, text, audio) | Audio decrypted per chunk in memory; PDFs decrypted into an anonymous memory file (`memfd`, no path, never on flash) and closed on leave; text preview limited to 1 MB in memory and not selectable (no clipboard) | Heap and memory-file pages until freed; Android 8 to 10 cannot preview PDFs in Niva |
| T16 | "Open with another app" handing a file to the wrong or a careless app | Explicit warning before every hand-off; system chooser; provider not exported; one random token per item, read-only, 10-minute expiry, all revoked on lock | Once handed over, the other app has a plaintext copy and may store, back up or upload it. This is the user's decision, stated in the dialog |
| T17 | A file type that exploits a viewer | Niva only parses media through Media3 and the system PdfRenderer, and shows text as text. Other types are never parsed by Niva | A bug in the system PDF renderer or a media codec is an OS issue |
| T14 | Backup file intercepted (cloud, USB) | Backup contains only ciphertext; index sealed with a random key wrapped under the master key; opening needs this vault or the recovery key | File size reveals approximate volume |

## Out of scope (no app can solve)
- A compromised or rooted OS, malware with accessibility or screen-capture privileges while the vault is open.
- Coercion of the user, or an attacker who knows the PIN and has the phone.
- Copies of media still in the system gallery or exported out of the vault.
- Hardware attacks on the TEE/StrongBox.

## Features deliberately not built
- **Decoy vault / plausible deniability.** On Android a second vault's files and the app's behaviour can usually be
  detected by a forensic examiner; offering it would create a false sense of safety. Not implemented.
- **Self-destruct after N wrong PINs.** High risk of accidental total data loss; the lockout already makes UI guessing
  slow. Not implemented.
- **Hiding the app icon.** Fragile on modern Android launchers and not real protection. Not implemented.
