# PulDaftar 2.0 — Ma’lum Cheklovlar va Tashqi Talablar

1. **DevSMS Live SMS (`BLOCKED`)**: `DEVSMS_API_TOKEN` taqdim etilmagan. Backend (`backend/internal/sms/devsms.go`) rasmiy `POST https://devsms.uz/api/v1/sms` endpointiga to‘liq mos holda yozilgan, ammo haqiqiy SMS yetkazish faqat serverga token qo‘yilgach tekshirilishi mumkin.
2. **Google Sign-In (`BLOCKED`)**:
   - `app/google-services.json` repositoriyada mavjud emas.
   - `applicationId` hozir `com.aistudio.puldaftar.qxvmtk` (AI Studio talabi); Firebase/OAuth dagi package nomi `uz.puldaftar.app` bilan mos emas. Haqiqiy `google-services.json` / Web Client ID taqdim etilmaguncha Google Sign-In jonli ishlamaydi.
3. **Go / PostgreSQL / Docker muhiti**: Ushbu AI Studio konteynerida `go`, `psql` va `docker` o‘rnatilmagan. `backend/internal/sms/devsms_test.go`, `backend/internal/auth/otp_test.go` va `005_devsms_otp_challenges.sql` GitHub Actions CI (`.github/workflows/ci.yml`) yoki lokal/staging serverda tekshirilishi kerak.
4. **Next.js Admin Panel build**: `admin/node_modules` o‘rnatilmagani sababli `tsc --noEmit` va `npm run build` ushbu konteynerda bajarilmadi (JSON fayllar validatsiyadan o‘tgan).
5. **Email OTP**: DevSMS faqat SMS kanali uchun ulangan; email orqali server OTP yuborish (SMTP/Resend/SES) hali alohida provayder talab qiladi.
6. **PullConflict boshqaruvi**: Incremental pull konflikt yuzaga kelganda `sync_conflicts` jadvaliga ikkala payloadni yozadi; foydalanuvchi `BackupRestoreScreen` orqali `KEEP_SERVER` / `KEEP_CLIENT` ni qo‘lda tanlashi kerak.
