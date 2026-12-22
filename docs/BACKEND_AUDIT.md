# PulDaftar 2.0 — Backend Audit (Go API)

- **Stack**: Go (`net/http`), `pgx/v5`, stdlib `crypto/rsa`/`crypto/hmac`/`crypto/aes`, DevSMS Universal OTP client
- **Execution Status**: **BLOCKED (no `go` or `gofmt` binary in container; `backend/go.sum` missing)**
- **Static Checks Executed**: Delimiter balance across all **25 `.go` files** (0 issues) and import-usage check across all **11 edited Go files** (0 unused imports).

## 1. Fixes Applied in This Audit

| File | Severity | Fix |
| --- | --- | --- |
| `internal/config/config.go` | P1 | Added `OTPSecret` (separate from `JWT_SECRET`, distinct check in prod) and `TrustedProxyCIDRs` CIDR/IP validation. |
| `internal/config/config_test.go` | P1 | Added tests for `OTP_SECRET` separation/length and `TRUSTED_PROXY_CIDRS` validation. |
| `internal/middleware/middleware.go` | P0 | Replaced blind `X-Forwarded-For` trust with CIDR-scoped right-to-left hop parsing via `SetTrustedProxies`. |
| `internal/middleware/middleware_test.go` | P1 | Added unit tests verifying untrusted `X-Forwarded-For` spoofing is ignored and invalid hops fall back to `RemoteAddr`. |
| `internal/auth/service.go` | P0 | Email signup forces `phone = NULL`; login adds per-account lockout (5 failures → 15 min); `Refresh` archives hashes in `refresh_token_history` and commits revocation + audit log on replay; added `VerifyActiveUserSession`; checked `AdminLogin` `last_login_at` error. |
| `internal/auth/otp.go` | P0 | Uses `otpSecret()`; rejects non-phone contacts (e.g. `@`) in SMS OTP `ResetPassword`; adds `ConfirmActionWithOTPForUser`; sets `phone_verified = TRUE` on OTP registration. |
| `internal/http/router.go` | P0 | Calls `middleware.SetTrustedProxies`; enforces `VerifyActiveUserSession` in `requireUser`; binds `handleOTPConfirm` strictly to authenticated user's DB phone. |
| `internal/business/service.go` | P0 | Fail-closed `AuthorizeWithBranch` when `branchId` is empty for restricted employees; verifies `branchId` belongs to `businessId`; checks `role_permissions` SQL error in `CreateRole`; added missing `fmt` import. |
| `internal/finance/service.go` | P0 | Removed negative gross profit clamping in `GetBusinessPnL`; enforced `TRANSFER` `targetWalletId` invariants and non-archived wallet checks in `RecordPersonalTransaction`. |
| `internal/sync/service.go` | P0 | Added per-entity `pg_advisory_xact_lock`, rejected equal-version overwrites on `UPDATE`/`DELETE`/`VOID` as `CONFLICT`, and added RBAC/branch/`OWN_RECORDS` filtering in `ChangesSince` (closing DB rows before per-item auth queries). |
| `internal/sync/appliers.go` | P0 | Added `requireBusinessBranch`, `requireBusinessEntity`, and `verifyWalletOwnership` (personal + business); enforced `TRANSFER` target-wallet checks; separated `CREATE` (strict `INSERT`) from `UPDATE` (strict `UPDATE`, no `VOIDED` resurrection, validates/updates transaction `amount`); checked `RowsAffected()` on all deletes/voids. |

## 2. Prior Stage-1 Fixes Preserved on Disk

- `internal/sync/appliers.go`: `default:` branches in `RequiredPermission` (fixes `missing return`).
- `internal/auth/otp.go`: sorted `pg_advisory_xact_lock`, AES-256-GCM `pending_code_enc` for safe ambiguous retry, committed failed attempt counter outside rolled-back tx.
- `internal/sms/devsms_test.go`: single-call assertion on `502` (no blind retry).

## 3. Remaining Backend Work / Verification Needed

- Generate and commit `backend/go.sum` using `go mod tidy` in a Go-enabled environment.
- Run `gofmt -l .`, `go vet ./...`, `go test -race ./...`, and `go build -o /tmp/puldaftar-api ./cmd/api`.
- Add integration tests against real PostgreSQL 16 for RLS, refresh-token replay revocation, sync IDOR attempts, and `ChangesSince` RBAC filtering.
- Consider adding `employee_invites` HTTP endpoints wired to the new table in migration `006`, and enforce `GetBusinessPnL` branch filtering when called with a branch parameter.
- In-memory `RateLimiter` works for a single instance; distributed deployments should back rate limiting with Redis/gateway limits.
