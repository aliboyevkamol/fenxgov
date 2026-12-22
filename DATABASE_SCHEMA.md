# PulDaftar 2.0 — Database Schema (v2)

## Monetary Precision Policy
- Android Room: `Long` (exact integer UZS minor units, zero `Float`/`Double`).
- PostgreSQL: `NUMERIC(20,0)` (exact integer UZS).

## Android Room v2 (`PulDaftarDatabase`, safe `MIGRATION_1_2`)
### Extended v1 tables
- `businesses`: added `operatingMode`, `posEnabled`, `inventoryEnabled`, `servicesEnabled`, `debtsEnabled`, `employeesEnabled`, `isActive`
- `wallets`: added `description`, `isArchived`
- `roles`: added `description`, `branchScope`, `dataVisibility`, `approvalLimit`, `isActive`
- `employees`: added `employeeCode`, `assignedBranchIds`

### New v2 tables
- `personal_budgets` (`ownerId`, `name`, `categoryName`, `limitAmount`, `periodMonth`)
- `savings_goals` (`ownerId`, `name`, `targetAmount`, `targetDate`, `status`, `notes`)
- `savings_contributions` (`goalId`, `ownerId`, `walletId`, `type`, `amount`, `note`)
- `recurring_transactions` (`ownerId`, `scope`, `walletId`, `type`, `category`, `amount`, `frequency`, `nextRunAt`, `isActive`)
- `custom_categories` (`ownerId`, `scope`, `businessId`, `type`, `name`)
- `service_items` (`businessId`, `name`, `category`, `price`, `durationMinutes`, `description`, `isActive`)

## PostgreSQL Migrations
- `/backend/migrations/001_initial_schema.sql`: Core users, businesses, branches, wallets, transactions, products, batches, sales, purchases, debts, RBAC, sync queue, audit logs.
- `/backend/migrations/002_personal_modes_roles.sql`: Business operating modes, module flags, enhanced RBAC metadata, `personal_budgets`, `savings_goals`, `savings_contributions`, `recurring_transactions`, `custom_categories`, `service_items`.
