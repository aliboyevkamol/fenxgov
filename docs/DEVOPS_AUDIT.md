# PulDaftar 2.0 — DevOps & Infrastructure Audit

| Issue ID | Severity | Affected Module / File | Root Cause | User Impact | Technical Impact | Required Fix | Verification Method | Status |
|---|---|---|---|---|---|---|---|---|
| OPS-001 | P0 | `backend/Dockerfile` | File did not exist; `docker-compose.yml` references `build: ./backend`. | `docker compose up --build` fails immediately. | Broken container build. | Create reproducible multi-stage Go `Dockerfile` with non-root user, CA certs, and healthcheck. | File review (`docker` CLI absent in container). | PARTIAL (implemented; external runtime check pending) |
| OPS-002 | P1 | `docker-compose.yml` | Included unused `redis` service and weak fallback secret values. | Unnecessary operational surface & unsafe defaults. | Production security risk. | Remove unused Redis, require explicit `.env` secrets via `${VAR:?msg}`, add API healthcheck & graceful shutdown. | File review. | PARTIAL (implemented; external runtime check pending) |
| OPS-003 | P1 | `.env.example` | Only contained AI Studio template comment (`GEMINI_API_KEY`). | Missing all backend/database/JWT/admin/SMS env var documentation. | Difficult reproducible setup. | Add documented placeholders for Go API, PostgreSQL, JWT, CORS, Admin, SMS, and Android API URL. | File review. | PARTIAL (implemented; external runtime check pending) |
