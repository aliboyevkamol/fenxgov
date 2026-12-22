# Production Deployment Guide — PulDaftar 2.0

## Architecture Components
1. **PostgreSQL 16** — Durable primary ledger (`NUMERIC(20,0)` UZS minor units, UUID keys, RLS enabled).
2. **Go API (`backend/`)** — Layered REST API compiled to static non-root `distroless` container image (`port 8080`).
3. **Next.js Admin Panel (`admin/`)** — Platform administration web app (`port 3000`).
4. **Android App (`app/`)** — Offline-first Kotlin/Compose client with encrypted token storage and Room v3.

## Step-by-Step Deployment
1. Copy `backend/.env.example` to `backend/.env` and fill strong secrets:
   - `POSTGRES_PASSWORD` (unique random password)
   - `JWT_SECRET` (`openssl rand -hex 32`)
   - `APP_ENV=production`
   - `CORS_ALLOWED_ORIGINS=https://admin.puldaftar.uz` (HTTPS only, no `*`)
   - `POSTGRES_SSLMODE=require` (or external managed PostgreSQL with `sslmode=verify-full`)
   - Optional initial `ADMIN_BOOTSTRAP_EMAIL` and `ADMIN_BOOTSTRAP_PASSWORD` (>= 12 chars); remove after first boot.
2. Start database and API:
   ```bash
   docker compose --env-file backend/.env up -d --build
   ```
3. Verify API health:
   ```bash
   curl -fsS https://api.puldaftar.uz/api/v1/health
   ```
4. Apply SQL migrations cleanly on managed PostgreSQL (in order):
   - `backend/migrations/001_initial_schema.sql`
   - `backend/migrations/002_personal_modes_roles.sql`
   - `backend/migrations/003_sessions_sync_admin_services.sql`
5. Put TLS reverse proxy (Nginx / Caddy / Cloud Load Balancer) in front of API and Admin panel.
6. Confirm zero `sslmode=disable` and zero wildcard CORS in production logs.
