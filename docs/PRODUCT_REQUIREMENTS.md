# Product requirements

**Product:** Niva Vault ("Niva": from *nivās*, a dwelling: a private room for your memories).
**User:** one person, on their own Android phone (Android 8.0+).
**Promise:** private, encrypted, offline, and pleasant enough to use every day.

## Core (v1.0, in this build)
| Area | Requirement | Status |
|---|---|---|
| Setup | Welcome, choose 6-digit PIN or passphrase, weak-PIN check, confirm, recovery key with typed confirmation, optional fingerprint | Built |
| Unlock | PIN / passphrase, strong biometric, recovery key with new PIN, escalating lockout | Built |
| Locking | Auto-lock (immediate / 30 s / 1 min / 5 min), lock on screen off, lock now, no content during lock transition | Built |
| Import | System photo picker (≤100 per batch) and file browser (any number), streaming encryption, progress, cancel, duplicate detection, storage check, originals untouched | Built |
| Library | Date-grouped grid, filters (all/photos/videos/favourites), sort (newest/oldest/added/largest), search by name or date, pinch to change columns, multi-select | Built |
| Viewer | Swipe pager, pinch/double-tap zoom, swipe-down dismiss, details sheet, favourite, add to album, export, delete, immersive mode | Built |
| Video | Encrypted streaming, seek, ±10 s, speed 0.5–2×, mute, resume position | Built |
| Albums | Create, rename, delete (keeps items), add from vault or import straight in, remove, set cover, smart Favourites and Videos | Built |
| Deletion | Recently deleted for 30 days, restore, delete forever, empty | Built |
| Export | Decrypted copies to a user-chosen folder, with explicit warning | Built |
| Backup | Encrypted `.nivabak` to any SAF location, restore from same vault or with recovery key, merge without duplicates | Built |
| Privacy dashboard | Encryption status, runtime no-network check, screenshot protection, auto-lock, last backup warning, storage breakdown and largest items | Built |
| Settings | Change PIN/passphrase, biometric toggle, new recovery key, theme (system/dark/light), grid size, erase vault | Built |

## Roadmap (evaluated, not built)
| Idea | Verdict |
|---|---|
| Encrypted documents (PDF, IDs) with an in-app viewer | Next. Same stream format (`KIND_DOCUMENT` reserved); needs an offline PDF renderer (PdfRenderer can read from a pipe) |
| Multiple isolated spaces (separate PINs, separate master keys) | Feasible: one envelope + database per space. Later |
| Duplicate *near-match* detection (perceptual hash of thumbnails) | Feasible offline, later |
| Scheduled encrypted backup to a chosen folder | Needs background work while locked; would require a separate backup key. Later, carefully |
| Decoy vault | Rejected: misleading security on Android (see threat model) |
| Self-destruct after N failures | Rejected: accidental total loss risk |
| Cloud sync | Out of scope: offline by design |
| Delete originals from the gallery after import | Rejected for v1: Photo Picker URIs cannot be deleted without broad media permissions; users delete originals themselves in their gallery app. The app says so after every import |
