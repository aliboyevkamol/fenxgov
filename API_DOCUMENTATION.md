# PulDaftar 2.0 — API Documentation (Fail-Closed Boundary)

Base prefix: `/api/v1`

## Implemented Endpoints (`/backend/cmd/api/main.go`)

### `GET /api/v1/health`
Returns honest runtime configuration status:
- `status`: `"ok"`
- `database`: `"unconfigured"` or `"configured_driver_pending"`
- `authSigning`: `"configured"` (when `JWT_SECRET` >= 32 chars) or `"unconfigured"`
- `smsProvider`: `"unconfigured"`
- `privacyMode`: `"personal_finance_excluded_from_admin"`

### `POST /api/v1/sync/batch`
- Requires valid `Authorization: Bearer <token>` header (returns `401 UNAUTHORIZED` otherwise).
- Validates non-empty `operations` with `idempotencyKey` and `entityType` (`400 VALIDATION_ERROR`).
- **Fail-closed**: Returns `501 PERSISTENCE_UNCONFIGURED` until PostgreSQL `pgx` pool and JWT signature verification are connected. Clients **must** keep queued records in `PENDING` state until a real server `200` ACK with persisted `acceptedKeys`.

### `GET /api/v1/admin/overview`
- Requires `Authorization: Bearer <token>` (`401 UNAUTHORIZED` otherwise).
- Returns `501 ADMIN_RBAC_PENDING` until `PLATFORM_ADMIN` JWT verification and PostgreSQL are connected.
- Personal finance records (`scope = PERSONAL`, `personal_budgets`, `savings_goals`, `savings_contributions`) are permanently excluded from admin endpoints.
