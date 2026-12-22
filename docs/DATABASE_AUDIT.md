# PulDaftar 2.0 — Database Audit (PostgreSQL)

- **Migrations on disk**: 6 (`001` through `006`)
- **Live PostgreSQL execution**: **BLOCKED (no `psql` or `docker` binary in container)**

## 1. Existing Migrations Preserved

1. `001_initial_schema.sql` — Core users, businesses, branches, wallets, transactions, products, stock, sales, purchases, contacts, debts, roles, permissions.
2. `002_personal_modes_roles.sql` — Personal budgets, savings goals, contributions, operating modes, extended roles.
3. `003_sessions_sync_admin_services.sql` — `user_sessions`, `admin_sessions`, `sync_operations`, `sync_conflicts`, `audit_logs`, service items/orders.
4. `004_google_identities_and_sync_fixes.sql` — `user_identities` and sync metadata columns.
5. `005_devsms_otp_challenges.sql` — `otp_challenges` including nullable `pending_code_enc` for safe ambiguous SMS retry.

## 2. New Additive Migration Added (`006_security_rls_and_integrity.sql`)

Strictly additive and idempotent (preserves all prior data and migrations `001..005`):

- **User verification & lockout columns**: `phone_verified`, `email_verified`, `failed_login_attempts`, `locked_until` on `users`.
- **`refresh_token_history`**: Stores all previously rotated session token hashes (`UNIQUE(token_hash)`) so replaying any older token revokes the entire session family.
- **`employee_invites`**: Schema ready for hashed team invitation tokens with role/branch binding, expiry, and acceptance tracking.
- **Forced Row-Level Security**: Applies `ENABLE ROW LEVEL SECURITY`, `FORCE ROW LEVEL SECURITY`, and explicit `USING` + `WITH CHECK` policies on `personal_budgets`, `savings_goals`, `savings_contributions`, and `user_identities`. Missing `app.current_user_id` denies access by default.
- **Transfer integrity constraint**: Adds `chk_tx_transfer_target_wallet` (`NOT VALID` so legacy rows do not abort migration; validates all new/updated `financial_transactions`).
- **Backfill**: Marks `email_verified = TRUE` for users already having a verified `GOOGLE` row in `user_identities`.

## 3. Required Live DB Verification Steps

1. Run `001..006` sequentially against a clean PostgreSQL 16 database AND against a snapshot containing realistic seed rows.
2. Confirm the API runs under a **non-superuser** database role (e.g. `puldaftar_app`) so `FORCE ROW LEVEL SECURITY` is genuinely enforced rather than bypassed.
3. Verify `SELECT` / `INSERT` / `UPDATE` across two distinct users confirm cross-tenant denial when `app.current_user_id` changes.
4. Validate legacy rows and run `ALTER TABLE financial_transactions VALIDATE CONSTRAINT chk_tx_transfer_target_wallet;`.
5. Configure automated `pg_dump` / WAL backups and test restore into a staging database.
