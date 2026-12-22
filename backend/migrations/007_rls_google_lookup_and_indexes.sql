-- PulDaftar 2.0 Migration 007: SECURITY DEFINER Google Identity Lookup, Indexes & Backfill
-- Strictly additive & idempotent — preserves all existing user data and migrations 001..006.

-- 1. Minimal SECURITY DEFINER helper so pre-auth GoogleAuth and cross-account LinkGoogle
-- conflict detection work safely under FORCE ROW LEVEL SECURITY on user_identities.
CREATE OR REPLACE FUNCTION lookup_google_identity_owner(p_subject TEXT)
RETURNS TABLE (
    user_id   TEXT,
    full_name TEXT,
    email     TEXT,
    status    TEXT
)
LANGUAGE sql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
    SELECT u.id::TEXT, u.full_name, COALESCE(u.email, ''), u.status
    FROM user_identities ui
    JOIN users u ON u.id = ui.user_id
    WHERE LOWER(ui.provider) = 'google' AND ui.provider_subject = p_subject
    LIMIT 1;
$$;

REVOKE ALL ON FUNCTION lookup_google_identity_owner(TEXT) FROM PUBLIC;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'puldaftar_app') THEN
        GRANT EXECUTE ON FUNCTION lookup_google_identity_owner(TEXT) TO puldaftar_app;
    END IF;
END $$;

-- 2. Backfill email_verified for lowercase 'google' provider rows (additive, preserves data).
UPDATE users u
SET email_verified = TRUE
WHERE u.email_verified = FALSE
  AND EXISTS (
      SELECT 1 FROM user_identities ui
      WHERE ui.user_id = u.id AND LOWER(ui.provider) = 'google' AND ui.email_verified = TRUE
  );

-- 3. Helpful additive indexes for branch-filtered P&L and invite expiration cleanup.
CREATE INDEX IF NOT EXISTS idx_ft_business_branch_status_type
    ON financial_transactions(business_id, branch_id, status, tx_type)
    WHERE scope = 'BUSINESS';

CREATE INDEX IF NOT EXISTS idx_sales_business_branch_status
    ON sales(business_id, branch_id, status);

CREATE INDEX IF NOT EXISTS idx_employee_invites_status_expires
    ON employee_invites(status, expires_at);
