# PulDaftar 2.0 — RBAC & Security Model

## Core Security Controls

1. **Fail-Closed Business Sync RBAC (`backend/internal/sync/appliers.go` & `business/service.go`)**:
   - `RequiredPermission(scope, entityType, operation)` explicitly maps every supported `BUSINESS` entity/operation to a non-empty permission key (`wallets.manage`, `transactions.create`, `inventory.manage`, `sales.create`, `purchases.create`, `contacts.manage`, `debts.repay`, `services.manage`, `services.orders_create`, `services.orders_complete`, `employees.invite`, `employees.edit`, `branches.manage`, `settings.manage`).
   - Unknown entity types or unsupported operations are rejected (`rejectedKeys`).
   - `AuthorizeWithBranch` verifies active business membership, branch assignment scope, and exact permission key.
   - `CheckApprovalLimit` blocks financial operations above a role's configured approval threshold.

2. **Strict Personal vs Business Privacy Boundary**:
   - Platform admin endpoints (`Overview`, `ListUsers`, `ListBusinesses`, `ListBranches`, `ListSyncConflicts`, `ResolveSyncConflict`, `ListAuditLogs`) **never** return personal wallets, balances, budgets, savings, or personal transactions.
   - `ListSyncConflicts` and `ResolveSyncConflict` filter strictly by `business_id IS NOT NULL`.

3. **Session & Token Hardening**:
   - `VerifyPassword` rejects empty password or empty hash inputs (`false`).
   - Refresh token rotation uses `refresh_family_id` and `previous_token_hash` (migration `004`). Reusing a previously rotated token revokes the entire session family and records `REFRESH_TOKEN_REUSE_DETECTED`.
   - `VerifyActiveAdminSession` fails closed (`err == nil && ok`).
   - Next.js Admin Panel keeps bearer tokens strictly in React memory (never `localStorage` / `sessionStorage`).
   - Android encrypts stored tokens via `TokenCrypto` inside `SessionPreferences` and redacts `Authorization` / `Cookie` headers in OkHttp debug logging.

4. **Google Identity Safety**:
   - RS256 JWKS signature verification with `iss`, `aud`, `exp`, `iat`, `sub`, `email_verified=true`, and optional `nonce` validation.
   - No automatic merging of Google logins into existing password accounts based solely on email match.
   - Unlinking Google is rejected when `has_password = false` so users cannot lock themselves out.
