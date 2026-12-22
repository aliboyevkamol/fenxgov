# PulDaftar 2.0 — Remaining Blockers

## P0 Release Blockers (Must Resolve Before Staging / Production)

1. **Missing `backend/go.sum` & unverified Go build/tests**: Container has no `go` or `gofmt` binary. Run `go mod tidy`, `gofmt -l .`, `go vet ./...`, `go test -race ./...`, and `go build -o /tmp/puldaftar-api ./cmd/api`.
2. **Unverified PostgreSQL migrations `001..006` & RLS**: Container has no `psql` or `docker`. Run all migrations against PostgreSQL 16 and verify `puldaftar_app` (non-superuser) enforces `FORCE ROW LEVEL SECURITY`.
3. **Admin panel unbuilt**: `admin/node_modules` absent. Run `npm ci && npx tsc --noEmit && npm run build` in `admin/`.
4. **Missing live auth & SMS configuration**: `DEVSMS_API_TOKEN`, `GOOGLE_CLIENT_IDS`, and `app/google-services.json` are absent; live DevSMS OTP and Google Sign-In remain untested.
5. **No `.git` metadata in workspace**: Changes in this container could not be committed or pushed to `main`. Apply/commit changes from a checked-out repo.
6. **Release signing & production infrastructure**: Release keystore, signed APK/AAB, R8/ProGuard verification, TLS certificates, `TRUSTED_PROXY_CIDRS` matching the real ingress proxy, and automated DB backup/restore testing are required before production launch.

## P1 Engineering Follow-Ups

1. **Android `sync_queue` user isolation**: Add `ownerUserId` to `SyncQueueEntity` (Room migration 4→5) and filter `getPendingSyncItems` by authenticated `userId`.
2. **Android PIN & biometric app lock gate**: Implement real `BiometricPrompt` + PBKDF2-verified PIN lock screen overlay (an honest Uzbek notice is currently displayed under the toggles).
3. **Employee invite API routes**: Wire `POST /api/v1/businesses/{businessId}/invites` and `POST /api/v1/invites/accept` to the new `employee_invites` table in migration `006`.
4. **Personal finance sync expansion**: Add sync payload builders/appliers for budgets, savings goals, recurring transactions, and custom categories.
5. **Strict `OTP_SECRET` in production**: Consider making empty `OTP_SECRET` a hard error in production once deployment env files are updated.
6. **Admin CSP & pagination**: Add strict `Content-Security-Policy` in `admin/next.config.mjs` and server-driven pagination UI controls.
7. **Distributed rate limiting**: Replace or augment in-memory `RateLimiter` if running multiple backend replicas.
