# PulDaftar 2.0 — Release Checklist

## Completed in Repository
- [x] Personal Finance works independently without mandatory business creation.
- [x] Default post-auth destination is `PERSONAL_HOME`.
- [x] Strict `ownerId` / `businessId` data isolation across wallets, transactions, budgets, savings, and business modules.
- [x] Business operating modes (`SIMPLE_ACCOUNTING`, `RETAIL_POS`, `SERVICE_BUSINESS`) with adaptive navigation & module switches.
- [x] Friendly grouped Uzbek Roles & Permissions UI (no raw dot-notation codes, search, group Select All/Clear, branch scope, data visibility, approval limit, live preview, least-privilege empty default for custom roles).
- [x] Safe Room `MIGRATION_1_2` preserving v1 local records.
- [x] PostgreSQL migration `002_personal_modes_roles.sql`.
- [x] Debug-only OTP preview gated strictly behind `BuildConfig.DEBUG`.
- [x] Fail-closed Go backend & honest client sync (`PENDING` until real server ACK).
- [x] Admin panel auth-gated view with personal finance privacy boundary.
- [x] JVM & Robolectric unit tests passing (`./gradlew :app:testDebugUnitTest`).

## Required Before Production Launch
- [ ] Attach live PostgreSQL database and implement `pgx` persistence + JWT signing/verification in Go backend.
- [ ] Configure real SMS/OTP provider credentials (e.g., Eskiz.uz / PlayMobile) server-side.
- [ ] Configure Android `google-services.json` only if Firebase features are enabled, and configure HTTPS production API URL.
- [ ] Replace debug signing with production release keystore managed securely in CI/CD.
- [ ] Complete live device/emulator accessibility, TalkBack, and RTL/localization QA across Uzbek, Russian, and English.
