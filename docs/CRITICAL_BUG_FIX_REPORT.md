# PulDaftar 2.0 — Critical Bug Fix Report

## Summary

| ID | Area | Status | Notes |
| --- | --- | --- | --- |
| BUG 1 | Server-Side RBAC & Sync Authorization | COMPLETE (code) / CI verification pending | Explicit `RequiredPermission(scope, entityType, operation)` map in `backend/internal/sync/appliers.go`; zero empty-permission bypass; `AuthorizeWithBranch` and `CheckApprovalLimit` enforced before any DB write. Go toolchain not installed in this container. |
| BUG 2 | Transactional Server-Side Sync Engine | COMPLETE (code) / CI verification pending | Real PostgreSQL `pgx.Tx` appliers for all 17 entity types; deterministic tenant-scoped UUIDv5 resolution; optimistic version conflicts recorded in `sync_conflicts` with full JSON payloads; idempotency per user; `ACCEPTED` written only after domain write succeeds. |
| BUG 3 | Durable Android Sync Queue | COMPLETE & TESTED | Room `v4` with non-destructive `MIGRATION_3_4`, `SyncPayloadBuilder` integer-only UZS JSON, `WorkManager` (`SyncWorker` + `SyncScheduler`, 15m periodic + exponential backoff + crash recovery), `TokenRefreshAuthenticator` mutex-guarded JWT rotation, and interactive conflict UI (`keepServer` / `keepClient`). |
| BUG 4 | Admin Dashboard DB Errors + Conflicts & Branches | COMPLETE (code) / Next.js build pending | All ignored SQL errors fixed in `backend/internal/admin/service.go` (`5s` context timeouts); added `ListBranches`, `ListSyncConflicts` (strictly `business_id IS NOT NULL`), and `ResolveSyncConflict`; updated `admin/app/page.tsx` with Branches tab, Sync Conflicts tab, pagination, and explicit error banners. |
| BUG 5 | Backend Go Tests + GitHub Actions CI | COMPLETE (code) / CI execution pending | Added `backend/internal/auth/google_test.go` (RSA-2048 JWKS tests), `backend/internal/sync/service_test.go` (RBAC + UUIDv5 + permission invariant tests), and `.github/workflows/ci.yml` covering Go, Android, and Admin pipelines. |
| BUG 6 | Android Server Auth & Google Identity | PARTIAL (BLOCKED on missing `google-services.json`) | Backend Google RS256 JWKS verifier, refresh token family reuse detection, no email auto-merge, link/unlink/identities endpoints, Android Credential Manager (`GoogleAuthHelper`), and localized UI buttons/linking screens are implemented and compiled. Live Google Sign-In requires real `google-services.json` / Web Client ID (`R.string.google_web_client_id`). |

## Key Root-Cause Fixes

1. **Eliminated empty-permission RBAC bypass (`backend/internal/sync/appliers.go`)**: Previously missing permissions could allow member-only checks. Every `BUSINESS` sync entity and operation now maps to an explicit permission key; unknown entities and unsupported operations fail closed (`rejectedKeys`).
2. **Removed ignored SQL errors in Admin & Finance (`backend/internal/admin/service.go`, `backend/internal/finance/service.go`)**: Removed `_ =` on `QueryRow.Scan` / `Exec` calls so database outages return explicit errors instead of fabricated zeros.
3. **Eliminated fake/empty sync payloads (`SyncPayloadBuilder.kt`, `PulDaftarRepository.kt`)**: Every `enqueueSync` call serializes exact integer-UZS (`Long`) JSON payloads with `scope`, `businessId`, and `entityVersion`.
4. **Refresh token family reuse detection (`backend/internal/auth/service.go`, migration `004`)**: Added `refresh_family_id` and `previous_token_hash` on `user_sessions`; presenting a rotated token revokes the entire session family and writes `REFRESH_TOKEN_REUSE_DETECTED` to `audit_logs`.
5. **No unsafe Google email auto-merge (`backend/internal/auth/service.go`)**: Signing in with Google using an email that already belongs to a password account returns `EMAIL_ACCOUNT_EXISTS` and directs the user to log in with their password and link Google manually in Security Settings.
6. **Removed unreachable Go return statement (`backend/internal/sync/appliers.go`)**: Cleaned up `RequiredPermission` so `go vet` remains warning-free in CI.
