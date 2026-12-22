# PulDaftar 2.0 — Security Findings

## 1. Secret Scan Summary

High-confidence regex scan across all non-binary project files returned **0 real committed secrets** (2 hits matched empty `DEVSMS_API_TOKEN=` placeholders in `backend/.env.example` and `docs/DEVSMS_INTEGRATION.md`).

## 2. Findings & Remediation Table

| ID | Severity | Area | Finding (Verified in Source) | Status | Remediation |
| --- | --- | --- | --- | --- | --- |
| SEC-01 | P0 Critical | Middleware | `ClientIP` blindly trusted `X-Forwarded-For` from any caller, enabling rate-limit bypass and spoofed audit IPs. | **FIXED** | Added `TRUSTED_PROXY_CIDRS` config and right-to-left hop validation in `middleware.go`; untrusted peers fall back to `RemoteAddr`. |
| SEC-02 | P0 Critical | Auth / JWT | `requireUser` checked JWT signature/expiry only; logged-out, revoked, or suspended users kept API access until token expiry. | **FIXED** | Added `VerifyActiveUserSession` and enforced it in `requireUser` in `router.go`. |
| SEC-03 | P0 Critical | Auth / Sessions | `Refresh` revoked the session family inside `WithTx` and returned `ErrInvalidToken`, rolling back the revocation and audit log; only 1 previous token hash was stored. | **FIXED** | Added `refresh_token_history` table (migration `006`) and committed revocation + audit log before returning `ErrInvalidToken`. |
| SEC-04 | P0 Critical | Auth / Account Takeover | Email `Register` persisted an unverified `phone` into `users.phone`, allowing pre-claiming of a victim's phone number. | **FIXED** | Email signup now forces `phone = NULL`, requires email, and directs phone registration to OTP-verified `/api/v1/auth/otp/register`. |
| SEC-05 | P0 Critical | Auth / OTP | `ResetPassword` stripped digits from any string (including emails), and `handleOTPConfirm` accepted an arbitrary `phone` from the caller body. | **FIXED** | Rejected non-phone contacts (e.g. `@`) in SMS OTP `ResetPassword`; bound `handleOTPConfirm` to authenticated `claims.Subject` phone via `ConfirmActionWithOTPForUser`. |
| SEC-06 | P0 Critical | Auth / Brute Force | Password `Login` had no per-account failed attempt counter or lockout. | **FIXED** | Added `failed_login_attempts` / `locked_until` (5 failures → 15 min lock) in migration `006` and `auth/service.go`. |
| SEC-07 | P0 Critical | RBAC | `AuthorizeWithBranch` skipped branch verification whenever `branchId` was omitted/empty. | **FIXED** | Non-owner branch-restricted employees now fail closed when `branchId` is empty, and provided `branchId` is verified to belong to `businessId`. |
| SEC-08 | P0 Critical | Sync / IDOR | `applyWallet`, `applyTransaction`, and business entity appliers lacked strict wallet/target-wallet/branch/FK ownership verification across tenants. | **FIXED** | Added `verifyWalletOwnership`, `requireBusinessBranch`, and `requireBusinessEntity` across all relevant appliers; enforced `TRANSFER` target-wallet invariants. |
| SEC-09 | P0 Critical | Sync / Pull Leak | `ChangesSince` returned all business sync rows to any active member without role permission, branch scope, or `data_visibility` checks. | **FIXED** | Filtered business changes by ownership or `AuthorizeWithBranch` + `viewPermissionForEntity` + `OWN_RECORDS` visibility (with row buffering to prevent pool deadlocks). |
| SEC-10 | P1 High | Crypto / Secrets | OTP HMAC/AES reused `JWT_SECRET`. | **FIXED** | Added `OTP_SECRET` in `config.go` (validated distinct from `JWT_SECRET` in production when set). |
| SEC-11 | P1 High | Android Storage | `TokenCrypto` fell back to storing raw plaintext tokens on any exception and accepted unprefixed plaintext in `decrypt`. | **FIXED** | Restricted fallback to Robolectric test harness with explicit `test-plain:` prefix; real Android devices fail closed on encrypt error and reject unprefixed plaintext. |
| SEC-12 | P1 High | Database RLS | Existing RLS policies lacked `FORCE ROW LEVEL SECURITY` and `WITH CHECK` clauses. | **FIXED (SQL ready, live test BLOCKED)** | Added `FORCE ROW LEVEL SECURITY` + `WITH CHECK` policies in migration `006`. |
| SEC-13 | P1 High | Android UX/Auth | Security Settings toggles for PIN/biometric did not enforce app lock gating. | **PARTIAL** | Added clear Uzbek warning notice below the toggles that lock gating is not yet active; full hardware `BiometricPrompt` + PIN lock gate remains a follow-up task. |
| SEC-14 | P1 High | Admin / Deployment | `docker-compose.yml` omitted `DEVSMS_*`, `GOOGLE_*`, `OTP_SECRET`, and `TRUSTED_PROXY_CIDRS` env vars. | **FIXED** | Replaced obsolete `SMS_PROVIDER`/`SMS_API_KEY` with current env vars. |
| SEC-15 | P2 Medium | Release Config | Backend `OTP_SECRET` is optional when unset in dev/test; production deployment must enforce non-empty `OTP_SECRET` and run DB under non-superuser role (`puldaftar_app`). | **OPEN (OPS)** | Documented in `REMAINING_BLOCKERS.md` and `backend/.env.example`. |
