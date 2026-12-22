# PulDaftar 2.0 — Yakuniy QA Hisoboti

Sana: 2026-12-22
Oldingi CI commit: `df6586e2fdc896bffb979a91a4868dd31747035d`

## 1. Status Xulosasi

| Yo‘nalish | Holat | Izoh |
|---|---|---|
| **Go** (`gofmt`, `go vet`, `go test -race`, `go build`) | **BLOCKED** | Konteynerda `go`/`gofmt` o‘rnatilmagan va `backend/go.sum` hali mavjud emas (`cd backend && go mod tidy`). Bosqich 1 da `appliers.go` dagi `missing return` va `config_test.go` dagi `TestValidateFailClosedInProduction` xatolari tuzatildi. |
| **Android tests** | **PASS** | `./gradlew :app:testDebugUnitTest --no-daemon`: **33/33 PASS** (0 fail, 0 error, 0 skip). CI `java-version: '21'` ga yangilandi. |
| **Android debug APK** | **PASS (local) / CI updated** | `app/build/outputs/apk/debug/app-debug.apk` (27M). `.github/workflows/ci.yml` ga kalitni commit qilmasdan `keytool` bilan vaqtinchalik `debug.keystore` yaratish bosqichi qo‘shildi. |
| **Admin typecheck/build** | **BLOCKED** | `admin/node_modules` o‘rnatilmagan; `admin/package.json` va `admin/tsconfig.json` JSON sintaksisi PASS. |
| **DevSMS mock tests** | **BLOCKED (runtime)** | `go test` konteynerda mavjud emas (`devsms_test.go` da `200`, `401`, `403`, `409`, `422`, `429`, `502`, `503`, timeout mavjud). |
| **Live DevSMS** | **BLOCKED** | Haqiqiy `DEVSMS_API_TOKEN` mavjud emas. |
| **Docker build** | **BLOCKED** | Konteynerda `docker` va `backend/go.sum` mavjud emas. |
| **Security review** | **PARTIAL** | Bosqich 2 (xavfsizlik audit bandlari) hali bajarilmagan. Hardcoded `DEVSMS_API_TOKEN` yo‘q. |

## 2. Tuzatilgan Asl Sabablar

### A. Android CI — `UnsupportedOperationException at DefaultSdkProvider.java:170`
- Robolectric 4.16.1 bytecode (`DefaultSdkProvider.class`) tekshirildi:
  - API 35 (Android 15): `requiredJavaVersion = 17`
  - API 36 (Android 16): **`requiredJavaVersion = 21`**
- `.github/workflows/ci.yml` dagi Android job `java-version: '21'` ga yangilandi va `debug.keystore` bo‘lmaganda `keytool` bilan vaqtinchalik yaratish bosqichi qo‘shildi (keystore commit qilinmaydi).

### B. Go Build va Formatting (`BOSQICH 1`)
- `backend/internal/sync/appliers.go`: `RequiredPermission` ichidagi `TRANSACTION`, `PRODUCT`, `SALE` nested `switch op` bloklariga `default: return "", true, false` qo‘shildi (`missing return` compile xatosi tuzatildi).
- `backend/internal/config/config_test.go`: `TestValidateFailClosedInProduction` ga `DevSMSBaseURL`, `DevSMSServiceName`, `DevSMSEnabled`, `DevSMSTimeoutSeconds` va manfiy testlar (`http://`, `timeout=0`, bo‘sh `serviceName`) qo‘shildi.
- `backend/internal/http/router.go`, `backend/internal/sms/devsms_test.go`, `backend/internal/admin/service.go`, `backend/internal/business/service.go`: `gofmt` alignment xatolari tuzatildi.

### C. OTP DB Ishonchliligi (`backend/internal/auth/otp.go`, `security.go`, `005_devsms_otp_challenges.sql`)
1. `sent_at` yangilash tranzaksiyasining (`s.db.WithTx`) xatosi endi e'tibordan chetda qoldirilmaydi — DB update muvaffaqiyatsiz bo‘lsa, API xato qaytaradi (`requested: true` qaytarmaydi).
2. `idempotency_key` qat'iy `(phone, purpose)` juftligiga bog‘landi — boshqa telefon yoki purpose bilan qayta ishlatilsa `sms.ErrIdempotencyConflict` qaytariladi.
3. Bir vaqtdagi OTP so‘rovlar 60 soniyalik cooldown va phone/IP/device rate limitlarni chetlab o‘tmasligi uchun barcha tekshiruv va `INSERT` bitta tranzaksiyada saralangan `pg_advisory_xact_lock(hashtextextended($1, 0))` bilan seriyalashtirildi.
4. Rate limit va cooldown DB so‘rovlaridagi xatolar endi jim yutilmaydi (fail-closed).
5. Noma'lum SMS natijasi (`409`/`502`/`503`/timeout) bo‘lganda ayni `idempotency_key` bilan xavfsiz qayta urinish uchun `pending_code_enc` (AES-256-GCM, phone+purpose AAD) qo‘shildi; yuborilgandan (`sent_at`) yoki aniq bekor qilingandan (`invalidated_at`) keyin darhol `NULL` qilinadi.
6. Noto‘g‘ri OTP kiritilganda `attempts` oshishi rollback qilinadigan tranzaksiya ichida emas, undan tashqarida commit qilinadigan qilib tuzatildi (brute-force himoyasi).
7. `ResetPassword` da `user_sessions` bekor qilish xatosi endi tekshiriladi.

## 3. Android Test Natijalari (Haqiqiy JUnit XML)

| Test klassi | Natija |
|---|---|
| `com.example.ExampleRobolectricTest` | 1/1 PASS |
| `com.example.ExampleUnitTest` | 1/1 PASS |
| `com.example.PulDaftarDatabaseTest` | 8/8 PASS |
| `com.example.PulDaftarFinancialRulesTest` | 12/12 PASS |
| `com.example.PulDaftarPullSyncAndOtpTest` | 5/5 PASS |
| `com.example.PulDaftarSyncAndAuthTest` | 6/6 PASS |
| **JAMI** | **33/33 PASS (0 fail, 0 error, 0 skip)** |

## 4. Remaining Blockers

- Ushbu konteynerda `go`, `gofmt`, `psql`, `docker` va `.git` mavjud emas — Go `gofmt`/`go vet`/`go test -race`/`go build` va GitHub commit/push GitHub Actions/AI Studio GitHub integratsiyasi orqali bajarilishi kerak.
- `admin/node_modules` o‘rnatilmagani sababli Next.js `tsc --noEmit` va `npm run build` GitHub Actions orqali tekshiriladi.
- Live DevSMS SMS yetkazish uchun serverda haqiqiy `DEVSMS_API_TOKEN` sozlanmagan.
- Jonli Google Sign-In uchun `app/google-services.json` va OAuth Web Client ID kiritilmagan (`applicationId` mosligi ham tekshirilishi kerak).
- Real 2-qurilmali E2E sinxronizatsiya va PostgreSQL `001..005` jonli migratsiya testi uchun ishlab turgan backend va PostgreSQL muhiti kerak.
