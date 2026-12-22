-- PulDaftar 2.0 — Migration 005: DevSMS Universal OTP hardening for otp_challenges
-- Strictly additive & idempotent. Preserves existing target/verified_at columns for backward compatibility.

ALTER TABLE otp_challenges
    ADD COLUMN IF NOT EXISTS phone VARCHAR(20),
    ADD COLUMN IF NOT EXISTS template_type SMALLINT,
    ADD COLUMN IF NOT EXISTS provider VARCHAR(32) NOT NULL DEFAULT 'devsms',
    ADD COLUMN IF NOT EXISTS provider_message_id VARCHAR(120),
    ADD COLUMN IF NOT EXISTS idempotency_key VARCHAR(80),
    ADD COLUMN IF NOT EXISTS device_id VARCHAR(120),
    ADD COLUMN IF NOT EXISTS ip_address VARCHAR(64),
    ADD COLUMN IF NOT EXISTS sent_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS consumed_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS invalidated_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS last_error TEXT,
    ADD COLUMN IF NOT EXISTS pending_code_enc TEXT;

-- Backfill phone digits from legacy target rows when missing
UPDATE otp_challenges
SET phone = REGEXP_REPLACE(target, '[^0-9]', '', 'g')
WHERE phone IS NULL AND target IS NOT NULL AND target ~ '[0-9]{9,15}';

-- Unique partial index to prevent duplicate provider dispatch per idempotency key
CREATE UNIQUE INDEX IF NOT EXISTS uq_otp_challenges_idempotency_key
    ON otp_challenges (idempotency_key)
    WHERE idempotency_key IS NOT NULL;

-- Fast lookup for active OTP verification, resend cooldown, and per-phone rate limits
CREATE INDEX IF NOT EXISTS idx_otp_challenges_phone_purpose_created
    ON otp_challenges (phone, purpose, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_otp_challenges_target_purpose_created
    ON otp_challenges (target, purpose, created_at DESC);

-- Rate limiting indexes for IP and device windows
CREATE INDEX IF NOT EXISTS idx_otp_challenges_ip_created
    ON otp_challenges (ip_address, created_at DESC)
    WHERE ip_address IS NOT NULL AND ip_address <> '';

CREATE INDEX IF NOT EXISTS idx_otp_challenges_device_created
    ON otp_challenges (device_id, created_at DESC)
    WHERE device_id IS NOT NULL AND device_id <> '';
