-- PulDaftar 2.0 Migration 004: Google Identity Linking, Refresh-Token Reuse Detection,
-- and Real Entity Columns / Optimistic Concurrency Versions for the Sync Engine.
-- Strictly additive & idempotent — never drops tables or deletes existing user data.

-- 1. External Identity Linking (Google OAuth / Sign-In)
CREATE TABLE IF NOT EXISTS user_identities (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    provider VARCHAR(32) NOT NULL CHECK (provider IN ('google')),
    provider_subject VARCHAR(160) NOT NULL,
    email VARCHAR(160),
    email_verified BOOLEAN NOT NULL DEFAULT FALSE,
    display_name VARCHAR(120) NOT NULL DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_used_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (provider, provider_subject),
    UNIQUE (user_id, provider)
);
CREATE INDEX IF NOT EXISTS idx_user_identities_user ON user_identities(user_id);

-- Defense-in-depth RLS on user_identities
ALTER TABLE user_identities ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS user_identities_owner_isolation ON user_identities;
CREATE POLICY user_identities_owner_isolation ON user_identities
    USING (user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid);

-- 2. Refresh-Token Rotation Family & Reuse Detection
ALTER TABLE user_sessions
    ADD COLUMN IF NOT EXISTS refresh_family_id UUID,
    ADD COLUMN IF NOT EXISTS previous_token_hash TEXT;
CREATE INDEX IF NOT EXISTS idx_user_sessions_prev_hash ON user_sessions(previous_token_hash)
    WHERE previous_token_hash IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_user_sessions_family ON user_sessions(refresh_family_id)
    WHERE refresh_family_id IS NOT NULL;

UPDATE user_sessions SET refresh_family_id = id WHERE refresh_family_id IS NULL;

-- 3. Optional Password Flag for Google-Only Accounts (never weakens password verification)
ALTER TABLE users
    ADD COLUMN IF NOT EXISTS has_password BOOLEAN NOT NULL DEFAULT TRUE;

-- 4. Missing Sync/Ledger Columns & Optimistic Concurrency Versions (NUMERIC(20,0) integer UZS)
ALTER TABLE wallets
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 1;

ALTER TABLE financial_transactions
    ADD COLUMN IF NOT EXISTS party_name VARCHAR(160) NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

ALTER TABLE businesses
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 1;

ALTER TABLE branches
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

ALTER TABLE products
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

ALTER TABLE stock_batches
    ADD COLUMN IF NOT EXISTS supplier_name VARCHAR(160) NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS manufacture_date DATE,
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

ALTER TABLE sales
    ADD COLUMN IF NOT EXISTS customer_id UUID REFERENCES contacts(id),
    ADD COLUMN IF NOT EXISTS customer_name VARCHAR(160) NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS notes TEXT NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

ALTER TABLE purchases
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

ALTER TABLE contacts
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

ALTER TABLE debts
    ADD COLUMN IF NOT EXISTS party_type VARCHAR(24) NOT NULL DEFAULT 'CUSTOMER',
    ADD COLUMN IF NOT EXISTS ref_type VARCHAR(40),
    ADD COLUMN IF NOT EXISTS ref_id UUID,
    ADD COLUMN IF NOT EXISTS description TEXT NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS currency CHAR(3) NOT NULL DEFAULT 'UZS',
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

ALTER TABLE service_items
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

ALTER TABLE service_orders
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

ALTER TABLE business_memberships
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

-- 5. Sync Conflicts Enrichment (index for fast admin & user monitoring)
ALTER TABLE sync_conflicts
    ADD COLUMN IF NOT EXISTS reason TEXT NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS resolved_by UUID;
CREATE INDEX IF NOT EXISTS idx_sync_conflicts_status ON sync_conflicts(resolution_status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_sync_conflicts_user ON sync_conflicts(user_id, resolution_status);

-- 6. Additional Canonical Permissions for Services & Sync Management
INSERT INTO permissions (code, description) VALUES
    ('services.view', 'View service catalog and orders'),
    ('services.manage', 'Create and edit service catalog items'),
    ('services.orders_create', 'Create service orders'),
    ('services.orders_complete', 'Complete or cancel service orders'),
    ('sync.push', 'Upload offline mutations for owned/assigned business')
ON CONFLICT (code) DO NOTHING;

-- Grant newly added service/sync permissions to existing OWNER system roles
INSERT INTO role_permissions (role_id, permission_code)
SELECT r.id, p.code
FROM roles r
CROSS JOIN permissions p
WHERE r.role_key = 'OWNER' AND p.code IN (
    'services.view', 'services.manage', 'services.orders_create', 'services.orders_complete', 'sync.push'
)
ON CONFLICT DO NOTHING;
