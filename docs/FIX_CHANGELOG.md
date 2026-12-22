# PulDaftar 2.0 — Fix Changelog

## 2026-12-22 — Master Security Hardening & Production Readiness Audit

### Backend (Go)
- **`backend/internal/config/config.go`**: Added `OTPSecret` (must be >= 32 chars and distinct from `JWT_SECRET` in production when provided) and `TrustedProxyCIDRs` CIDR/IP validation.
- **`backend/internal/config/config_test.go`**: Added unit tests for `OTP_SECRET` separation/length and `TRUSTED_PROXY_CIDRS`.
- **`backend/internal/middleware/middleware.go`**: Replaced blind `X-Forwarded-For` trust in `ClientIP` with right-to-left hop validation scoped to `SetTrustedProxies(...)`.
- **`backend/internal/middleware/middleware_test.go`** *(new)*: Added unit tests for untrusted peer spoofing, trusted hop chain, and invalid `X-Forwarded-For` fallback.
- **`backend/internal/auth/service.go`**:
  - Email `Register` forces `phone = NULL` and rejects phone-only signup without OTP.
  - `Login` enforces per-account lockout (5 failed attempts → 15 min lock).
  - `Refresh` records prior hashes in `refresh_token_history`, detects replay across history + `previous_token_hash`, and **commits** family revocation + audit log before returning `ErrInvalidToken`.
  - Added `VerifyActiveUserSession`.
  - Checked SQL error on `AdminLogin` `last_login_at` update.
- **`backend/internal/auth/otp.go`**: Added `otpSecret()`, rejected email/non-phone contacts in SMS OTP `ResetPassword`, added `ConfirmActionWithOTPForUser`, and set `phone_verified = TRUE` on OTP registration.
- **`backend/internal/http/router.go`**: Applied `SetTrustedProxies`, enforced `VerifyActiveUserSession` in `requireUser`, and bound `handleOTPConfirm` strictly to `claims.Subject`.
- **`backend/internal/business/service.go`**: Hardened `AuthorizeWithBranch` (fail-closed on omitted `branchId` for restricted employees + branch ownership check), checked `role_permissions` SQL error in `CreateRole`, added missing `fmt` import.
- **`backend/internal/finance/service.go`**: Enforced `TRANSFER` `targetWalletId` rules and non-archived wallet ownership in `RecordPersonalTransaction`; removed negative gross profit clamping in `GetBusinessPnL`.
- **`backend/internal/sync/service.go`**: Added per-entity `pg_advisory_xact_lock`, rejected equal-version overwrites on non-`CREATE` operations as `CONFLICT`, and added RBAC/branch/`OWN_RECORDS` filtering in `ChangesSince` (buffering rows before auth queries).
- **`backend/internal/sync/appliers.go`**: Added `requireBusinessBranch`, `requireBusinessEntity`, and `verifyWalletOwnership` (personal + business); enforced `TRANSFER` invariants; separated strict `CREATE` vs `UPDATE` (blocking `VOIDED` resurrection and validating/updating transaction `amount`); checked `RowsAffected()` on all deletes/voids.

### Database & Infrastructure
- **`backend/migrations/006_security_rls_and_integrity.sql`** *(new)*: Additive, idempotent migration adding `phone_verified`, `email_verified`, `failed_login_attempts`, `locked_until`, `refresh_token_history`, `employee_invites`, `FORCE ROW LEVEL SECURITY` + `WITH CHECK` policies, and `NOT VALID` `chk_tx_transfer_target_wallet` constraint.
- **`backend/.env.example`**: Documented `OTP_SECRET` and `TRUSTED_PROXY_CIDRS`.
- **`docker-compose.yml`**: Replaced obsolete `SMS_PROVIDER`/`SMS_API_KEY` with `OTP_SECRET`, `TRUSTED_PROXY_CIDRS`, `DEVSMS_*`, `GOOGLE_CLIENT_IDS`, and `GOOGLE_JWKS_URL`.

### Android (Kotlin / Compose)
- **`app/src/main/java/com/example/core/common/SecurityUtils.kt`**: Fixed API 24–25 crash by adding `PBKDF2WithHmacSHA1` fallback (`v1sha1:`, 180k iterations) below API 26 while preserving SHA-256 hashes on API 26+.
- **`app/src/main/java/com/example/core/common/TokenCrypto.kt`**: Restricted plaintext fallback strictly to Robolectric test harness (`test-plain:`); real devices fail closed on encryption failure and reject unprefixed plaintext.
- **`app/src/main/java/com/example/feature/reports/ReportsSettingsScreens.kt`**: Added honest Uzbek notice below PIN/Biometric switches that app-lock gating is not yet enforced.
- **`app/src/test/java/com/example/PulDaftarSecurityTest.kt`** *(new)*: Added 3 Robolectric tests covering `SecurityUtils` SHA-256/SHA-1 fallback and `TokenCrypto` fail-closed behavior.

### Deliverables Added in `docs/`
- `FULL_REPOSITORY_AUDIT.md`, `SECURITY_FINDINGS.md`, `ANDROID_AUDIT.md`, `BACKEND_AUDIT.md`, `DATABASE_AUDIT.md`, `ADMIN_AUDIT.md`, `FEATURE_FUNCTIONALITY_MATRIX.md`, `TEST_COVERAGE_REPORT.md`, `PRODUCTION_READINESS_REPORT.md`, `REMAINING_BLOCKERS.md`, `FIX_CHANGELOG.md`.

## 2026-12-22 — Final Production Hardening Pass

### Backend & Database
- **`backend/migrations/007_rls_google_lookup_and_indexes.sql`** *(new)*: Additive, idempotent migration adding `SECURITY DEFINER` function `lookup_google_identity_owner(TEXT)` (locked `search_path = public, pg_temp`, `REVOKE ALL FROM PUBLIC`, granted to `puldaftar_app` if present), lowercase `google` `email_verified` backfill, and indexes for branch-filtered P&L and invite expiration.
- **`backend/internal/config/config.go` & `config_test.go`**: Production now fails closed when `OTP_SECRET` is empty; unit test updated with distinct `OTPSecret` and negative empty-secret assertion.
- **`backend/cmd/api/main.go`**: Fails closed (`os.Exit(1)`) in production if `BootstrapAdmin` returns an error.
- **`backend/internal/middleware/middleware.go`**: Wrapped `http.ResponseWriter` in `Logger` to record HTTP `status` without logging headers/bodies/secrets.
- **`backend/internal/auth/service.go`**: `GoogleAuth` and `LinkGoogle` now use `lookup_google_identity_owner($1)` and call `database.SetRLSUser(ctx, tx, userID)` before mutating `user_identities`, fixing compatibility with `FORCE ROW LEVEL SECURITY`. `GoogleAuth` also records `email_verified` on new user insert.
- **`backend/internal/business/service.go` & `backend/internal/http/router.go`**: Added server-side `CreateInvite`, `AcceptInvite`, and `RevokeInvite` (32-byte `crypto/rand` token, SHA-256 `token_hash` only in DB, 7-day expiry, `employees.invite` RBAC, recipient phone/email match check, atomic `WithTx` + audit log) wired to `POST /api/v1/businesses/{businessId}/invites`, `DELETE /api/v1/businesses/{businessId}/invites/{id}`, and `POST /api/v1/invites/accept`.
- **`backend/internal/finance/service.go` & `backend/internal/http/router.go`**: Added optional `branchId` query param to `GetBusinessPnL` enforced via `AuthorizeWithBranch`.

### Android (Kotlin / Compose)
- **`app/src/main/java/com/example/core/database/Entities.kt` & `PulDaftarDatabase.kt`**: Added `ownerUserId` + index to `SyncQueueEntity`, bumped Room schema `4 → 5`, and registered non-destructive `MIGRATION_4_5`.
- **`app/src/main/java/com/example/core/database/PulDaftarDao.kt` & `app/src/main/java/com/example/core/domain/PulDaftarRepository.kt`**: Scoped `getPendingSyncItems(ownerUserId, limit)`, `enqueueSync`, `attemptServerSync`, and `resolveSyncConflict` to the active authenticated `userId`.
- **`app/src/main/res/xml/data_extraction_rules.xml`**: Removed template `TODO` comment and explicitly excluded all domains from `<cloud-backup>` and `<device-transfer>`.
- **`app/src/main/java/com/example/feature/reports/ReportsSettingsScreens.kt`**: Migrated 5 deprecated Material icons to `Icons.AutoMirrored.Outlined.*` and cleaned up unnecessary safe call warning.
- **`app/src/test/java/com/example/PulDaftarSecurityTest.kt`**: Added 2 Robolectric tests for `sync_queue` `ownerUserId` isolation and non-destructive `MIGRATION_4_5`.

### Admin Panel (Next.js)
- **`admin/next.config.mjs`**: Added `Content-Security-Policy` response header.
- **`admin/app/page.tsx`**: Added explicit Uzbek session-expired message when a `401` clears the admin session.
