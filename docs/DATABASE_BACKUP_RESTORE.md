# Database Backup & Restore — PulDaftar 2.0

## Automated Daily Backup
```bash
pg_dump --format=custom --no-owner --no-privileges "$DATABASE_URL" > "puldaftar_$(date +%F).dump"
```
Store encrypted backups off-site with retention policy (daily 30d, monthly 12m).

## Safe Restore Verification (Staging First)
```bash
pg_restore --clean --if-exists --no-owner --no-privileges -d "$STAGING_DATABASE_URL" puldaftar_YYYY-MM-DD.dump
```
After restore, verify row counts across `users`, `wallets`, `financial_transactions`, `sales`, `purchases`, `sync_operations`, and `audit_logs`.

## Migration Policy
- Never run destructive migrations (`DROP TABLE`, `TRUNCATE`, `fallbackToDestructiveMigration`).
- Android Room upgrades use explicit additive migrations (`MIGRATION_1_2`, `MIGRATION_2_3`).
