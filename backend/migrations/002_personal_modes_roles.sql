-- PulDaftar 2.0 Migration 002: Independent Personal Finance, Business Modes, Services, and Enhanced RBAC
-- All monetary columns use NUMERIC(20,0) (exact integer UZS, zero floating-point drift).

-- 1. Business Operating Modes & Module Flags
ALTER TABLE businesses
    ADD COLUMN IF NOT EXISTS operating_mode VARCHAR(32) NOT NULL DEFAULT 'RETAIL_POS',
    ADD COLUMN IF NOT EXISTS pos_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS inventory_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS services_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS debts_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS employees_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS is_active BOOLEAN NOT NULL DEFAULT TRUE;

-- 2. Wallet Description & Archive Support
ALTER TABLE wallets
    ADD COLUMN IF NOT EXISTS description TEXT NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS is_archived BOOLEAN NOT NULL DEFAULT FALSE;

-- 3. Enhanced Roles (Friendly Description, Branch Scope, Data Visibility, Approval Limit)
ALTER TABLE roles
    ADD COLUMN IF NOT EXISTS description TEXT NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS branch_scope VARCHAR(24) NOT NULL DEFAULT 'SINGLE',
    ADD COLUMN IF NOT EXISTS data_visibility VARCHAR(24) NOT NULL DEFAULT 'OWN_RECORDS',
    ADD COLUMN IF NOT EXISTS approval_limit NUMERIC(20,0) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS is_active BOOLEAN NOT NULL DEFAULT TRUE;

-- 4. Employee Code & Multi-Branch Scope
ALTER TABLE employees
    ADD COLUMN IF NOT EXISTS employee_code VARCHAR(64) NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS assigned_branch_ids TEXT NOT NULL DEFAULT '';

-- 5. Personal Finance Budgets (strictly user-owned, never visible to platform admins)
CREATE TABLE IF NOT EXISTS personal_budgets (
    id VARCHAR(64) PRIMARY KEY,
    owner_id VARCHAR(64) NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    name VARCHAR(160) NOT NULL,
    category_name VARCHAR(120),
    limit_amount NUMERIC(20,0) NOT NULL CHECK (limit_amount > 0),
    period_month CHAR(7) NOT NULL, -- YYYY-MM
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (owner_id, name, period_month)
);
CREATE INDEX IF NOT EXISTS idx_personal_budgets_owner ON personal_budgets(owner_id, period_month);

-- 6. Savings Goals & Ledger-Linked Contributions
CREATE TABLE IF NOT EXISTS savings_goals (
    id VARCHAR(64) PRIMARY KEY,
    owner_id VARCHAR(64) NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    name VARCHAR(160) NOT NULL,
    target_amount NUMERIC(20,0) NOT NULL CHECK (target_amount > 0),
    target_date TIMESTAMPTZ,
    notes TEXT NOT NULL DEFAULT '',
    is_archived BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS savings_contributions (
    id VARCHAR(64) PRIMARY KEY,
    goal_id VARCHAR(64) NOT NULL REFERENCES savings_goals(id) ON DELETE RESTRICT,
    owner_id VARCHAR(64) NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    wallet_id VARCHAR(64) NOT NULL REFERENCES wallets(id) ON DELETE RESTRICT,
    type VARCHAR(16) NOT NULL CHECK (type IN ('DEPOSIT', 'WITHDRAW')),
    amount NUMERIC(20,0) NOT NULL CHECK (amount > 0),
    note TEXT NOT NULL DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_savings_contrib_goal ON savings_contributions(goal_id);

-- 7. Recurring Transactions (Idempotency-keyed per rule + period)
CREATE TABLE IF NOT EXISTS recurring_transactions (
    id VARCHAR(64) PRIMARY KEY,
    owner_id VARCHAR(64) NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    scope VARCHAR(16) NOT NULL DEFAULT 'PERSONAL' CHECK (scope IN ('PERSONAL', 'BUSINESS')),
    wallet_id VARCHAR(64) NOT NULL REFERENCES wallets(id) ON DELETE RESTRICT,
    type VARCHAR(16) NOT NULL CHECK (type IN ('INCOME', 'EXPENSE')),
    category VARCHAR(120) NOT NULL,
    amount NUMERIC(20,0) NOT NULL CHECK (amount > 0),
    description TEXT NOT NULL DEFAULT '',
    frequency VARCHAR(16) NOT NULL CHECK (frequency IN ('DAILY', 'WEEKLY', 'MONTHLY', 'YEARLY')),
    next_run_at TIMESTAMPTZ NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 8. Custom Personal / Business Categories
CREATE TABLE IF NOT EXISTS custom_categories (
    id VARCHAR(64) PRIMARY KEY,
    owner_id VARCHAR(64) NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    scope VARCHAR(16) NOT NULL CHECK (scope IN ('PERSONAL', 'BUSINESS')),
    business_id VARCHAR(64) REFERENCES businesses(id) ON DELETE CASCADE,
    type VARCHAR(16) NOT NULL CHECK (type IN ('INCOME', 'EXPENSE')),
    name VARCHAR(120) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 9. Service Catalog (for SERVICE_BUSINESS operating mode)
CREATE TABLE IF NOT EXISTS service_items (
    id VARCHAR(64) PRIMARY KEY,
    business_id VARCHAR(64) NOT NULL REFERENCES businesses(id) ON DELETE CASCADE,
    name VARCHAR(160) NOT NULL,
    category VARCHAR(120) NOT NULL DEFAULT 'Umumiy',
    price NUMERIC(20,0) NOT NULL CHECK (price >= 0),
    duration_minutes INT NOT NULL DEFAULT 30,
    description TEXT NOT NULL DEFAULT '',
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_service_items_business ON service_items(business_id);
