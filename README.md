# PulDaftar 2.0 — Moliyaviy va Biznes Boshqaruv Ekotizimi

Offline-first **Android (Kotlin + Jetpack Compose + Room)** ilovasi, **Go REST API (`/api/v1`)**, **PostgreSQL (`NUMERIC(20,0)` pul aniqligi)** sxemasi va **Next.js Admin Panel** shabloni.

## Asosiy modul va imkoniyatlar
- **Shaxsiy moliya**: ko‘p hamyonli boshqaruv, kirim/chiqim, hamyonlararo o‘tkazma (kirim/chiqimga qo‘shilmaydi), filtrlar, Canvas grafiklar.
- **Biznes va multi-filial**: biznes profili, filiallar, filial almashtirish, audit jurnali, eslatmalar.
- **POS Kassa**: tez qidiruv, CameraX shtrix-kod skaner (+ qo‘lda tekshirish), savat, chegirma/soliq, naqd/karta/bo‘lib/nasiya to‘lov, idempotent chek, Android Share, qaytarish (Refund).
- **Ombor va mahsulotlar**: partiya va yaroqlilik muddati, **FEFO** (First Expired, First Out) chiqim, harakat tarixi, kam qolgan tovar ogohlantirishlari.
- **Xaridlar, Mijozlar, Ta’minotchilar, Qarzlar**: qisman va to‘liq to‘lov, ortiqcha to‘lovdan himoya, avtomatik debitorlik/kreditorlik.
- **Xodimlar va RBAC**: 24 ta ruxsat kodi, tizim va maxsus rollar, taklif kodlari.
- **Hisobotlar**: P&L, savdo, mahsulotlar, xarajatlar, qarzlar, filiallar, CSV eksport.
- **Xavfsizlik**: PBKDF2-HMAC-SHA256 parol xeshlash, OTP urinish limiti, butun sonli (`Long`) pul arifmetikasi (Float/Double yo‘q).
- **Tillar**: O‘zbek (Lotin — asosiy), Rus, Ingliz.

## Android yig‘ish va ishga tushirish
`compile_applet` yoki `./gradlew :app:assembleDebug`

## Backend va PostgreSQL ishga tushirish
```bash
cp .env.example .env
docker compose up -d
```

## Muhim eslatma
- SMS OTP provayder, tashqi shtrix-kod katalogi va production Go server manzili sozlanmaguncha Android ilova to‘liq lokal oflayn Room bazasida ishlaydi.
- Hech qanday AI yordamchi yoki chatbot mahsulot ichiga kiritilmagan.
