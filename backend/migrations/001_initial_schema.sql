CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- Identity
CREATE TABLE IF NOT EXISTS users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    full_name VARCHAR(120) NOT NULL,
    phone VARCHAR(32) UNIQUE,
    email VARCHAR(160) UNIQUE,
    password_hash TEXT NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS refresh_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash TEXT NOT NULL UNIQUE,
    device_name VARCHAR(120),
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS otp_challenges (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    target VARCHAR(160) NOT NULL,
    purpose VARCHAR(24) NOT NULL,
    code_hash TEXT NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    max_attempts INT NOT NULL DEFAULT 5,
    expires_at TIMESTAMPTZ NOT NULL,
    verified_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Businesses & RBAC
CREATE TABLE IF NOT EXISTS businesses (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_id UUID NOT NULL REFERENCES users(id),
    name VARCHAR(160) NOT NULL,
    business_type VARCHAR(80),
    legal_name VARCHAR(180),
    phone VARCHAR(32),
    email VARCHAR(160),
    address TEXT,
    currency CHAR(3) NOT NULL DEFAULT 'UZS',
    time_zone VARCHAR(64) NOT NULL DEFAULT 'Asia/Tashkent',
    status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS branches (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID NOT NULL REFERENCES businesses(id) ON DELETE CASCADE,
    name VARCHAR(140) NOT NULL,
    address TEXT,
    phone VARCHAR(32),
    is_main BOOLEAN NOT NULL DEFAULT FALSE,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS roles (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID NOT NULL REFERENCES businesses(id) ON DELETE CASCADE,
    role_key VARCHAR(40) NOT NULL,
    name VARCHAR(80) NOT NULL,
    is_system BOOLEAN NOT NULL DEFAULT FALSE,
    UNIQUE(business_id, role_key)
);

CREATE TABLE IF NOT EXISTS permissions (
    code VARCHAR(80) PRIMARY KEY,
    description TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS role_permissions (
    role_id UUID NOT NULL REFERENCES roles(id) ON DELETE CASCADE,
    permission_code VARCHAR(80) NOT NULL REFERENCES permissions(code) ON DELETE CASCADE,
    PRIMARY KEY (role_id, permission_code)
);

CREATE TABLE IF NOT EXISTS business_memberships (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID NOT NULL REFERENCES businesses(id) ON DELETE CASCADE,
    branch_id UUID REFERENCES branches(id),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role_id UUID NOT NULL REFERENCES roles(id),
    status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE(business_id, user_id)
);

-- Financial Ledger (NUMERIC(20,0) for UZS minor units — ZERO floating point)
CREATE TABLE IF NOT EXISTS wallets (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    scope VARCHAR(16) NOT NULL CHECK (scope IN ('PERSONAL', 'BUSINESS')),
    owner_id UUID NOT NULL REFERENCES users(id),
    business_id UUID REFERENCES businesses(id),
    branch_id UUID REFERENCES branches(id),
    name VARCHAR(100) NOT NULL,
    wallet_type VARCHAR(24) NOT NULL,
    currency CHAR(3) NOT NULL DEFAULT 'UZS',
    opening_balance NUMERIC(20, 0) NOT NULL DEFAULT 0,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS financial_transactions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    idempotency_key VARCHAR(120) NOT NULL UNIQUE,
    scope VARCHAR(16) NOT NULL,
    business_id UUID REFERENCES businesses(id),
    branch_id UUID REFERENCES branches(id),
    wallet_id UUID NOT NULL REFERENCES wallets(id),
    target_wallet_id UUID REFERENCES wallets(id),
    tx_type VARCHAR(24) NOT NULL CHECK (tx_type IN ('INCOME', 'EXPENSE', 'TRANSFER', 'ADJUSTMENT', 'REFUND', 'OPENING_BALANCE')),
    category VARCHAR(80) NOT NULL,
    amount NUMERIC(20, 0) NOT NULL CHECK (amount > 0),
    currency CHAR(3) NOT NULL DEFAULT 'UZS',
    description TEXT,
    ref_type VARCHAR(40),
    ref_id UUID,
    status VARCHAR(20) NOT NULL DEFAULT 'COMPLETED',
    created_by UUID REFERENCES users(id),
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_tx_biz_date ON financial_transactions(business_id, occurred_at DESC);
CREATE INDEX IF NOT EXISTS idx_tx_wallet ON financial_transactions(wallet_id);

-- Products & FEFO Inventory
CREATE TABLE IF NOT EXISTS products (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID NOT NULL REFERENCES businesses(id) ON DELETE CASCADE,
    name VARCHAR(180) NOT NULL,
    sku VARCHAR(80),
    barcode VARCHAR(80),
    category VARCHAR(80) NOT NULL DEFAULT 'Umumiy',
    description TEXT,
    purchase_price NUMERIC(20, 0) NOT NULL DEFAULT 0,
    selling_price NUMERIC(20, 0) NOT NULL DEFAULT 0,
    unit VARCHAR(24) NOT NULL DEFAULT 'dona',
    min_stock NUMERIC(18, 3) NOT NULL DEFAULT 5,
    track_expiry BOOLEAN NOT NULL DEFAULT FALSE,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_products_barcode ON products(business_id, barcode);

CREATE TABLE IF NOT EXISTS stock_batches (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID NOT NULL REFERENCES businesses(id),
    branch_id UUID NOT NULL REFERENCES branches(id),
    product_id UUID NOT NULL REFERENCES products(id),
    batch_code VARCHAR(80) NOT NULL,
    qty_initial NUMERIC(18, 3) NOT NULL CHECK (qty_initial > 0),
    qty_remaining NUMERIC(18, 3) NOT NULL CHECK (qty_remaining >= 0),
    purchase_cost NUMERIC(20, 0) NOT NULL DEFAULT 0,
    expiry_date DATE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_batches_fefo ON stock_batches(product_id, branch_id, expiry_date ASC NULLS LAST);

CREATE TABLE IF NOT EXISTS stock_movements (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    idempotency_key VARCHAR(120) NOT NULL UNIQUE,
    business_id UUID NOT NULL REFERENCES businesses(id),
    branch_id UUID NOT NULL REFERENCES branches(id),
    product_id UUID NOT NULL REFERENCES products(id),
    batch_id UUID REFERENCES stock_batches(id),
    movement_type VARCHAR(24) NOT NULL,
    quantity NUMERIC(18, 3) NOT NULL CHECK (quantity > 0),
    unit_cost NUMERIC(20, 0) NOT NULL DEFAULT 0,
    ref_type VARCHAR(40),
    ref_id UUID,
    note TEXT,
    created_by UUID REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Sales & Purchases
CREATE TABLE IF NOT EXISTS sales (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    idempotency_key VARCHAR(120) NOT NULL UNIQUE,
    receipt_no VARCHAR(40) NOT NULL,
    business_id UUID NOT NULL REFERENCES businesses(id),
    branch_id UUID NOT NULL REFERENCES branches(id),
    cashier_id UUID REFERENCES users(id),
    subtotal NUMERIC(20, 0) NOT NULL,
    discount_amount NUMERIC(20, 0) NOT NULL DEFAULT 0,
    tax_amount NUMERIC(20, 0) NOT NULL DEFAULT 0,
    total_amount NUMERIC(20, 0) NOT NULL,
    paid_amount NUMERIC(20, 0) NOT NULL,
    remaining_debt NUMERIC(20, 0) NOT NULL DEFAULT 0,
    payment_method VARCHAR(24) NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'COMPLETED',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS sale_items (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    sale_id UUID NOT NULL REFERENCES sales(id) ON DELETE CASCADE,
    product_id UUID NOT NULL REFERENCES products(id),
    quantity NUMERIC(18, 3) NOT NULL CHECK (quantity > 0),
    unit_price NUMERIC(20, 0) NOT NULL,
    purchase_cost NUMERIC(20, 0) NOT NULL DEFAULT 0,
    line_total NUMERIC(20, 0) NOT NULL
);

CREATE TABLE IF NOT EXISTS contacts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID NOT NULL REFERENCES businesses(id) ON DELETE CASCADE,
    contact_type VARCHAR(16) NOT NULL CHECK (contact_type IN ('CUSTOMER', 'SUPPLIER')),
    name VARCHAR(140) NOT NULL,
    phone VARCHAR(32),
    email VARCHAR(160),
    address TEXT,
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS debts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID NOT NULL REFERENCES businesses(id),
    branch_id UUID NOT NULL REFERENCES branches(id),
    party_id UUID REFERENCES contacts(id),
    party_name VARCHAR(140) NOT NULL,
    debt_type VARCHAR(16) NOT NULL CHECK (debt_type IN ('RECEIVABLE', 'PAYABLE')),
    original_amount NUMERIC(20, 0) NOT NULL CHECK (original_amount > 0),
    due_date DATE NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS debt_repayments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    idempotency_key VARCHAR(120) NOT NULL UNIQUE,
    debt_id UUID NOT NULL REFERENCES debts(id),
    amount NUMERIC(20, 0) NOT NULL CHECK (amount > 0),
    payment_method VARCHAR(24) NOT NULL,
    paid_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by UUID REFERENCES users(id)
);

-- Immutable Audit Log
CREATE TABLE IF NOT EXISTS audit_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID,
    actor_id UUID,
    action VARCHAR(80) NOT NULL,
    entity_type VARCHAR(60) NOT NULL,
    entity_id VARCHAR(80) NOT NULL,
    summary TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
