# Final QA Report — PulDaftar 2.0

## Verified Automatically Inside This Container
| Check | Command / Tool | Result |
|------|----------------|--------|
| Android Debug Build | `compile_applet` | **PASS** — `Build succeeded` |
| Android JVM + Robolectric Unit Tests (SDK 36) | `./gradlew :app:testDebugUnitTest --no-daemon` | **PASS** — `22 tests, 0 failures, 0 errors, 0 skipped` |
| Test Breakdown | `app/build/test-results/testDebugUnitTest/*.xml` | `PulDaftarFinancialRulesTest` (12), `PulDaftarDatabaseTest` (8), `ExampleUnitTest` (1), `ExampleRobolectricTest` (1) |
| Admin Config JSON Syntax | `node -e JSON.parse(...)` | **PASS** — `admin/package.json` & `admin/tsconfig.json` valid |

## Verified Regression Coverage (Android)
- FEFO oversell protection rejects insufficient-stock sale and leaves sales table unchanged.
- Refunding a credit sale marks linked `SALE` receivable debt `CANCELLED`.
- Duplicate `createPurchase` idempotency key is rejected.
- `registerUser` normalizes phone & email and rejects duplicate phone or email independently.
- Overflow-safe `safeAdd` / `safeMultiply` prevent silent `Long` wraparound.
- `CUSTOM` recurring frequency advances by configured `intervalDays`; paused recurring rules are skipped.
- `completeServiceOrder` writes real `BUSINESS` `INCOME` transaction linked with `refType = "SERVICE"`.
- Per-key partial sync ACK updates only acknowledged keys, marks conflicts into `sync_conflicts`, and keeps rejected ops `FAILED`.
- `loadSampleStoreData` isolates wallet strictly by `businessId`.

## Blocked / Not Executed in This Container
| Check | Reason | Required Action Outside Container |
|------|--------|-----------------------------------|
| `go test ./...` & `go build` | `go` toolchain not installed in container | Run `cd backend && go test -race ./... && go build ./cmd/api` |
| `psql` SQL migration & RLS execution | PostgreSQL / `psql` not installed in container | Execute `001`–`003` migrations on PostgreSQL 16 and verify RLS |
| `docker compose up --build` | `docker` daemon not installed in container | Run `docker compose --env-file backend/.env up -d --build` |
| `cd admin && npm ci && npm run build` | Network-free offline build not cached (`node_modules` absent) | Run `npm ci && npm run typecheck && npm run build` |
| Android instrumented tests / ADB | No Android emulator / ADB in agent container | Run manual QA on physical Android device or CI emulator |
| Git release branch creation | Workspace is not a Git repository (no `.git`) | Initialize/push from connected Git clone |
