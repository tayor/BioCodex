# BioCodex

Encrypted offline personal medical dossier and lab biomarker vault.

**Package ID:** `app.biocodex.android` · **License:** `GPL-3.0-or-later` · **100% Offline & FOSS**

## Features

- Encrypted local database (SQLCipher) and encrypted document vault
- Multi-profile support for personal or family health records
- Clinical biomarker tracking with reference ranges and trend visualization
- Offline PDF lab report text parsing powered by FOSS PdfBox-Android
- Camera document capture for lab sheets and prescriptions
- Printable doctor-visit summary PDF exports and encrypted local backups
- Biometric and passphrase vault locking
- Strictly air-gapped: INTERNET, ACCESS_NETWORK_STATE, and ACCESS_WIFI_STATE permissions are removed at build time
- Android cloud backup is disabled (allowBackup=false)
- Camera permission is used solely for capturing medical documents on-device
- Zero telemetry, zero cloud sync, and zero proprietary libraries

## Privacy & Permissions

- `CAMERA`: Capture lab reports and medical documents directly into the encrypted vault.
- **No network permissions**: `INTERNET`, `ACCESS_NETWORK_STATE`, and `ACCESS_WIFI_STATE` are stripped at build time.

- `dependenciesInfo` is disabled (`includeInApk = false`, `includeInBundle = false`) so no encrypted Google Play dependency metadata block is embedded in release APKs.
- Zero Google Play Services, Firebase, analytics, ads, or proprietary SDKs.

## Local Development & Signed APK Build

> Neither signing keystores nor built APKs are ever tracked by git (protected by `.gitignore`).

1. **Generate a release keystore (one-time per app):**
   ```bash
   ./scripts/generate-keystore.sh
   ```
   This creates `signing/biocodex-release.jks` and `keystore.properties` locally (both gitignored) and prints your SHA-256 certificate fingerprint. Back up the `.jks` file and passwords safely.

2. **Build a signed release APK locally:**
   ```bash
   ./scripts/build-local-release.sh
   ```
   The verified APK and `.sha256` checksum are written to `./dist/` (gitignored).

3. **Run unit tests or debug build (no keystore required):**
   ```bash
   ./gradlew testDebugUnitTest assembleDebug
   ```

## Automated GitHub Actions Release

1. Push this app directory as its own GitHub repository.
2. Add the 4 signing secrets to **Settings → Secrets and variables → Actions** (or run `./scripts/setup-github-secrets.sh`):
   - `KEYSTORE_BASE64`: Base64-encoded `.jks` keystore (`base64 -w 0 signing/biocodex-release.jks`)
   - `STORE_PASSWORD`: Keystore password
   - `KEY_ALIAS`: Signing key alias (default: `biocodex`)
   - `KEY_PASSWORD`: Key password
3. Tag and push a release:
   ```bash
   git tag v1.0.0
   git push origin v1.0.0
   ```
   `.github/workflows/release.yml` runs unit tests, builds and signs the release APK, verifies the signature and zero-`INTERNET` manifest policy, and publishes `biocodex-v1.0.0.apk` + `.sha256` on GitHub Releases.

## Store & Fastlane Metadata

Fastlane metadata is ready at `fastlane/metadata/android/en-US/`:
- `title.txt`, `short_description.txt`, `full_description.txt`
- `changelogs/1.txt` (add `<versionCode>.txt` on future releases)
- `images/icon.png` (512×512 PNG) and `images/featureGraphic.png` (1024×500 PNG)
- `images/phoneScreenshots/` — **add 2–8 PNG/JPG screenshots here** (e.g., `1.png`, `2.png`, ...) after installing your built APK, then delete `.gitkeep`.

> **Ready to publish:** `applicationId`, `namespace`, and all source packages are already unified as `app.biocodex.android` with zero manual code changes required. Once published, never change `app.biocodex.android` or your signing key.

## Documentation

- [Privacy Policy](PRIVACY.md) — zero-network guarantee and permission breakdown
- [Changelog](CHANGELOG.md) — release history

## License

This project is licensed under `GPL-3.0-or-later`. See [LICENSE](LICENSE) for the full text.
