# PulDaftar 2.0 — Remaining Blockers

## P0 Release Blockers (Must Resolve Before Staging / Production)

1. **Missing `backend/go.sum` & unverified Go build/tests**: Container has no `go` or `gofmt` binary. Run `cd backend && go mod tidy && gofmt -l . && go vet ./... && go test -race ./... && go build -o /tmp/puldaftar-api ./cmd/api`.
2. **Unverified PostgreSQL migrations `001..007` & RLS**: Container has no `psql` or `docker`. Run all migrations against PostgreSQL 16 and verify `puldaftar_app` (non-superuser) enforces `FORCE ROW LEVEL SECURITY` including `lookup_google_identity_owner`.
3. **Admin panel unbuilt**: `admin/node_modules` absent. Run `cd admin && npm ci && npx tsc --noEmit && npm run build`.
4. **Missing live auth & SMS configuration**: `DEVSMS_API_TOKEN`, `GOOGLE_CLIENT_IDS`, and `app/google-services.json` are absent; live DevSMS OTP and Google Sign-In remain untested.
5. **No `.git` metadata in workspace**: Changes in this container could not be committed or pushed to `main`. Apply/commit changes from a checked-out repo.
6. **Release signing & production infrastructure**: Release keystore, signed APK/AAB, R8/ProGuard verification, TLS certificates, `OTP_SECRET` in production env, `TRUSTED_PROXY_CIDRS` matching the real ingress proxy, and automated DB backup/restore testing are required before production launch.

## P1 Engineering Follow-Ups

1. **Android PIN & biometric app lock gate**: Implement real `BiometricPrompt` + PBKDF2-verified PIN lock screen overlay (an honest Uzbek notice is currently displayed under the toggles).
2. **Personal finance sync expansion**: Add sync payload builders/appliers for budgets, savings goals, recurring transactions, and custom categories.
3. **Distributed rate limiting**: Replace or augment in-memory `RateLimiter` if running multiple backend replicas.
4. **Admin CSP hardening & pagination**: Tighten `script-src`/`connect-src` for exact production origins (remove `'unsafe-inline'` via nonces if needed) and verify server-driven pagination UX.

## Completed in Final Hardening Pass
- Android `sync_queue` `ownerUserId` isolation (Room migration `4 → 5`, verified by Robolectric).
- Strict `OTP_SECRET` requirement in production & `BootstrapAdmin` fail-closed exit.
- `SECURITY DEFINER` `lookup_google_identity_owner` (migration `007`) + `SetRLSUser` in `GoogleAuth` and `LinkGoogle`.
- Server-side `employee_invites` endpoints (`POST .../invites`, `DELETE .../invites/{id}`, `POST /api/v1/invites/accept`).
- Optional `branchId` filtering on `GET /api/v1/businesses/{businessId}/reports/pnl`.
- Android `data_extraction_rules.xml` explicit excludes & deprecated icon cleanup.
- Admin `Content-Security-Policy` header & explicit `401` session-expired notice.
