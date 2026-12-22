# Environment Configuration — PulDaftar 2.0

Environment files are strictly separated by runtime boundary:

| File | Scope | Packaged into Android APK? |
|------|-------|----------------------------|
| `/.env.example` | Optional Android-only build flags (commented by default) | Only uncommented keys |
| `/backend/.env.example` | Go API, PostgreSQL, JWT, CORS, Admin bootstrap, SMS | **NO** |
| `/admin/.env.example` | Next.js Admin Panel (`NEXT_PUBLIC_API_BASE_URL`) | **NO** |

## Critical Rule
Never place `JWT_SECRET`, `POSTGRES_PASSWORD`, `DATABASE_URL`, `ADMIN_BOOTSTRAP_PASSWORD`, or `SMS_API_KEY` inside the root `/.env` or `/.env.example`. The Android Secrets Gradle Plugin compiles uncommented root env entries directly into `BuildConfig.java`.
