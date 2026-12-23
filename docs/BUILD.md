# Build, sign and install

## Requirements
JDK 17+, Android SDK (platform 35, build-tools 35), or just GitHub Actions.

## Local build
```bash
git clone https://github.com/zuko14/niva-vault && cd niva-vault
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
./gradlew :crypto:test :app:testDebugUnitTest      # tests
./gradlew :app:assembleDebug                         # app/build/outputs/apk/debug/
```
The debug build installs next to the release build (package `app.niva.vault.debug`) and has its own vault.

## Release signing (keep the key OUT of git)
Generate a key once and store it safely (password manager + offline copy). If you lose it you can't ship updates that
install over the existing app, and uninstalling to reinstall destroys the vault unless you have a backup.
```bash
keytool -genkeypair -keystore niva-release.jks -storetype PKCS12 -alias niva -keyalg RSA -keysize 4096 -validity 36500
```
Either create an untracked `keystore.properties` in the project root:
```
storeFile=/absolute/path/niva-release.jks
storePassword=...
keyAlias=niva
keyPassword=...
```
or set `NIVA_KEYSTORE_PATH`, `NIVA_KEYSTORE_PASSWORD`, `NIVA_KEY_ALIAS`, `NIVA_KEY_PASSWORD`. Then:
```bash
./gradlew :app:assembleRelease     # app/build/outputs/apk/release/app-release.apk
```

## GitHub Actions
`.github/workflows/android.yml` runs on every push to `main`: crypto tests, app tests (with screenshots),
debug and release APKs, a manifest check that fails on any network permission, and, when signing secrets exist,
publishes a signed APK as a GitHub release `v1.0.0-buildN`. Without them it publishes a debug-signed pre-release
`test-buildN` for trying the app.

Required secrets (Settings › Secrets and variables › Actions):
- `NIVA_KEYSTORE_B64`: the .jks file as one line of base64 (`base64 -w0 niva-release.jks`)
- `NIVA_KEYSTORE_PASSWORD`: the keystore password

Optional: `NIVA_KEY_ALIAS` (defaults to `niva`) and `NIVA_KEY_PASSWORD` (defaults to the keystore password).

## Install on the phone
1. Open the release page on the phone while signed in to GitHub (the repo is private) and tap the `.apk`.
2. Allow your browser to install apps when Android asks, then tap **Install**.
3. If Play Protect warns that it doesn't know the app, choose to install anyway.
4. Later releases signed with the same key install over it and keep your vault.

Or with a cable: `adb install -r Niva-Vault-1.0.0-buildN.apk`.
