# Known Limitations & Honest Blockers — PulDaftar 2.0

1. **Container Runtime Gaps (`BLOCKED` — external execution required)**:
   - `go`, `docker`, and `psql` binaries are not present in this build container, so the Go backend (`backend/`), PostgreSQL migrations (`001`–`003`), and Docker Compose stack could not be executed live here.
   - `admin/node_modules` is not preinstalled here, so `next build` / `tsc --noEmit` must be executed after `npm ci` in a networked environment.
   - Workspace is not a Git repository (no `.git` directory), so no release branch was created.
2. **External Provider Integrations (`PARTIAL`)**:
   - Real SMS / OTP delivery requires configuring `SMS_PROVIDER` and `SMS_API_KEY` in `backend/.env`. Until configured, the backend honestly returns HTTP `501 SMS_UNCONFIGURED` and Android debug preview OTP works only in `BuildConfig.DEBUG`.
3. **Android Offline-to-Server Auth Handshake (`PARTIAL`)**:
   - `PulDaftarApi` now defines full `auth/register`, `auth/login`, `auth/refresh`, `auth/logout`, `sync/batch`, `sync/status`, and `sync/changes` endpoints and `SessionPreferences` stores encrypted server access/refresh tokens; the Android Auth screens still default to local offline PBKDF2 authentication until a live Go API URL is deployed and wired to an explicit online sign-in toggle.
4. **Go Backend Domain Expansion (`PARTIAL`)**:
   - Core auth, sessions, personal wallets/transactions, business/branches/roles/PnL, sync batch/conflict/changes, and platform admin APIs are fully implemented with real parameterized `pgx/v5` SQL. Full dedicated CRUD endpoints for server-side products/stock-batches/POS sales/purchases/service-orders remain queued for the next backend iteration (currently carried safely inside `sync_operations`).
