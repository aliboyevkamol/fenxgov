# PulDaftar 2.0 — Known Limitations & External Dependencies

1. **Missing `google-services.json` & `applicationId` Mismatch (BLOCKED)**:
   - No `google-services.json` exists in this workspace.
   - `R.string.google_web_client_id` is intentionally empty (`""`) until real Firebase/OAuth credentials are provided.
   - Current Android `applicationId` is `com.aistudio.puldaftar.qxvmtk`, whereas `uz.puldaftar.app` was mentioned in the specification. Align both before releasing Google Sign-In.

2. **Unavailable Local Toolchains in This Build Environment**:
   - `go`, `docker`, `psql`, and `admin/node_modules` are not installed in this container.
   - Backend Go tests (`google_test.go`, `sync/service_test.go`), PostgreSQL migration `004`, and Next.js build (`admin/app/page.tsx`) must be verified in GitHub Actions (`.github/workflows/ci.yml`) or your staging environment.

3. **SMS / Email OTP Delivery**:
   - Local OTP verification supports debug preview codes (`BuildConfig.DEBUG`) only; production SMS/email delivery requires connecting an external provider (e.g., Eskiz/PlayMobile/SMTP) on the backend.

4. **Server-to-Client Incremental Pull UI**:
   - `GET /api/v1/sync/changes` and Retrofit `syncChanges` exist; automatic delta pull merge into Room tables after login on a second device is documented as a follow-up enhancement.

5. **Device-Level Biometric / PIN Prompt**:
   - Security preference toggles are persisted in DataStore, while hardware `BiometricPrompt` integration should be wired before Play Store production launch.
