-- PulDaftar 2.0 Migration 008: Personal Finance Sync Versioning & Forced RLS
-- Strictly additive & idempotent — preserves all existing user data and migrations 001..007.

-- 1. Add version & updated_at columns needed for conflict-safe offline-first personal finance sync.
ALTER TABLE personal_budgets
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 1;

ALTER TABLE savings_goals
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 1;

ALTER TABLE recurring_transactions
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

ALTER TABLE custom_categories
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

-- 2. Enforce FORCE ROW LEVEL SECURITY on recurring_transactions & custom_categories
-- (matching personal_budgets, savings_goals, savings_contributions from migration 006).
-- Uses owner_id::text so policies stay type-safe for UUID owner_id columns.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_tables WHERE schemaname = 'public' AND tablename = 'recurring_transactions') THEN
        ALTER TABLE recurring_transactions ENABLE ROW LEVEL SECURITY;
        ALTER TABLE recurring_transactions FORCE ROW LEVEL SECURITY;
        DROP POLICY IF EXISTS p_recurring_transactions_owner ON recurring_transactions;
        CREATE POLICY p_recurring_transactions_owner ON recurring_transactions
            USING (owner_id::text = NULLIF(current_setting('app.current_user_id', true), ''))
            WITH CHECK (owner_id::text = NULLIF(current_setting('app.current_user_id', true), ''));
    END IF;

    IF EXISTS (SELECT 1 FROM pg_tables WHERE schemaname = 'public' AND tablename = 'custom_categories') THEN
        ALTER TABLE custom_categories ENABLE ROW LEVEL SECURITY;
        ALTER TABLE custom_categories FORCE ROW LEVEL SECURITY;
        DROP POLICY IF EXISTS p_custom_categories_owner ON custom_categories;
        CREATE POLICY p_custom_categories_owner ON custom_categories
            USING (owner_id::text = NULLIF(current_setting('app.current_user_id', true), ''))
            WITH CHECK (owner_id::text = NULLIF(current_setting('app.current_user_id', true), ''));
    END IF;
END $$;

-- 3. Helpful additive index for recurring rule updates & sync lookups.
CREATE INDEX IF NOT EXISTS idx_personal_budgets_owner_active
    ON personal_budgets(owner_id, is_active);

CREATE INDEX IF NOT EXISTS idx_savings_goals_owner_status
    ON savings_goals(owner_id, status);
