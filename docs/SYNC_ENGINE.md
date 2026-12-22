# PulDaftar 2.0 — Sinxronizatsiya Dvigateli (Push + Incremental Pull & Merge)

## 1. Arxitektura

PulDaftar 2.0 **offline-first** tamoyilida ishlaydi: barcha yozuvlar avval lokal Room SQLite bazasiga tranzaksiya bilan yoziladi va `sync_queue` jadvaliga `idempotencyKey` bilan navbatga qo‘yiladi.

### Push (`POST /api/v1/sync/batch`)
1. `SyncWorker` (WorkManager, 15 daqiqalik davriy + darhol ishga tushirish, exponential backoff) yoki foydalanuvchi tugmasi `attemptServerSync()` ni chaqiradi.
2. Yuborilayotgan elementlar `PROCESSING` holatiga o‘tkaziladi (`resetStuckProcessing()` crashdan keyin qayta tiklaydi).
3. Har bir operatsiya serverga `idempotencyKey`, `scope` (`PERSONAL`/`BUSINESS`), `businessId`, `entityType`, `entityId`, `operation`, `clientVersion`, `payloadJson` bilan yuboriladi.
4. Backend (`backend/internal/sync/service.go` + `appliers.go`):
   - `RequiredPermission` jadvali bo‘yicha ruxsatni tekshiradi.
   - `BUSINESS` scope uchun `AuthorizeWithBranch` va `CheckApprovalLimit` ni qo‘llaydi.
   - Haqiqiy PostgreSQL jadvaliga `pgx.Tx` ichida yozadi (yozish xato bersa `ACCEPTED` belgilanmaydi!).
   - `clientVersion < maxServerVer` bo‘lsa, `sync_conflicts` jadvaliga yozadi va `CONFLICT` qaytaradi.
5. Android faqat server aniq `acceptedKeys` da qaytargan yozuvlarni `SYNCED` deb belgilaydi.

### Incremental Pull & Merge (`GET /api/v1/sync/changes`)
1. Push tugagandan so‘ng `pullServerChanges()` ishga tushadi.
2. `SessionPreferences` (DataStore) da **har bir foydalanuvchi uchun alohida** `lastSyncSeq` va `lastSyncUserId` saqlanadi:
   - Akkaunt almashtirilganda yoki `clearSession()` (logout) bo‘lganda kursor `0` ga qaytariladi — boshqa foydalanuvchining kursori hech qachon ishlatilmaydi.
3. Serverdan `sinceSeq` dan keyingi `ACCEPTED` o‘zgarishlar 100 talik sahifalarda (`limit=100`, `clientVersion` maydoni bilan) olinadi.
4. Har bir sahifa `db.withTransaction { SyncPullApplier.applyChanges(...) }` ichida qo‘llaniladi:
   - **Echo Loop Yo‘q**: `SyncPullApplier` hech qachon `dao.enqueueSync(...)` ni chaqirmaydi! Shuningdek, ushbu qurilmada allaqachon `SYNCED` bo‘lgan `idempotencyKey` lar o‘tkazib yuboriladi.
   - **Lokal tahrirni saqlash**: agar `sync_queue` da shu `entityType + entityId` uchun `PENDING`/`PROCESSING`/`FAILED`/`CONFLICT` yozuv mavjud bo‘lsa, lokal ma’lumot ustidan yozilmaydi — o‘rniga `sync_conflicts` jadvaliga `clientPayloadJson` va `serverPayloadJson` bilan ochiq ziddiyat yoziladi.
   - **Validatsiya**: noma’lum `scope`, `businessId` yetishmasligi, manfiy summa yoki yaroqsiz JSON rad etiladi.
5. **`lastSyncSeq` faqat Room tranzaksiyasi muvaffaqiyatli commit bo‘lgandan keyin** yangilanadi. Crash yuz bersa, keyingi sinxronizatsiyada xavfsiz davom etadi.

## 2. Qo‘llab-quvvatlanadigan Entitylar (17 ta)

`WALLET` / `PERSONAL_WALLET` / `BUSINESS_WALLET`, `TRANSACTION` / `PERSONAL_TRANSACTION` / `BUSINESS_TRANSACTION`, `PRODUCT`, `STOCK_BATCH`, `STOCK_MOVEMENT`, `SALE`, `SALE_ITEM`, `PURCHASE`, `PURCHASE_ITEM`, `CONTACT` / `CUSTOMER` / `SUPPLIER`, `DEBT`, `DEBT_REPAYMENT`, `SERVICE_ITEM`, `SERVICE_ORDER`, `BRANCH`, `BUSINESS`, `EMPLOYEE`.

## 3. Verifikatsiya

- `PulDaftarPullSyncAndOtpTest` (5 ta Robolectric test, `@Config(sdk = [36])`) — echo loop yo‘qligi, ziddiyatlarni saqlash, `SYNCED` keyni o‘tkazib yuborish, noto‘g‘ri scope/manfiy summani rad etish, transfer balans butunligi — **5/5 o‘tdi**.
- `PulDaftarSyncAndAuthTest` (6 ta test) — **6/6 o‘tdi**.
- Real 2-qurilma live PostgreSQL E2E testi — `BLOCKED` (ushbu konteynerda Go/PostgreSQL yo‘q).
