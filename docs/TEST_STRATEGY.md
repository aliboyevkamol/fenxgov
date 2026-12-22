# PulDaftar 2.0 — Test Strategy

## Executable in Current Container
- **Android JVM Unit Tests**: `./gradlew :app:testDebugUnitTest`
  - `PulDaftarFinancialRulesTest` (overflow-safe math, wallets, budgets, savings, recurring intervals/pause, FEFO, debts, RBAC least-privilege, normalization, data isolation)
  - `PulDaftarDatabaseTest` (Robolectric SDK 36 Room v3 persistence, `MIGRATION_1_2` & `MIGRATION_2_3`, partial sync ACK, idempotent sale/purchase/refund/debt-repayment, oversell rejection)
  - `PulDaftarViewModelTest` (Scenarios A–F state/repository E2E verification on in-memory Room)
- **Android Debug Compile**: `compile_applet`
- **Node/Admin Static Verification**: Check JS/TS syntax & JSON validity (`node`).

## Authored for External CI / Local Dev (Unavailable Runtimes in Container)
- **Go Backend Tests** (`go test ./...`): unit + integration tests in `backend/internal/auth/auth_test.go`, `backend/internal/sync/sync_test.go`, `backend/internal/http/router_test.go` (`go` binary not installed in container).
- **PostgreSQL Migrations** (`psql`): `001_initial_schema.sql`, `002_personal_modes_roles.sql`, `003_sessions_sync_admin_services.sql` (`psql` / `docker` not installed in container).
- **Admin Next.js Build** (`npm run build` inside `admin/`): requires network registry install or offline cache (`node_modules` not preinstalled in `admin/`).
