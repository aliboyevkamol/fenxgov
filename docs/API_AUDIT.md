# PulDaftar 2.0 — API Audit

| Issue ID | Severity | Affected Module / File | Root Cause | User Impact | Technical Impact | Required Fix | Verification Method | Status |
|---|---|---|---|---|---|---|---|---|
| API-001 | P0 | `backend/api/openapi.yaml` | OpenAPI only listed 11 summary paths without schemas or error responses. | Client/backend contract mismatch. | No reliable integration spec. | Expand `openapi.yaml` to cover Auth, Personal, Business, Sync, Admin endpoints with full schemas & error codes. | YAML review & Go route parity check. | PARTIAL (implemented; external runtime check pending) |
| API-002 | P1 | `backend/cmd/api/main.go` | Missing Auth, Personal Finance, Business, Sales, Inventory, Debts, Roles, Reports, Admin endpoints. | Android and Admin cannot interact with server. | Incomplete API surface. | Implement layered Go handlers & services under `backend/internal/`. | Route parity + test files written. | PARTIAL (implemented; external runtime check pending) |
| API-003 | P1 | `app/src/main/java/com/example/core/network/PulDaftarApi.kt` | Sync endpoint didn't transmit `payloadJson` or handle `conflictKeys`. | Server couldn't persist or detect conflicts. | Incomplete sync protocol. | Add `payloadJson`, `clientVersion`, `conflictKeys`, and `sync/changes` pagination. | Android compile + unit test. | PARTIAL (implemented; external runtime check pending) |
