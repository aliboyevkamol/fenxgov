-- PulDaftar 2.0 Migration 003: Sessions, Service Orders, Sync Engine, Platform Admins, Purchases, and Defense-in-Depth RLS
-- Safe/idempotent additive migration — zero destructive DDL.

-- 1. Purchases & Purchase Items (completing server ledger schema)
CREATE TABLE IF NOT EXISTS purchases (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    idempotency_key VARCHAR(120) NOT NULL UNIQUE,
    business_id UUID NOT NULL REFERENCES businesses(id) ON DELETE RESTRICT,
    branch_id UUID NOT NULL REFERENCES branches(id) ON DELETE RESTRICT,
    supplier_id UUID REFERENCES contacts(id),
    supplier_name VARCHAR(160) NOT NULL,
    subtotal NUMERIC(20,0) NOT NULL CHECK (subtotal >= 0),
    discount_amount NUMERIC(20,0) NOT NULL DEFAULT 0 CHECK (discount_amount >= 0),
    total_amount NUMERIC(20,0) NOT NULL CHECK (total_amount >= 0),
    paid_amount NUMERIC(20,0) NOT NULL DEFAULT 0 CHECK (paid_amount >= 0),
    payable_amount NUMERIC(20,0) NOT NULL DEFAULT 0 CHECK (payable_amount >= 0),
    status VARCHAR(24) NOT NULL DEFAULT 'PAID' CHECK (status IN ('PAID', 'PARTIAL', 'UNPAID', 'VOIDED')),
    notes TEXT NOT NULL DEFAULT '',
    created_by UUID REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS purchase_items (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    purchase_id UUID NOT NULL REFERENCES purchases(id) ON DELETE CASCADE,
    product_id UUID NOT NULL REFERENCES products(id),
    product_name VARCHAR(180) NOT NULL,
    quantity NUMERIC(18,3) NOT NULL CHECK (quantity > 0),
    unit_cost NUMERIC(20,0) NOT NULL CHECK (unit_cost >= 0),
    expiry_date DATE,
    line_total NUMERIC(20,0) NOT NULL CHECK (line_total >= 0)
);

-- 2. Service Orders (Mode 3: SERVICE_BUSINESS)
CREATE TABLE IF NOT EXISTS service_orders (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    idempotency_key VARCHAR(120) NOT NULL UNIQUE,
    business_id UUID NOT NULL REFERENCES businesses(id) ON DELETE RESTRICT,
    branch_id UUID NOT NULL REFERENCES branches(id) ON DELETE RESTRICT,
    service_id UUID REFERENCES service_items(id),
    service_name VARCHAR(180) NOT NULL,
    customer_id UUID REFERENCES contacts(id),
    customer_name VARCHAR(160) NOT NULL,
    total_amount NUMERIC(20,0) NOT NULL CHECK (total_amount >= 0),
    paid_amount NUMERIC(20,0) NOT NULL DEFAULT 0 CHECK (paid_amount >= 0),
    status VARCHAR(24) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED')),
    notes TEXT NOT NULL DEFAULT '',
    created_by UUID REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    completed_at TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS idx_service_orders_business ON service_orders(business_id, created_at DESC);

-- 3. Multi-device User Sessions & Refresh Token Rotation Family
CREATE TABLE IF NOT EXISTS user_sessions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    refresh_token_hash TEXT NOT NULL UNIQUE,
    device_name VARCHAR(120) NOT NULL DEFAULT 'Android',
    ip_address VARCHAR(64) NOT NULL DEFAULT '',
    user_agent TEXT NOT NULL DEFAULT '',
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_used_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_user_sessions_user ON user_sessions(user_id, revoked_at);

-- 4. Platform Administrators (strictly separate from normal business owners)
CREATE TABLE IF NOT EXISTS platform_admins (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email VARCHAR(160) NOT NULL UNIQUE,
    full_name VARCHAR(120) NOT NULL,
    password_hash TEXT NOT NULL,
    role VARCHAR(32) NOT NULL DEFAULT 'PLATFORM_ADMIN' CHECK (role IN ('PLATFORM_ADMIN', 'SUPPORT_AUDITOR')),
    status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'SUSPENDED')),
    last_login_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS admin_sessions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    admin_id UUID NOT NULL REFERENCES platform_admins(id) ON DELETE CASCADE,
    token_hash TEXT NOT NULL UNIQUE,
    ip_address VARCHAR(64) NOT NULL DEFAULT '',
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 5. Sync Operations Outbox Ingestion & Conflict Preservation
CREATE TABLE IF NOT EXISTS sync_operations (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    seq BIGSERIAL UNIQUE,
    idempotency_key VARCHAR(160) NOT NULL UNIQUE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    business_id UUID REFERENCES businesses(id) ON DELETE CASCADE,
    scope VARCHAR(16) NOT NULL CHECK (scope IN ('PERSONAL', 'BUSINESS')),
    entity_type VARCHAR(60) NOT NULL,
    entity_id VARCHAR(120) NOT NULL,
    operation VARCHAR(24) NOT NULL CHECK (operation IN ('CREATE', 'UPDATE', 'DELETE', 'VOID')),
    client_version BIGINT NOT NULL DEFAULT 1,
    payload_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    status VARCHAR(24) NOT NULL DEFAULT 'ACCEPTED' CHECK (status IN ('ACCEPTED', 'CONFLICT', 'REJECTED')),
    server_message TEXT NOT NULL DEFAULT '',
    processed_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_sync_ops_user_seq ON sync_operations(user_id, seq);
CREATE INDEX IF NOT EXISTS idx_sync_ops_business_seq ON sync_operations(business_id, seq);

CREATE TABLE IF NOT EXISTS sync_conflicts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    idempotency_key VARCHAR(160) NOT NULL,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    business_id UUID REFERENCES businesses(id) ON DELETE CASCADE,
    entity_type VARCHAR(60) NOT NULL,
    entity_id VARCHAR(120) NOT NULL,
    client_payload JSONB NOT NULL,
    server_payload JSONB NOT NULL,
    resolution_status VARCHAR(24) NOT NULL DEFAULT 'OPEN' CHECK (resolution_status IN ('OPEN', 'KEEP_SERVER', 'KEEP_CLIENT', 'MERGED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    resolved_at TIMESTAMPTZ
);

-- 6. Audit Log Enrichment (actor type, IP metadata, correlation ID)
ALTER TABLE audit_logs
    ADD COLUMN IF NOT EXISTS actor_type VARCHAR(24) NOT NULL DEFAULT 'USER',
    ADD COLUMN IF NOT EXISTS ip_address VARCHAR(64) NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS request_id VARCHAR(80) NOT NULL DEFAULT '';
CREATE INDEX IF NOT EXISTS idx_audit_logs_created ON audit_logs(created_at DESC);
CREATE INDEX IF NOT EXISTS idx_audit_logs_business ON audit_logs(business_id, created_at DESC);

-- 7. Seed Canonical Permission Catalog
INSERT INTO permissions (code, description) VALUES
    ('dashboard.view', 'View business dashboard'),
    ('dashboard.summary', 'View financial summary KPIs'),
    ('dashboard.activity', 'View business activity feed'),
    ('sales.view', 'View sales and receipts'),
    ('sales.create', 'Create POS sales'),
    ('sales.edit', 'Edit allowed sales'),
    ('sales.cancel', 'Cancel sales'),
    ('sales.refund', 'Refund completed sales'),
    ('sales.receipt', 'View and share receipts'),
    ('sales.discount', 'Apply discounts'),
    ('products.view', 'View product catalog'),
    ('products.create', 'Create products'),
    ('products.edit', 'Edit products'),
    ('products.archive', 'Archive products'),
    ('inventory.view', 'View inventory batches'),
    ('inventory.stock_in', 'Stock in batches'),
    ('inventory.stock_out', 'Stock out FEFO'),
    ('inventory.adjust', 'Adjust inventory'),
    ('inventory.expiry', 'Manage expiring stock'),
    ('purchases.view', 'View purchases'),
    ('purchases.create', 'Create purchases'),
    ('purchases.pay', 'Pay suppliers'),
    ('finance.income_view', 'View income'),
    ('finance.expense_view', 'View expenses'),
    ('finance.income_create', 'Create income'),
    ('expenses.create', 'Create expenses'),
    ('finance.transfer', 'Transfer between business wallets'),
    ('finance.wallets_view', 'View business wallets'),
    ('finance.wallets_manage', 'Manage business wallets'),
    ('customers.view', 'View customers'),
    ('customers.manage', 'Manage customers'),
    ('suppliers.view', 'View suppliers'),
    ('suppliers.manage', 'Manage suppliers'),
    ('debts.view', 'View debts'),
    ('debts.create', 'Create debts'),
    ('debts.repay', 'Record debt repayments'),
    ('employees.view', 'View employees'),
    ('employees.invite', 'Invite employees'),
    ('employees.edit', 'Manage employees'),
    ('roles.view', 'View roles'),
    ('roles.manage', 'Create and edit roles'),
    ('branches.view', 'View branches'),
    ('branches.manage', 'Manage branches'),
    ('branches.switch', 'Switch branches'),
    ('reports.view', 'View reports'),
    ('reports.pnl', 'View P&L report'),
    ('reports.export', 'Export CSV reports'),
    ('settings.manage', 'Manage business settings'),
    ('audit.view', 'View audit logs')
ON CONFLICT (code) DO NOTHING;

-- 8. Defense-in-Depth Row Level Security (optional extra layer; application MUST still enforce authorization!)
ALTER TABLE personal_budgets ENABLE ROW LEVEL SECURITY;
ALTER TABLE savings_goals ENABLE ROW LEVEL SECURITY;
ALTER TABLE savings_contributions ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS personal_budgets_owner_isolation ON personal_budgets;
CREATE POLICY personal_budgets_owner_isolation ON personal_budgets
    USING (owner_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid);

DROP POLICY IF EXISTS savings_goals_owner_isolation ON savings_goals;
CREATE POLICY savings_goals_owner_isolation ON savings_goals
    USING (owner_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid);

DROP POLICY IF EXISTS savings_contributions_owner_isolation ON savings_contributions;
CREATE POLICY savings_contributions_owner_isolation ON savings_contributions
    USING (owner_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid);
