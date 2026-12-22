-- PulDaftar 2.0 Migration 006: Security Hardening, Rotation History, Account Lockout, Invites & Forced RLS
-- Strictly additive & idempotent — preserves all existing user data and migrations 001..005.

-- 1. User verification & account lockout metadata
ALTER TABLE users
    ADD COLUMN IF NOT EXISTS phone_verified BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS email_verified BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS failed_login_attempts INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS locked_until TIMESTAMPTZ;

-- 2. Full refresh token rotation history (detects replay of ANY previously rotated token)
CREATE TABLE IF NOT EXISTS refresh_token_history (
    id          TEXT PRIMARY KEY DEFAULT gen_random_uuid()::TEXT,
    session_id  TEXT NOT NULL REFERENCES user_sessions(id) ON DELETE CASCADE,
    token_hash  TEXT NOT NULL UNIQUE,
    rotated_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_refresh_token_history_session
    ON refresh_token_history(session_id);

-- 3. Server-side employee invitations (hashed token, role/branch binding, expiry)
CREATE TABLE IF NOT EXISTS employee_invites (
    id          TEXT PRIMARY KEY DEFAULT gen_random_uuid()::TEXT,
    business_id TEXT NOT NULL REFERENCES businesses(id) ON DELETE CASCADE,
    branch_id   TEXT REFERENCES branches(id) ON DELETE SET NULL,
    role_id     TEXT NOT NULL REFERENCES roles(id) ON DELETE RESTRICT,
    invited_by  TEXT NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    phone       TEXT,
    email       TEXT,
    token_hash  TEXT NOT NULL UNIQUE,
    status      TEXT NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'ACCEPTED', 'REVOKED', 'EXPIRED')),
    expires_at  TIMESTAMPTZ NOT NULL,
    accepted_by TEXT REFERENCES users(id) ON DELETE SET NULL,
    accepted_at TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_employee_invites_business_status
    ON employee_invites(business_id, status);

-- 4. Strengthen Row-Level Security with FORCE + WITH CHECK on personal & identity tables.
-- Note: Backend must run under a non-superuser role (e.g. puldaftar_app) and set
-- `SET LOCAL app.current_user_id = '<uuid>'` for database-enforced tenant isolation.
-- Policies stay permissive when `app.current_user_id` is unset only during trusted maintenance
-- is NOT allowed — missing setting denies row access by default (`current_setting(..., true)`).

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_tables WHERE schemaname = 'public' AND tablename = 'personal_budgets') THEN
        ALTER TABLE personal_budgets ENABLE ROW LEVEL SECURITY;
        ALTER TABLE personal_budgets FORCE ROW LEVEL SECURITY;
        DROP POLICY IF EXISTS p_personal_budgets_owner ON personal_budgets;
        CREATE POLICY p_personal_budgets_owner ON personal_budgets
            USING (owner_id = NULLIF(current_setting('app.current_user_id', true), ''))
            WITH CHECK (owner_id = NULLIF(current_setting('app.current_user_id', true), ''));
    END IF;

    IF EXISTS (SELECT 1 FROM pg_tables WHERE schemaname = 'public' AND tablename = 'savings_goals') THEN
        ALTER TABLE savings_goals ENABLE ROW LEVEL SECURITY;
        ALTER TABLE savings_goals FORCE ROW LEVEL SECURITY;
        DROP POLICY IF EXISTS p_savings_goals_owner ON savings_goals;
        CREATE POLICY p_savings_goals_owner ON savings_goals
            USING (owner_id = NULLIF(current_setting('app.current_user_id', true), ''))
            WITH CHECK (owner_id = NULLIF(current_setting('app.current_user_id', true), ''));
    END IF;

    IF EXISTS (SELECT 1 FROM pg_tables WHERE schemaname = 'public' AND tablename = 'savings_contributions') THEN
        ALTER TABLE savings_contributions ENABLE ROW LEVEL SECURITY;
        ALTER TABLE savings_contributions FORCE ROW LEVEL SECURITY;
        DROP POLICY IF EXISTS p_savings_contributions_owner ON savings_contributions;
        CREATE POLICY p_savings_contributions_owner ON savings_contributions
            USING (owner_id = NULLIF(current_setting('app.current_user_id', true), ''))
            WITH CHECK (owner_id = NULLIF(current_setting('app.current_user_id', true), ''));
    END IF;

    IF EXISTS (SELECT 1 FROM pg_tables WHERE schemaname = 'public' AND tablename = 'user_identities') THEN
        ALTER TABLE user_identities ENABLE ROW LEVEL SECURITY;
        ALTER TABLE user_identities FORCE ROW LEVEL SECURITY;
        DROP POLICY IF EXISTS p_user_identities_owner ON user_identities;
        CREATE POLICY p_user_identities_owner ON user_identities
            USING (user_id = NULLIF(current_setting('app.current_user_id', true), ''))
            WITH CHECK (user_id = NULLIF(current_setting('app.current_user_id', true), ''));
    END IF;
END $$;

-- 5. Database integrity constraint for new TRANSFER transactions (NOT VALID preserves legacy rows)
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'chk_tx_transfer_target_wallet'
    ) THEN
        ALTER TABLE financial_transactions
            ADD CONSTRAINT chk_tx_transfer_target_wallet
            CHECK (
                (tx_type = 'TRANSFER' AND target_wallet_id IS NOT NULL AND target_wallet_id <> wallet_id)
                OR (tx_type <> 'TRANSFER' AND target_wallet_id IS NULL)
            ) NOT VALID;
    END IF;
END $$;

-- 6. Mark existing phone-only or Google-linked identities accurately without destroying data
UPDATE users u
SET email_verified = TRUE
WHERE EXISTS (
    SELECT 1 FROM user_identities ui
    WHERE ui.user_id = u.id AND ui.provider = 'GOOGLE' AND ui.email_verified = TRUE
);
