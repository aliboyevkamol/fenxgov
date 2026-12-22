# PulDaftar 2.0 — Feature Functionality Matrix

Status values reflect **what was actually verified**: `VERIFIED_LOCAL` (automated local test passed), `CODE_HARDENED_UNVERIFIED` (implemented/fixed in Go/SQL/Next.js without live runtime here), `PARTIAL`, or `BLOCKED_EXTERNAL`.

| Feature | Android | Backend (Go) | Database | Verification Status |
| --- | --- | --- | --- | --- |
| Offline-first local wallets & transactions (integer UZS) | Yes | N/A | Room v4 | **VERIFIED_LOCAL** |
| Personal budgets, savings goals & recurring tx | Yes (local Room) | Partial schema | Room v4 + SQL 002 | **PARTIAL** (not yet synced) |
| Business POS, FEFO stock batches, sales, refunds | Yes | Sync appliers hardened | Room v4 + SQL 001/006 | **VERIFIED_LOCAL** (Android); **CODE_HARDENED_UNVERIFIED** (Go/PG) |
| Purchases, contacts, debts & repayments | Yes | Sync appliers hardened | Room v4 + SQL 001/006 | **VERIFIED_LOCAL** (Android); **CODE_HARDENED_UNVERIFIED** (Go/PG) |
| Services catalog & service orders | Yes | Sync appliers hardened | Room v4 + SQL 003/006 | **CODE_HARDENED_UNVERIFIED** (Go/PG) |
| P&L report (accurate gross loss, no clamping) | Yes | Fixed (`GetBusinessPnL`) | SQL | **VERIFIED_LOCAL** (Android); **CODE_HARDENED_UNVERIFIED** (Go/PG) |
| Email + Password Auth & active session revocation | Yes | Hardened (`phone = NULL`, lockout, DB check) | SQL 006 | **CODE_HARDENED_UNVERIFIED** (Go/PG) |
| Refresh token rotation & replay revocation | Yes (`TokenRefreshAuthenticator`) | Fixed (history + committed revoke) | SQL 006 | **CODE_HARDENED_UNVERIFIED** (Go/PG) |
| DevSMS Universal OTP (register/login/reset/confirm) | Yes | Hardened (`OTP_SECRET`, user-bound confirm, no email-digit bug) | SQL 005/006 | **BLOCKED_EXTERNAL** (no live `DEVSMS_API_TOKEN`) |
| Google Sign-In (RS256 JWKS verification) | Client wired; missing `google-services.json` | Implemented | SQL 004/006 | **BLOCKED_EXTERNAL** (no `GOOGLE_CLIENT_IDS` / `google-services.json`) |
| RBAC & branch isolation | UI + local checks | Fail-closed `AuthorizeWithBranch` + `ChangesSince` filtering | SQL 001/002/006 | **CODE_HARDENED_UNVERIFIED** (Go/PG) |
| Offline-first push/pull sync engine | Yes (no echo loop) | Hardened (locks, strict CREATE/UPDATE, FK checks) | Room v4 + SQL 003/006 | **VERIFIED_LOCAL** (Android mock/pull tests); **BLOCKED_EXTERNAL** (real 2-device PG) |
| Employee invites & acceptance | Local UI only | DB table ready (`employee_invites`) | SQL 006 | **PARTIAL** (API handlers pending) |
| PIN & Biometric app lock | Toggle + honest notice | N/A | DataStore | **PARTIAL** (lock gate pending) |
| Secure session token storage (`TokenCrypto`) | Fail-closed on device | N/A | Keystore AES-GCM | **VERIFIED_LOCAL** (Robolectric) |
| Platform Admin Panel | N/A | Separate admin JWT + privacy boundary | SQL 003 | **BLOCKED_EXTERNAL** (`admin/node_modules` & PG absent) |
