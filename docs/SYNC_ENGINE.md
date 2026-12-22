# PulDaftar 2.0 — Offline-First Sync Engine

## Architecture

1. **Android Local Queue (Room v4)**:
   - Every local mutation enqueues a `SyncQueueEntity` inside the same Room `withTransaction` block as the domain write.
   - Each record includes: `idempotencyKey` (unique index), `scope` (`PERSONAL` | `BUSINESS`), `businessId`, `entityType`, `entityId`, `operation`, `entityVersion`, `payloadJson`, `status` (`PENDING`, `PROCESSING`, `SYNCED`, `FAILED`, `CONFLICT`), `retries`, `lastError`, `createdAt`, `updatedAt`.
   - `SyncPayloadBuilder.kt` serializes all 17 entities using exact integer UZS minor units (`Long`, never `Double`/`Float`).

2. **Background Worker & Token Rotation**:
   - `SyncScheduler.schedulePeriodic(context)` runs `SyncWorker` every 15 minutes with `NetworkType.CONNECTED` and exponential backoff.
   - On launch, `SyncWorker` calls `resetStuckProcessing()` to recover operations interrupted by a crash or process kill.
   - `SyncWorker` safely skips upload when in local offline-only mode (`!isServerAuthenticated`).
   - `TokenRefreshAuthenticator` guards `/auth/refresh` behind a coroutine `Mutex` so concurrent 401 responses rotate the JWT once and mark the server session expired cleanly on 401/403 from refresh.

3. **Transactional Server Push (`POST /api/v1/sync/batch`)**:
   - Authenticates user JWT and runs each operation inside a PostgreSQL `pgx.Tx`.
   - Enforces `RequiredPermission(scope, entityType, operation)` + `AuthorizeWithBranch` + `CheckApprovalLimit` for `BUSINESS` operations.
   - Checks user-isolated idempotency before applying.
   - Resolves non-UUID client IDs deterministically via tenant-scoped UUIDv5 (`resolveUUID`).
   - Checks optimistic `version` mismatches and writes full JSON conflict records into `sync_conflicts` with `reason`.
   - Writes into real PostgreSQL domain tables (`wallets`, `financial_transactions`, `products`, `stock_batches`, `stock_movements`, `sales`, `sale_items`, `purchases`, `purchase_items`, `contacts`, `debts`, `debt_repayments`, `service_items`, `service_orders`, `branches`, `businesses`, `business_memberships`).
   - Marks `ACCEPTED` strictly after the domain write succeeds.
   - Returns explicit per-key `acceptedKeys`, `conflictKeys`, `rejectedKeys`, and `errors` map.

4. **Conflict Resolution**:
   - **Android (`BackupRestoreScreen`)**: displays live queue counts (`PENDING`, `PROCESSING`, `SYNCED`, `FAILED`, `CONFLICT`), last sync timestamp, and open conflict cards with **Server versiyasi** (`RESOLVED_SERVER`) and **Lokal versiya** (`RESOLVED_CLIENT`, which re-enqueues the preserved `clientPayloadJson` with `entityVersion + 1`).
   - **Admin Panel (`admin/app/page.tsx`)**: displays **business-only** sync conflicts (`business_id IS NOT NULL`) with `KEEP_SERVER`, `KEEP_CLIENT`, and `MERGED` actions and full audit logging. Personal finance payloads are never exposed.
