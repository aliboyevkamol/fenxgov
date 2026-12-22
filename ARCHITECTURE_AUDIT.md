# PulDaftar 2.0 — ARCHITECTURE AUDIT (Phase 0)

## 1. Data Ownership & Isolation Findings
1. **Cross-User / Cross-Business Leakage Risk (`MainViewModel.kt`)**:
   - Currently `AppUiState` exposes unfiltered DAO lists (`allWallets`, `allTransactions`, `products`, `sales`, `debts`, `employees`).
   - **Impact**: Logging into a second local user or creating a second business would mix balances, transactions, debts, and reports.
   - **Fix**: Filter every `PERSONAL` collection strictly by `ownerId == currentUser?.id && scope == "PERSONAL"`. Filter every `BUSINESS` collection strictly by `businessId == activeBusiness?.id && scope == "BUSINESS"`. Enforce `branchId` scoping when viewing branch-restricted resources.
2. **Wallet Archive & Edit (`Entities.kt`, `PulDaftarDao.kt`)**:
   - `WalletEntity` has `isActive: Boolean` but no edit/archive repository methods or UI filtering of archived wallets from active pickers.
3. **Database Migration Readiness (`PulDaftarDatabase.kt`)**:
   - Current schema version is `1`. Upgrading to `version = 2` requires an explicit `MIGRATION_1_2` SQL migration using `ALTER TABLE ... ADD COLUMN ... DEFAULT ...` and `CREATE TABLE IF NOT EXISTS ...` so zero local user records are lost.
4. **Savings Goals Accounting Model**:
   - Adding money to a savings goal creates a `TRANSFER`-type movement (or explicit goal contribution linked to a wallet) so total user money is NEVER fabricated or double-counted in income/expense reports.
   - Goal balance = `SUM(DEPOSIT) - SUM(WITHDRAW)` derived from `savings_contributions` ledger entries (never drifting cached totals).
5. **Recurring Transactions Duplicate Prevention**:
   - Every generated execution uses deterministic `idempotencyKey = "rec_${rule.id}_${periodBucketKey}"` with a UNIQUE index on `financial_transactions.idempotencyKey`. Offline retries or multiple app launches in the same period cannot create duplicate transactions.
6. **Modular Business Navigation (`PulDaftarApp.kt`)**:
   - Business bottom navigation must dynamically reflect `activeBusiness.posEnabled` and `activeBusiness.inventoryEnabled` (e.g., Simple Accounting hides POS & Inventory tabs and keeps Dashboard, Operations, Reports, More).

## 2. Backend & Database Alignment
- Android Room (`Long` integer UZS minor units) and PostgreSQL (`NUMERIC(20, 0)`) enforce zero binary floating-point arithmetic.
- Backend migrations live in `/backend/migrations/001_initial_schema.sql` and new `/backend/migrations/002_personal_modes_roles.sql`.
