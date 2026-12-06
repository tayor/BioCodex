# Privacy Policy — BioCodex

**BioCodex** (`app.biocodex.android`) is built to be **100% offline-first and zero-network**.

## Data Collection

- **Zero data collected**: BioCodex does not collect, transmit, sell, or share any personal data, usage analytics, crash reports, advertising identifiers, or telemetry.
- **Zero network access**: `android.permission.INTERNET` and `android.permission.ACCESS_NETWORK_STATE` are explicitly stripped from the merged Android manifest at build time (`tools:node="remove"`), verified automatically in CI/release checks.
- **Zero proprietary SDKs**: The app contains no Google Play Services, Firebase, analytics, or ad SDKs. Google Play's encrypted `DEPENDENCY_INFO_BLOCK` is disabled in Gradle (`dependenciesInfo { includeInApk = false; includeInBundle = false }`).

## Local Storage & Backups

Android Auto Backup is disabled (`allowBackup=false`). All records are encrypted at rest with SQLCipher and Android Keystore; encrypted backup archives are exported only on user action.

## Android Permissions Used

- **`android.permission.CAMERA`**: Scan paper lab reports and medical documents locally into the encrypted vault.

## Verification

Because BioCodex is free and open-source software (`GPL-3.0-or-later`), anyone can audit the source code and inspect the built APK manifest with `aapt2 dump badging` to confirm that no network permissions or trackers are present.
