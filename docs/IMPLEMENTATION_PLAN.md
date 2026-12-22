# Implementation plan

| Stage | Content | Status |
|---|---|---|
| 1 Inspect and plan | Environment: JDK 21 + Gradle, no Android SDK (dl.google.com unreachable), GitHub push access, no repo creation | Done |
| 2 Product discovery and design | PRODUCT_REQUIREMENTS.md, DESIGN_SYSTEM.md | Done |
| 3 Architecture and threat model | ARCHITECTURE.md, SECURITY_THREAT_MODEL.md | Done |
| 4 Security foundation | `:crypto` module + tests; Keystore, key envelope, PIN/recovery/biometric, SQLCipher | Code done; crypto main source compiles locally, tests run in CI |
| 5 Media management | Import, thumbnails, decoding, video data source, albums, trash, export, backup | Code done |
| 6 UI/UX | All screens on the design system | Code done |
| 7 Visual refinement | Review Robolectric/Roborazzi renders of every main screen, fix issues | Waiting for the first CI run |
| 8 Test and optimise | Unit, end-to-end, screenshot tests; manifest verification | Written; waiting for CI |
| 9 Security audit | SECURITY_AUDIT.md | Static review done; artifact checks run in CI |
| 10 Delivery | Private repo, signed APK release, docs | Repo pushed; APK blocked on build route and signing key |
