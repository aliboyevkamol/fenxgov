# PulDaftar 2.0 — PRODUCT AUDIT (Phase 0)

## 1. Existing Implementation Verification
Inspected source files under `/app/src/main/java/com/example/`, `/backend/`, and `/admin/`.

| Area | Actual Status in Codebase | Gap / Risk | File Reference |
|---|---|---|---|
| Personal Finance Entry | Forced behind Business registration on signup; `activeMode` defaults to `"BUSINESS"` | Ordinary users cannot enter Personal Finance directly without creating a business | `SessionPreferences.kt`, `PulDaftarRepository.kt` (`registerUser`), `PulDaftarApp.kt` |
| Personal Budgets | Missing | No entity, DAO, ViewModel logic, or UI | Not present |
| Savings Goals | Missing | No entity, DAO, ViewModel logic, or UI | Not present |
| Recurring Transactions | Missing | No entity, schedule generator, or idempotent duplicate guard | Not present |
| Custom Categories | Hardcoded lists in `AddTransactionScreen` | Users cannot add/manage custom income or expense categories | `PersonalFinanceScreens.kt` |
| Personal Wallet Edit/Archive | Add & Transfer only | Missing edit/archive flows and soft-deactivation | `PersonalFinanceScreens.kt`, `PulDaftarDao.kt` |
| Personal Period Filters | All-time totals only on dashboard | Missing Today / Yesterday / Week / Month / Previous Month / Custom period selection | `MainViewModel.kt`, `PersonalFinanceScreens.kt` |
| Business Operating Modes | Single retail-only layout | No Simple Accounting vs. Retail/POS vs. Service Business mode selection | `Entities.kt` (`BusinessEntity`), `PulDaftarApp.kt` |
| Multi-Business Creation & Switching | DB supports table, no UI to add/switch businesses | Users cannot manage multiple isolated businesses | `TeamBranchesScreens.kt`, `MainViewModel.kt` |
| Roles & Permissions UX | Shows raw keys (`sales.create`, `debts.repay`) | Cryptic for Uzbek users; missing descriptions, groups, select-all, search, branch scope, and preview | `TeamBranchesScreens.kt` (`RoleEditScreen`), `SecurityUtils.kt` |
| Offline Sync Truthfulness | `flushSyncQueue()` marks items `SYNCED` locally without server ACK | Violates financial sync integrity rule (false positive sync) | `PulDaftarRepository.kt` (`flushSyncQueue`) |
| Backend Sync Endpoint | Returns all submitted keys as accepted without DB persistence | Must never claim persistence without committing to PostgreSQL | `backend/cmd/api/main.go` |
| Admin Panel | Static placeholder cards | Not yet connected to authenticated admin API endpoints | `admin/app/page.tsx` |

## 2. Feature Dependency Map
- **Auth** -> creates `UserEntity` + `PERSONAL` default wallets ONLY (zero business dependency).
- **Personal Finance** -> depends only on `UserEntity.id` (`scope = "PERSONAL"`).
  - `WalletEntity` -> `TransactionEntity` (linked transfers exclude income/expense) -> `BudgetEntity`, `SavingsGoalEntity`, `RecurringTransactionEntity`, Personal Reports.
- **Business Management (Optional)** -> explicitly activated by user via `CreateBusiness`.
  - `BusinessEntity` (`operatingMode` + module flags) -> `BranchEntity`, `RoleEntity`, `EmployeeEntity`, `WalletEntity(scope=BUSINESS)`, `TransactionEntity(scope=BUSINESS)`, `ContactEntity`, `DebtEntity`.
  - Retail/POS module adds: `ProductEntity`, `StockBatchEntity` (FEFO), `StockMovementEntity`, `SaleEntity`, `PurchaseEntity`.
  - Service module adds: `ServiceItemEntity` and service orders recorded into `TransactionEntity` / `SaleEntity`.
