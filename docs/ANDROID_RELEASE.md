# Android Release Guide — PulDaftar 2.0

- **Package / Application ID**: `com.aistudio.puldaftar.qxvmtk` (`namespace = "com.example"` unchanged)
- **Database Version**: Room `version = 3` (`MIGRATION_1_2`, `MIGRATION_2_3`, zero destructive fallback)
- **Security Checks Verified**:
  - `android:allowBackup="false"`
  - `android:usesCleartextTraffic="false"`
  - Encrypted session/refresh tokens via Android Keystore AES-256-GCM (`TokenCrypto.kt`)
  - `HttpLoggingInterceptor` disabled in release builds; sensitive headers redacted in debug
  - Server secrets excluded from root `/.env.example`

## Build & Verify
```bash
./gradlew :app:testDebugUnitTest --no-daemon
./gradlew :app:assembleRelease
```
Configure `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` via CI/environment secrets when building a signed release APK/AAB.
