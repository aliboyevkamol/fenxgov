# PulDaftar 2.0 — Google Authentication Setup Guide

## Current Status: BLOCKED on Missing `google-services.json`

`google-services.json` was **not found anywhere in this workspace** during inspection. No fake OAuth Client IDs, fabricated SHA-1/SHA-256 fingerprints, or placeholder `google-services.json` files were created.

### Critical `applicationId` / `package_name` Mismatch
- Expected Android package name referenced in prompt: `uz.puldaftar.app`
- Current Gradle `applicationId` in `app/build.gradle.kts`: `com.aistudio.puldaftar.qxvmtk`
- Current `namespace` in `app/build.gradle.kts`: `com.example` (kept unchanged so `R` class and directories stay intact)

You **must** align the Firebase/Google Cloud Android OAuth client package name with the exact `applicationId` built into the APK (either register `com.aistudio.puldaftar.qxvmtk` in Firebase Console alongside `uz.puldaftar.app`, or change `applicationId` when preparing your production release outside AI Studio).

## What Is Already Implemented

- **Backend (`backend/internal/auth/google.go` & `service.go`)**:
  - Pure Go stdlib RS256 Google ID token verifier (`GoogleJWKSVerifier`) fetching & caching Google JWKS.
  - Strictly validates `alg=RS256`, RSA signature, `iss`, `aud` (`GOOGLE_CLIENT_IDS`), `exp`, `iat`, `sub`, `email_verified=true`, and optional `nonce`.
  - Endpoints:
    - `POST /api/v1/auth/google` (no auto-merge by email — returns `EMAIL_ACCOUNT_EXISTS` on collision)
    - `POST /api/v1/auth/google/link` (authenticated manual link)
    - `DELETE /api/v1/auth/google/unlink` (blocks unlinking when `has_password = false`)
    - `GET /api/v1/auth/identities`
  - `/api/v1/health` reports `googleAuth: "configured"` or `"unconfigured"`.
- **Android (`app/src/main/java/com/example/core/auth/GoogleAuthHelper.kt`)**:
  - Modern Jetpack `CredentialManager` + `GetGoogleIdOption` with per-attempt cryptographic `nonce`.
  - Reads Web Client ID from `R.string.google_web_client_id` (currently empty `""` so the app shows a clear, honest `NotConfigured` message instead of crashing).
  - Localized white branded `GoogleAuthButton` on `WelcomeScreen`, `SignUpPhoneScreen`, `SignUpEmailScreen`, and `LoginScreen`.
  - Manual Google account linking/unlinking card in `SecuritySettingsScreen`.

## Exact External Setup Steps

1. **Get SHA-1 and SHA-256 signing fingerprints** (run locally against your debug and release keystores):
   ```bash
   keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android
   ```
   Repeat for your production release keystore (never commit keystore passwords or `.jks` files).

2. **Configure Firebase / Google Cloud Console**:
   - Open your Firebase project -> Project Settings -> Add Android app for `com.aistudio.puldaftar.qxvmtk` (and `uz.puldaftar.app` for production if applicable).
   - Paste both SHA-1 and SHA-256 fingerprints.
   - Enable **Google** under Authentication -> Sign-in method.
   - Download the real `google-services.json` and place it at `app/google-services.json` (ensure it matches your `applicationId`).
   - Locate the **Web client** (`client_type: 3`) `client_id` inside `oauth_client` in `google-services.json`.

3. **Configure Android Client**:
   - Set the real Web Client ID in `app/src/main/res/values/strings.xml`:
     ```xml
     <string name="google_web_client_id">YOUR_REAL_WEB_CLIENT_ID.apps.googleusercontent.com</string>
     ```
   - Never put a client secret in Android resources or `BuildConfig`.

4. **Configure Backend (`backend/.env`)**:
   ```env
   GOOGLE_CLIENT_IDS=YOUR_REAL_WEB_CLIENT_ID.apps.googleusercontent.com
   GOOGLE_JWKS_URL=https://www.googleapis.com/oauth2/v3/certs
   ```
   If you have multiple OAuth client IDs (e.g., staging + production), separate them with commas.

5. **Verify End-to-End**:
   - Hit `GET /api/v1/health` and confirm `"googleAuth": "configured"`.
   - Test Sign-Up with a new Google account -> creates `user_identities` row and issues PulDaftar JWT pair.
   - Test Sign-In with a Google email matching an existing password account -> returns `EMAIL_ACCOUNT_EXISTS` (no auto-merge).
   - Log in with password -> open Security Settings -> link Google -> verify `GET /api/v1/auth/identities` shows `google` -> unlink Google.
   - Verify a Google-only user (`hasPassword = false`) cannot unlink Google until a password is set.
