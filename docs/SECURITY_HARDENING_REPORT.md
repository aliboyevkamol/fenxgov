# Security Hardening Report — PulDaftar 2.0

## Applied Hardening Measures
1. **Android Manifest Hardening (`app/src/main/AndroidManifest.xml`)**:
   - Set `android:allowBackup="false"` to prevent unencrypted ADB/cloud extraction of local financial data.
   - Set `android:usesCleartextTraffic="false"` to enforce HTTPS-only network transport.
2. **Encrypted Session Storage (`TokenCrypto.kt` + `SessionPreferences.kt`)**:
   - Session access tokens and refresh tokens are encrypted at rest via Android Keystore **AES-256-GCM**.
   - Explicit fallback only activates in non-device JVM test environments without `AndroidKeyStore`.
3. **Secret Separation (`.env.example` vs `backend/.env.example`)**:
   - Removed all server-side secrets (`JWT_SECRET`, `POSTGRES_PASSWORD`, `ADMIN_BOOTSTRAP_*`, `SMS_API_KEY`) from root `/.env.example` so the Secrets Gradle Plugin never embeds them into Android `BuildConfig.java`.
4. **Network Logging Redaction (`PulDaftarApi.kt`)**:
   - `HttpLoggingInterceptor` is gated strictly behind `BuildConfig.DEBUG` and redacts `Authorization` and `Cookie` headers.
5. **Go Backend Security Controls (`backend/internal/*`)**:
   - Fail-closed startup config rejecting missing `DATABASE_URL`, short/placeholder `JWT_SECRET`, `sslmode=disable` or wildcard/HTTP CORS origins in production.
   - `bcrypt` cost 12 password hashing, HMAC-SHA256 JWT with `iss`/`aud`/`exp`/`sid`/`typ` checks, atomic refresh token rotation in PostgreSQL transactions, OTP attempt limiting, password reset revoking all user sessions.
   - Server-side RBAC check (`business.Authorize`) enforced on business routes and every business-scoped sync mutation.
   - Rate limiting (`20 req/min` per IP+path) on auth/admin login/OTP routes.
   - Security headers (`X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`, `Cache-Control: no-store`).
   - Parameterized SQL everywhere via `pgx/v5`.
   - Separate `platform_admins` & `admin_sessions` tables verified against active DB session on every admin route.
6. **Next.js Admin Panel (`admin/app/page.tsx`)**:
   - Bearer token stored strictly in React memory — **never** in `localStorage` or `sessionStorage`.
   - No hardcoded passwords or mock bypass buttons.
   - Strict privacy boundary: personal finance balances, wallets, and transactions are excluded at both SQL and API levels.
7. **Database Defense-in-Depth (`backend/migrations/003_sessions_sync_admin_services.sql`)**:
   - PostgreSQL Row Level Security (RLS) enabled on `personal_budgets`, `savings_goals`, and `savings_contributions` using `app.current_user_id`.

## Remaining Operational Security Items (External Env)
- Configure TLS termination (Nginx/Caddy/ALB) and managed PostgreSQL with `sslmode=require` or `verify-full`.
- Provision real SMS gateway credentials for OTP delivery.
- Execute live `go test ./...`, `psql` migration validation, and penetration testing once external runtimes are available.
