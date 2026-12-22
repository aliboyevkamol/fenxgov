# Incident Response Runbook — PulDaftar 2.0

## Severity Levels
- **SEV-1**: Ledger imbalance, unauthorized cross-tenant access, leaked `JWT_SECRET` or DB credentials, full API outage.
- **SEV-2**: Elevated sync conflict rate, SMS/OTP outage, single-endpoint errors.
- **SEV-3**: Minor UI bug, non-critical reporting latency.

## Immediate Playbook — Suspected Secret Leak
1. Rotate `JWT_SECRET` immediately (invalidates all active access tokens).
2. Revoke active sessions in PostgreSQL:
   - `UPDATE user_sessions SET revoked_at = NOW() WHERE revoked_at IS NULL;`
   - `UPDATE admin_sessions SET revoked_at = NOW() WHERE revoked_at IS NULL;`
3. Rotate database password & external SMS API key.
4. Inspect `audit_logs` for anomalous actions and IP addresses.

## Sync Conflict Spike
1. Query `SELECT COUNT(*) FROM sync_conflicts WHERE resolution_status = 'OPEN';`.
2. Inspect client vs server payloads safely; never overwrite committed financial history silently.
