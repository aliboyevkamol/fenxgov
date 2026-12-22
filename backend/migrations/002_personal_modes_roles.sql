-- PulDaftar 2.0 Migration 002 (FIXED UUID Foreign Keys)
-- Independent Personal Finance, Business Operating Modes, Services, and Enhanced RBAC.
-- All monetary columns use NUMERIC(20,0) (exact integer UZS, zero floating-point drift).
-- Safe/idempotent: never drops existing tables or deletes user data.

-- 1. Business Operating Modes & Module Flags
ALTER TABLE businesses
    ADD COLUMN IF NOT EXISTS operating_mode VARCHAR(32) NOT NULL DEFAULT 'RETAIL_POS',
    ADD COLUMN IF NOT EXISTS pos_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS inventory_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS services_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS debts_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS employees_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS is_active BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

-- 2. Wallet Description & Archive Support
ALTER TABLE wallets
    ADD COLUMN IF NOT EXISTS description TEXT NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS is_archived BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

-- 3. Enhanced Roles (Friendly Description, Branch Scope, Data Visibility, Approval Limit)
ALTER TABLE roles
    ADD COLUMN IF NOT EXISTS description TEXT NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS branch_scope VARCHAR(24) NOT NULL DEFAULT 'SINGLE',
    ADD COLUMN IF NOT EXISTS data_visibility VARCHAR(24) NOT NULL DEFAULT 'OWN_RECORDS',
    ADD COLUMN IF NOT EXISTS approval_limit NUMERIC(20,0) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS is_active BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

-- 4. Membership Employee Metadata
ALTER TABLE business_memberships
    ADD COLUMN IF NOT EXISTS full_name VARCHAR(120) NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS phone VARCHAR(32) NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS email VARCHAR(160) NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS employee_code VARCHAR(64) NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS invite_code VARCHAR(32) NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS assigned_branch_ids UUID[] NOT NULL DEFAULT '{}';

-- 5. Personal Finance Budgets (strictly user-owned, never exposed to platform admins)
CREATE TABLE IF NOT EXISTS personal_budgets (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    name VARCHAR(160) NOT NULL,
    category_name VARCHAR(120),
    limit_amount NUMERIC(20,0) NOT NULL CHECK (limit_amount > 0),
    period_month CHAR(7) NOT NULL, -- YYYY-MM
    currency CHAR(3) NOT NULL DEFAULT 'UZS',
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (owner_id, name, period_month)
);
CREATE INDEX IF NOT EXISTS idx_personal_budgets_owner ON personal_budgets(owner_id, period_month);

-- 6. Savings Goals & Ledger-Linked Contributions
CREATE TABLE IF NOT EXISTS savings_goals (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    name VARCHAR(160) NOT NULL,
    target_amount NUMERIC(20,0) NOT NULL CHECK (target_amount > 0),
    target_date TIMESTAMPTZ,
    currency CHAR(3) NOT NULL DEFAULT 'UZS',
    status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'COMPLETED', 'ARCHIVED')),
    notes TEXT NOT NULL DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_savings_goals_owner ON savings_goals(owner_id);

CREATE TABLE IF NOT EXISTS savings_contributions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    idempotency_key VARCHAR(120) NOT NULL UNIQUE,
    goal_id UUID NOT NULL REFERENCES savings_goals(id) ON DELETE RESTRICT,
    owner_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    wallet_id UUID NOT NULL REFERENCES wallets(id) ON DELETE RESTRICT,
    contribution_type VARCHAR(16) NOT NULL CHECK (contribution_type IN ('DEPOSIT', 'WITHDRAW')),
    amount NUMERIC(20,0) NOT NULL CHECK (amount > 0),
    note TEXT NOT NULL DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_savings_contrib_goal ON savings_contributions(goal_id);
CREATE INDEX IF NOT EXISTS idx_savings_contrib_owner ON savings_contributions(owner_id);

-- 7. Recurring Transactions (Idempotency-keyed per rule + period, pause/resume & custom interval)
CREATE TABLE IF NOT EXISTS recurring_transactions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    scope VARCHAR(16) NOT NULL DEFAULT 'PERSONAL' CHECK (scope IN ('PERSONAL', 'BUSINESS')),
    business_id UUID REFERENCES businesses(id) ON DELETE CASCADE,
    wallet_id UUID NOT NULL REFERENCES wallets(id) ON DELETE RESTRICT,
    tx_type VARCHAR(16) NOT NULL CHECK (tx_type IN ('INCOME', 'EXPENSE')),
    category VARCHAR(120) NOT NULL,
    amount NUMERIC(20,0) NOT NULL CHECK (amount > 0),
    description TEXT NOT NULL DEFAULT '',
    frequency VARCHAR(16) NOT NULL CHECK (frequency IN ('DAILY', 'WEEKLY', 'MONTHLY', 'YEARLY', 'CUSTOM')),
    interval_days INT NOT NULL DEFAULT 30 CHECK (interval_days > 0),
    next_run_at TIMESTAMPTZ NOT NULL,
    last_run_period_key VARCHAR(40),
    is_paused BOOLEAN NOT NULL DEFAULT FALSE,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_recurring_owner_due ON recurring_transactions(owner_id, is_active, is_paused, next_run_at);

-- 8. Custom Personal / Business Categories
CREATE TABLE IF NOT EXISTS custom_categories (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    scope VARCHAR(16) NOT NULL CHECK (scope IN ('PERSONAL', 'BUSINESS')),
    business_id UUID REFERENCES businesses(id) ON DELETE CASCADE,
    category_type VARCHAR(16) NOT NULL CHECK (category_type IN ('INCOME', 'EXPENSE')),
    name VARCHAR(120) NOT NULL,
    icon_key VARCHAR(40) NOT NULL DEFAULT 'category',
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_custom_categories_owner ON custom_categories(owner_id, scope);

-- 9. Service Catalog (for SERVICE_BUSINESS operating mode)
CREATE TABLE IF NOT EXISTS service_items (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID NOT NULL REFERENCES businesses(id) ON DELETE CASCADE,
    name VARCHAR(160) NOT NULL,
    category VARCHAR(120) NOT NULL DEFAULT 'Umumiy',
    price NUMERIC(20,0) NOT NULL CHECK (price >= 0),
    duration_minutes INT NOT NULL DEFAULT 30 CHECK (duration_minutes > 0),
    description TEXT NOT NULL DEFAULT '',
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_service_items_business ON service_items(business_id);
