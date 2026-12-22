# PulDaftar 2.0 — SECURITY AUDIT (Phase 0)

## Findings & Remediations

| Severity | Finding | Location | Remediation |
|---|---|---|---|
| **HIGH** | Raw OTP code returned and shown directly in UI regardless of build type | `PulDaftarRepository.kt` (`createOtpChallenge`), `AuthScreens.kt` (`OtpVerificationScreen`) | Gate dev OTP preview strictly on `BuildConfig.DEBUG` and show clear message that SMS provider must be configured for production delivery |
| **HIGH** | Sync endpoint & Android queue claimed `SYNCED` without real server validation or DB persistence | `backend/cmd/api/main.go`, `PulDaftarRepository.kt` (`flushSyncQueue`) | Make Android sync honesty-first: mark items `PENDING` until real server ACK, expose `UNAVAILABLE`/`ERROR` status when backend unreachable; rewrite Go `/api/v1/sync/batch` to verify context, validate payloads, and explicitly report persistence status |
| **HIGH** | Lack of `ownerId` / `businessId` scoping in Android repository reads & `AppUiState` | `MainViewModel.kt`, `PulDaftarRepository.kt` | Enforce strict `ownerId` isolation for Personal records and `businessId` isolation for Business records across all computed totals and lists |
| **MEDIUM** | New custom roles lacked explicit minimal permission default & branch scope boundary | `TeamBranchesScreens.kt`, `Entities.kt` | Start custom roles with empty/minimal permissions, add `branchScope` and `dataVisibility` fields, and enforce permission checks on sensitive actions |
| **MEDIUM** | Client-supplied identity headers cannot be trusted on backend | `backend/cmd/api/main.go` | Document & implement JWT Bearer token parsing boundary deriving `user_id` from verified session rather than request body |
| **LOW** | Admin panel lacks authentication gate and audit trail API wiring | `admin/app/page.tsx` | Upgrade admin interface to enforce explicit login state, separate platform admin context, and zero exposure of customer private personal finance data |

## Verified Good Practices Preserved
- Salted `PBKDF2WithHmacSHA256` (120,000 iterations) with constant-time comparison (`MessageDigest.isEqual`) in `SecurityUtils.kt`.
- Zero `Float` / `Double` arithmetic for financial amounts across Room and PostgreSQL schemas.
- Immutable audit log table and soft-void transaction reversal (never hard-deleting completed ledger records).
- Unique `idempotencyKey` constraints on transactions, stock movements, sales, purchases, and debt repayments.
