# PulDaftar 2.0 — Ma’lumotlar Bazasi Migratsiyalari

## Backend PostgreSQL Migratsiyalari (`/backend/migrations/`)

Barcha migratsiyalar **orqaga mos (backward-compatible)**, qo‘shuvchi (additive) va takroriy ishga tushirishga xavfsiz (`IF NOT EXISTS`):

| Fayl | Mazmuni |
|---|---|
| `001_initial_schema.sql` | Foydalanuvchilar, `otp_challenges`, bizneslar, filiallar, hamyonlar, tranzaksiyalar, mahsulotlar, partiyalar, savdolar, xaridlar, kontaktlar, qarzlar |
| `002_rls_and_indexes.sql` | Row-Level Security (RLS) siyosatlari va asosiy indekslar |
| `003_sessions_sync_admin_services.sql` | `user_sessions`, `admin_sessions`, `platform_admins`, `sync_operations`, `sync_conflicts`, xizmatlar |
| `004_google_identities_and_sync_fixes.sql` | `user_identities`, `users.has_password`, `refresh_family_id`, `previous_token_hash`, sync constraint tuzatishlari |
| `005_devsms_otp_challenges.sql` | `otp_challenges` jadvaliga DevSMS Universal OTP ustunlari: `phone`, `template_type`, `provider`, `provider_message_id`, `idempotency_key` (unique partial index), `device_id`, `ip_address`, `sent_at`, `consumed_at`, `invalidated_at`, `last_error` hamda cooldown/rate-limit indekslari |

> `005_devsms_otp_challenges.sql` eski `target` va `verified_at` ustunlarini saqlab qoladi va raqamli telefonlarni avtomatik backfill qiladi.

## Android Room Sxema Versiyasi

- Joriy versiya: **`4`** (`MIGRATION_3_4` qo‘llab-quvvatlanadi).
- Yangi Room jadval o‘zgarishi talab qilinmadi: incremental pull kursori (`lastSyncSeq`, `lastSyncUserId`) DataStore `SessionPreferences` da saqlanadi; ziddiyatlar mavjud `sync_conflicts` jadvalida saqlanadi.

## Holat

- SQL migratsiya fayli yozilgan: `COMPLETE`
- Real PostgreSQL da ishga tushirish testi: `BLOCKED` (konteynerda `psql` / Docker mavjud emas)
