# PulDaftar 2.0 — Production Deployment Checklist

## 1. Backend API (`backend/`)
- Copy `backend/.env.example` to your secret manager / server `backend/.env` (never commit secrets).
- Required environment variables:
  - `DATABASE_URL` (PostgreSQL 16+ with TLS)
  - `JWT_SECRET` (cryptographically random, ≥ 32 bytes)
  - `CORS_ALLOWED_ORIGINS` (explicit Admin Panel origin)
  - `ADMIN_BOOTSTRAP_EMAIL` / `ADMIN_BOOTSTRAP_PASSWORD` (rotate immediately after first login)
  - `GOOGLE_CLIENT_IDS` (comma-separated real OAuth Web Client IDs, e.g., `client_type: 3` from `google-services.json`)
  - `GOOGLE_JWKS_URL=https://www.googleapis.com/oauth2/v3/certs`
- Apply migrations `001`–`004` with `ON_ERROR_STOP=1`.
- Build & run:
  ```bash
  cd backend && go vet ./... && go test -race ./... && go build ./cmd/api
  ```
- Verify `GET /api/v1/health` returns `"status": "ok"`, `"database": "ok"`, and `"googleAuth": "configured"`.

## 2. Next.js Admin Panel (`admin/`)
- Set `NEXT_PUBLIC_API_BASE_URL` to the production HTTPS API base (e.g., `https://api.puldaftar.uz/api/v1`).
- Run:
  ```bash
  cd admin && npm ci && npx tsc --noEmit && npm run build
  ```
- Deploy behind HTTPS with strict CSP and frame-ancestors headers.

## 3. Android Release (`app/`)
- Place the real `google-services.json` at `app/google-services.json` matching your release `applicationId`.
- Set real `google_web_client_id` in `app/src/main/res/values/strings.xml`.
- Sign with your production keystore stored securely in CI secrets (never commit `.jks` or passwords).
- Build release bundle: `./gradlew :app:bundleRelease`.
- Verify Play Console SHA-1/SHA-256 App Signing certificates are registered in Firebase Console.

## 4. CI Pipeline (`.github/workflows/ci.yml`)
- Runs Go (`gofmt`, `go vet`, `go test -race`, `go build`), Android (`testDebugUnitTest`, `assembleDebug`), and Admin (`npm install`, `tsc --noEmit`, `npm run build`).
