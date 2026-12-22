# PulDaftar 2.0 — Test Coverage Report

## 1. Executed Android Automated Tests (JUnit XML Verified)

Command executed: `./gradlew :app:testDebugUnitTest :app:assembleDebug --no-daemon`  
Java runtime: OpenJDK 21 (`Robolectric 4.16.1`, SDK 36)  
Result: **BUILD SUCCESSFUL** — **36 tests, 0 failures, 0 errors, 0 skipped**

| Test Suite | Tests | Failures | Errors | Skipped | Time (s) |
| --- | ---: | ---: | ---: | ---: | ---: |
| `com.example.ExampleRobolectricTest` | 1 | 0 | 0 | 0 | 11.402 |
| `com.example.ExampleUnitTest` | 1 | 0 | 0 | 0 | 0.002 |
| `com.example.PulDaftarDatabaseTest` | 8 | 0 | 0 | 0 | 1.858 |
| `com.example.PulDaftarFinancialRulesTest` | 12 | 0 | 0 | 0 | 0.023 |
| `com.example.PulDaftarPullSyncAndOtpTest` | 5 | 0 | 0 | 0 | 0.462 |
| `com.example.PulDaftarSecurityTest` *(added)* | 3 | 0 | 0 | 0 | 1.642 |
| `com.example.PulDaftarSyncAndAuthTest` | 6 | 0 | 0 | 0 | 0.810 |
| **TOTAL** | **36** | **0** | **0** | **0** | **16.199** |

Build output: `app/build/outputs/apk/debug/app-debug.apk` (**26.46 MB**).

## 2. Go Tests Written / Updated (Execution BLOCKED in Container)

No `go` or `gofmt` binary exists in this environment, so Go test execution is **NOT** claimed as passed.

| File | Coverage Added | Status |
| --- | --- | --- |
| `backend/internal/config/config_test.go` | Prod SSL/CORS/DevSMS/timeout/serviceName + `OTP_SECRET` separation + `TRUSTED_PROXY_CIDRS` validation | **BLOCKED (no `go`)** |
| `backend/internal/middleware/middleware_test.go` *(added)* | Untrusted `X-Forwarded-For` ignored, right-to-left hop resolution, invalid header fallback | **BLOCKED (no `go`)** |
| `backend/internal/auth/otp_test.go` | AES-256-GCM pending OTP round-trip & binding, sorted advisory lock keys | **BLOCKED (no `go`)** |
| `backend/internal/sms/devsms_test.go` | Status mappings + 1-call assertion (no blind retry) on `502` | **BLOCKED (no `go`)** |

## 3. Static Verification Executed

- **Go delimiter balance check**: 25 `.go` files → **0 issues**.
- **Go edited-file import check**: 11 edited `.go` files → **0 unused imports**.
- **Secret scan**: All non-binary files scanned → **0 real secrets** (only empty `DEVSMS_API_TOKEN=` placeholders).

## 4. Untested / Blocked Areas

- Go `go vet ./...`, `go test -race ./...`, `go build ./cmd/api` (no `go` binary, missing `go.sum`).
- PostgreSQL migrations `001..006`, RLS enforcement, and concurrent sync lock tests (no `psql`/`docker`).
- Next.js Admin `tsc --noEmit` and `next build` (no `admin/node_modules`).
- End-to-end 2-device sync, live DevSMS OTP delivery, live Google Sign-In, and Android release APK/AAB signing.
