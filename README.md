# Niva Vault

A private, offline vault for photos, videos, audio, documents and any other file on Android.

- **Encrypted on the phone:** chunked AES-256-GCM, a separate key for every file, encrypted thumbnails, SQLCipher metadata.
- **Your keys only:** PIN or passphrase bound to the Android Keystore, optional strong-biometric unlock, a recovery key you write down.
- **Offline by design:** no internet permission, no accounts, no analytics. Verified in CI and on the Privacy screen.
- **Made for daily use:** fast date-grouped grid, zoomable viewer, encrypted video streaming with seeking, albums, Recently deleted, encrypted backups.
- **More than photos:** a Files tab for audio, documents and anything else, with an in-memory audio player, PDF reader and text reader.

| Doc | |
|---|---|
| [Project status](docs/PROJECT_STATUS.md) | What works, what's tested, what's next |
| [Product requirements](docs/PRODUCT_REQUIREMENTS.md) | Features and roadmap |
| [Architecture](docs/ARCHITECTURE.md) | Modules, lifecycle, pipelines, decisions |
| [Design system](docs/DESIGN_SYSTEM.md) | Nocturne & Brass |
| [Threat model](docs/SECURITY_THREAT_MODEL.md) | Key hierarchy, file format, threats |
| [Security audit](docs/SECURITY_AUDIT.md) | Checks and findings |
| [Testing](docs/TESTING.md) | Suites and manual checklist |
| [Build & install](docs/BUILD.md) | Local, CI, signing, installing |
| [Recovery](docs/RECOVERY.md) | What to do when something goes wrong |
| [Implementation plan](docs/IMPLEMENTATION_PLAN.md) | Stages |
| [Changelog](CHANGELOG.md) | |

Stack: Kotlin, Jetpack Compose, Material 3 (as a base), Room + SQLCipher, AndroidX Biometric, Media3, Coroutines/Flow.
Min Android 8.0 (API 26), target 35.
