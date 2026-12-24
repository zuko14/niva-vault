# Changelog

## 1.1.0
- Files tab: audio, documents and any other file, kept apart from photos, with All (grouped), Audio, Documents,
  Other and Favourites, search by name or type, and sort by added, name, size or length.
- Add files from the system file picker: Audio, Documents, or Any file. Albums can now hold any kind of item.
- Audio player: decrypts in memory, seek, ±10 s, previous/next, queue, speed, resume, cover art from the file.
- PDF reader (Android 11+) from an in-memory copy, with page counter and tap to zoom. Text reader for txt, md,
  csv, json, xml and log files.
- Other files: details card, "Open with another app" (with a warning) or "Export a copy".
- Thumbnails show cover art, a PDF's first page, or a type tile. Storage view counts files separately.
- Backups, Recently deleted, favourites and export cover every kind. 1.0 vaults open with no migration.

## 1.0.0
- Encrypted vault for photos and videos: chunked AES-256-GCM, per-item keys, SQLCipher metadata.
- PIN or passphrase unlock bound to the Android Keystore; strong-biometric unlock; recovery key.
- Auto-lock, lock on screen off, escalating lockout, screenshot and recents protection.
- Streaming import from the photo picker or files, duplicate detection, progress and cancel.
- Library with date sections, filters, sort, search, pinch-to-zoom grid, multi-select.
- Viewer with zoom, swipe-to-dismiss, encrypted video streaming with seek, speed and resume.
- Albums, smart Favourites/Videos collections, Recently deleted (30 days), export with warning.
- Encrypted backup and restore (.nivabak), merge without duplicates, restore with recovery key.
- Privacy dashboard with runtime no-network verification and storage insights.
- "Nocturne & Brass" design system, dark and light themes.
