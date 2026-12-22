# Admin Panel Deployment — PulDaftar 2.0

## Environment
Copy `admin/.env.example` to `admin/.env.local` (or host env settings):
```
NEXT_PUBLIC_API_BASE_URL=https://api.puldaftar.uz/api/v1
```

## Build & Start
```bash
cd admin
npm ci
npm run typecheck
npm run lint
npm run build
npm run start
```

## Security Guarantees
- Separate `platform_admins` JWT login (`POST /api/v1/admin/auth/login`).
- Bearer token stored strictly in React memory — lost cleanly on refresh/tab close (zero `localStorage` persistence).
- Security response headers enforced in `next.config.mjs` (`X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`, `Referrer-Policy: no-referrer`).
- Personal finance data is never fetched or exposed.
