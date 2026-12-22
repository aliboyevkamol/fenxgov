# PulDaftar 2.0 — Yakuniy QA Hisoboti

Sana: 2026-12-22
Oldingi CI commit: `df6586e2fdc896bffb979a91a4868dd31747035d`

## 1. Status Xulosasi

| Yo‘nalish | Holat | Izoh |
|---|---|---|
| **Go** (`gofmt`, `go vet`, `go test -race`, `go build`) | **BLOCKED** | Konteynerda `go`/`gofmt` o‘rnatilmagan. 24 ta `.go` fayl qo‘lda/Python skript orqali tekshirildi; 4 ta fayldagi `gofmt` alignment xatolari tuzatildi (`router.go`, `devsms_test.go`, `admin/service.go`, `business/service.go`). |
| **Android tests** | **PASS** | `./gradlew :app:testDebugUnitTest --no-daemon`: **33/33 PASS** (0 fail, 0 error, 0 skip). CI `DefaultSdkProvider.java:170` xatosining ildiz sababi: `.github/workflows/ci.yml` da `java-version: '17'` edi, Robolectric 4.16.1 SDK 36 esa JDK 21 talab qiladi (`java-version: '21'` ga yangilandi). |
| **Android debug APK** | **PASS** | `./gradlew :app:assembleDebug --no-daemon`: `BUILD SUCCESSFUL`, `app/build/outputs/apk/debug/app-debug.apk` (27M). |
| **Admin typecheck/build** | **BLOCKED** | `admin/node_modules` o‘rnatilmagan; `admin/package.json` va `admin/tsconfig.json` JSON sintaksisi PASS. |
| **DevSMS mock tests** | **BLOCKED (runtime)** | `go test` konteynerda mavjud emas. `backend/internal/sms/devsms_test.go` barcha kerakli holatlarni qamrab oladi (`200`, `401`, `403`, `409`, `422`, `429`, `502`, `503`, timeout); `502` da yangi kalit bilan qayta urinmasligi (`calls == 1`) aniq tekshirilgan. |
| **Live DevSMS** | **BLOCKED** | Haqiqiy `DEVSMS_API_TOKEN` mavjud emas. |
| **Security review** | **PASS (static)** | Hardcoded `DEVSMS_API_TOKEN` yo‘q; `DEVSMS_API_TOKEN` faqat backendda. OTP kodi loglarda va API javoblarida yo‘q. `pending_code_enc` AES-256-GCM (random nonce, phone+purpose AAD) bilan shifrlanadi va `sent_at` yoki aniq `invalidated_at` yozilishi bilan darhol `NULL` qilinadi. |

## 2. Tuzatilgan Asl Sabablar

### A. Android CI — `UnsupportedOperationException at DefaultSdkProvider.java:170`
- Robolectric 4.16.1 bytecode (`DefaultSdkProvider.class`) tekshirildi:
  - API 35 (Android 15): `requiredJavaVersion = 17`
  - API 36 (Android 16): **`requiredJavaVersion = 21`**
- `.github/workflows/ci.yml` da Android job `java-version: '17'` bilan ishlagan; mahalliy konteyner esa OpenJDK `21.0.13.1` bilan ishlaydi.
- `app/src/test/resources/robolectric.properties` (`sdk=36`) va barcha 4 ta Robolectric testdagi `@Config(sdk = [36])` saqlandi — hech bir test o‘chirilmadi yoki skip qilinmadi.
- `.github/workflows/ci.yml` dagi Android job `java-version: '21'` ga yangilandi.

### B. Go Formatting (`gofmt -l .`)
- `backend/internal/http/router.go`: `handleHealth` javob xaritasidagi `"devsmsConfigured"` ustun tekislashi tuzatildi.
- `backend/internal/sms/devsms_test.go`: `TestDevSMSSendUniversalOTP_StatusMappings` struct maydonlari tekislandi.
- `backend/internal/admin/service.go`: `AdminSyncConflictRow` struct teglari `*time.Time` kengligiga tekislandi.
- `backend/internal/business/service.go`: `MemberAccess` struct maydonlari `AssignedBranches` kengligiga tekislandi.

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
