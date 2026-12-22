# PulDaftar 2.0 — Full Repository Audit

- **Audit date**: 2026-12-22
- **Repository**: `https://github.com/aliboyevkamol/fenxgov` (workspace snapshot without `.git` metadata)
- **Final readiness decision**: **NOT READY** (see `PRODUCTION_READINESS_REPORT.md` and `REMAINING_BLOCKERS.md`)

## 1. Repository Inventory (Measured Excluding Build Caches)

| Component | Count | Notes |
| --- | ---: | --- |
| Total files | 169 | Excludes `.gradle`, `build`, `.kotlin`, `node_modules`, `.next`, `.git` |
| Android source/test (`.kt`/`.java`) | 46 | Jetpack Compose, Room v4, Retrofit/OkHttp, WorkManager, Robolectric |
| Go backend source/test (`.go`) | 25 | `net/http`, `pgx/v5`, stdlib crypto/JWT/JWKS, DevSMS client |
| PostgreSQL migrations (`.sql`) | 6 | `001` through `006` (additive `006` added in this audit) |
| Next.js Admin Panel (`.ts`/`.tsx`/`.js`/`.mjs`) | 5 | Memory-only Bearer auth, security headers in `next.config.mjs` |
| Existing + new Markdown docs (`.md`) | 26+ | Prior docs preserved; 11 audit deliverables added/updated |

## 2. Verification Environment Reality

| Tool / Service | Available | Verification Status |
| --- | --- | --- |
| OpenJDK 21 (`java`), `keytool` | Yes | Used by Gradle / Robolectric SDK 36 |
| Gradle + Android SDK (`./gradlew`) | Yes | **PASS** — 36/36 unit/Robolectric tests, Debug APK 26.46 MB |
| `node` / `npm` | Yes | `admin/node_modules` absent — `next build`/`tsc` **BLOCKED** |
| `go` / `gofmt` | No | `go build`, `go vet`, `go test -race`, `go.sum` generation **BLOCKED** |
| `psql` / `docker` | No | PostgreSQL migrations `001..006` & Docker build **BLOCKED** |
| `.git` directory | No | Branch/commit creation inside container **BLOCKED** |
| Live DevSMS / Google OAuth | No | `DEVSMS_API_TOKEN`, `GOOGLE_CLIENT_IDS`, `app/google-services.json` absent **BLOCKED** |

## 3. Executive Summary of Audit Findings & Fixes

This audit focused on real implementation inspection rather than prior documentation claims. Multiple critical (P0) security, tenant-isolation, financial correctness, and platform compatibility bugs were confirmed directly in source code and remediated:

1. **Backend Auth & Session Enforcement (P0)**: Enforced active DB session checks on every user route, fixed refresh token reuse rollback bug with full `refresh_token_history`, prevented email signup from claiming unverified phone numbers, added per-account login lockout, separated `OTP_SECRET`, bound OTP action confirmation to authenticated user phone, and blocked email strings from entering SMS phone OTP reset.
2. **Backend Proxy Trust & Config (P0)**: Replaced blind `X-Forwarded-For` trust with CIDR-scoped `TRUSTED_PROXY_CIDRS` validation and updated `docker-compose.yml` to wire `DEVSMS_*`, `GOOGLE_*`, `OTP_SECRET`, and `TRUSTED_PROXY_CIDRS`.
3. **Backend RBAC, Sync Isolation & IDOR (P0)**: Closed branch-scope bypass when `branchId` is omitted, enforced strict foreign-key and wallet ownership across both `PERSONAL` and `BUSINESS` sync appliers, enforced `TRANSFER` wallet validation, prevented `CREATE` overwrites and `VOIDED` resurrections, checked `RowsAffected()` on all deletes/voids, added per-entity advisory locks and equal-version conflict rejection, and added RBAC/branch/`data_visibility` filtering to `ChangesSince` (buffering rows before auth queries to avoid pool deadlocks).
4. **Financial Correctness (P0)**: Removed negative gross profit clamping (`if r.GrossProfit < 0 { r.GrossProfit = 0 }`) in `GetBusinessPnL` so gross losses display accurately.
5. **Android Security & Compatibility (P0/P1)**: Fixed API 24–25 crash in `SecurityUtils` (`PBKDF2WithHmacSHA256` unavailable below API 26), removed real-device plaintext fallback in `TokenCrypto`, added honest status notice under unimplemented PIN/biometric lock toggles, and added 3 Robolectric security tests.
6. **Database Hardening (P1)**: Added additive migration `006_security_rls_and_integrity.sql` (`refresh_token_history`, verification/lockout columns, `employee_invites`, `FORCE ROW LEVEL SECURITY` + `WITH CHECK` policies, and `NOT VALID` transfer constraint).

## 4. Deliverable Index

- `docs/FULL_REPOSITORY_AUDIT.md` (this file)
- `docs/SECURITY_FINDINGS.md`
- `docs/ANDROID_AUDIT.md`
- `docs/BACKEND_AUDIT.md`
- `docs/DATABASE_AUDIT.md`
- `docs/ADMIN_AUDIT.md`
- `docs/FEATURE_FUNCTIONALITY_MATRIX.md`
- `docs/TEST_COVERAGE_REPORT.md`
- `docs/PRODUCTION_READINESS_REPORT.md`
- `docs/REMAINING_BLOCKERS.md`
- `docs/FIX_CHANGELOG.md`
