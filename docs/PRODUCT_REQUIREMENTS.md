# Product requirements

**Product:** Niva Vault ("Niva": from *nivās*, a dwelling: a private room for your memories).
**User:** one person, on their own Android phone (Android 8.0+).
**Promise:** private, encrypted, offline, and pleasant enough to use every day.

## Core (v1.0)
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

## Files (v1.1)
| Area | Requirement | Status |
|---|---|---|
| Kinds | Audio, documents (PDF, Word, Excel, slides, text, e-books) and any other file, classified by MIME type with the name as fallback | Built |
| Import | "Add files" sheet: Audio, Documents, Any file (system file picker); albums can take any file; same streaming encryption and duplicate detection | Built |
| Files tab | Separate from the photo Library: All (grouped Audio / Documents / Other), Audio, Documents, Other, Favourites; search by name or type; sort by added, name, size, length; multi-select favourite, album, export, delete | Built |
| Audio | In-app player decrypting in memory: play/pause, seek, ±10 s, previous/next, queue, speed 0.75–2×, resume position, cover art from the file | Built |
| PDF | In-app reader from an in-memory copy (Android 11+): pages rendered on demand, page counter, tap to zoom | Built |
| Text | First 1 MB of txt, md, csv, json, xml, log and similar; not selectable, so nothing reaches the clipboard | Built |
| Other files | Details card; "Open with another app" (warns first) or "Export a copy" | Built |
| Everywhere | Thumbnails (cover art, PDF first page, or a type tile), albums, favourites, Recently deleted, storage stats, encrypted backup and restore | Built |

## Roadmap (evaluated, not built)
| Idea | Verdict |
|---|---|
| Background audio with the screen off | Needs the vault open while the screen is off and a media service holding a key. Conflicts with lock-on-screen-off; would need an explicit opt-in. Later, carefully |
| Office document preview (docx, xlsx) inside Niva | Needs a bundled offline renderer; large and hard to keep safe. Use "Open with another app" for now |
| Multiple isolated spaces (separate PINs, separate master keys) | Feasible: one envelope + database per space. Later |
| Duplicate *near-match* detection (perceptual hash of thumbnails) | Feasible offline, later |
| Scheduled encrypted backup to a chosen folder | Needs background work while locked; would require a separate backup key. Later, carefully |
| Decoy vault | Rejected: misleading security on Android (see threat model) |
| Self-destruct after N failures | Rejected: accidental total loss risk |
| Cloud sync | Out of scope: offline by design |
| Delete originals from the gallery after import | Rejected for v1: Photo Picker URIs cannot be deleted without broad media permissions; users delete originals themselves in their gallery app. The app says so after every import |
