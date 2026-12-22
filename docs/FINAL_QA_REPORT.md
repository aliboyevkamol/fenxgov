# PulDaftar 2.0 — Yakuniy QA Hisoboti

Sana: 2026-12-21

## 1. Haqiqatda Ishga Tushirilgan va O‘tgan Tekshiruvlar

| Tekshiruv | Natija | Izoh |
|---|---|---|
| Android `compile_applet` | **PASS** | To‘liq Gradle kompilyatsiya muvaffaqiyatli |
| Android `./gradlew :app:testDebugUnitTest --no-daemon` | **PASS — 33/33** | 0 failure, 0 error, 0 skipped |
| — `ExampleRobolectricTest` | 1/1 | |
| — `ExampleUnitTest` | 1/1 | |
| — `PulDaftarDatabaseTest` | 8/8 | Room sxema, migratsiya, CRUD |
| — `PulDaftarFinancialRulesTest` | 12/12 | UZS integer, FEFO, byudjet, qarz |
| — `PulDaftarPullSyncAndOtpTest` | 5/5 | Incremental pull, echo-loop yo‘qligi, ziddiyat saqlash, validatsiya, transfer & overflow |
| — `PulDaftarSyncAndAuthTest` | 6/6 | Partial ACK, conflict, auth |
| Admin JSON sintaksis (`package.json`, `tsconfig.json`) | **PASS** | `ADMIN_JSON_OK` |
| Maxfiy kalitlar tekshiruvi (`grep`) | **PASS** | Hardcoded `DEVSMS_API_TOKEN` yo‘q; `app/src/main/res/` da `devsms` yo‘q |

## 2. Ushbu Muhitda Ishga Tushirilmagan (Tashqi Asbob / Kalit Yetishmasligi)

| Tekshiruv | Holat | Sabab |
|---|---|---|
| Go `gofmt`, `go vet`, `go test -race`, `go build` | **BLOCKED (ishga tushirilmadi)** | Konteynerda `go` kompilyatori o‘rnatilmagan |
| PostgreSQL migratsiya `001..005` jonli testi | **BLOCKED (ishga tushirilmadi)** | Konteynerda `psql` / Docker mavjud emas |
| Next.js `npm ci`, `tsc --noEmit`, `npm run build` | **BLOCKED (ishga tushirilmadi)** | `admin/node_modules` o‘rnatilmagan |
| Jonli DevSMS SMS yetkazish | **BLOCKED** | Haqiqiy `DEVSMS_API_TOKEN` berilmagan |
| Jonli Google Sign-In | **BLOCKED** | `app/google-services.json` mavjud emas va OAuth Web Client ID kiritilmagan |
| Real 2-qurilma E2E sinxronizatsiya | **BLOCKED** | Jonli backend + PostgreSQL + 2 emulator/qurilma yo‘q |

## 3. Muhim Qoida

Yuqorida `BLOCKED` deb belgilangan tekshiruvlarning birortasi uchun "o‘tdi" deb yolg‘on da’vo qilinmaydi. Ularni ishga tushirish uchun `.github/workflows/ci.yml` tayyorlangan.
