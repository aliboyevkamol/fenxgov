# PulDaftar 2.0 — Database Migrations

## PostgreSQL Migrations (`backend/migrations/`)

- `001`–`003`: Preserved untouched (no destructive edits).
- `004_google_identities_and_sync_fixes.sql`:
  - Creates `user_identities` table with `UNIQUE(provider, provider_subject)`, `UNIQUE(user_id, provider)`, and Row-Level Security (RLS) enabled.
  - Adds `refresh_family_id` and `previous_token_hash` (+ indexes) to `user_sessions`.
  - Adds `has_password` flag to `users` (supports Google-only accounts safely).
  - Adds missing sync/ledger columns and `version BIGINT DEFAULT 1` / `updated_at` across `wallets`, `financial_transactions`, `businesses`, `branches`, `products`, `stock_batches`, `sales`, `purchases`, `contacts`, `debts`, `service_items`, `service_orders`, and `business_memberships`.
  - Adds `reason`, `resolved_by`, and lookup indexes to `sync_conflicts`.
  - Seeds `services.*` and `sync.push` permissions and grants them to the `OWNER` role.

### Verification Status
- `psql` is not installed in this build container. Execute migrations against a real PostgreSQL 16+ database in staging/CI before production cutover:
  ```bash
  for f in backend/migrations/*.sql; do psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f "$f"; done
  ```

## Android Room Migrations (`PulDaftarDatabase.kt`)

- Current version: `4`
- `MIGRATION_3_4` (non-destructive):
  - `users`: adds `isServerLinked`, `hasPassword`, `authProvider`.
  - `sync_queue`: adds `scope`, `businessId`, `entityVersion`, `payloadJson`, `updatedAt`, plus indexes.
  - `sync_conflicts`: adds `clientPayloadJson`, `serverPayloadJson`.
- Verified with Robolectric JVM test (`PulDaftarSyncAndAuthTest.migration3To4_addsColumnsWithoutDroppingRows`) confirming existing rows remain intact and new columns receive safe defaults.
