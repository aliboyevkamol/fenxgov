# PulDaftar 2.0 — OTP Xavfsizlik Modeli

## 1. Kriptografik Generatsiya va Saqlash

- **Generatsiya**: `crypto/rand` orqali 6 xonali tasodifiy raqam (`auth.GenerateOTPCode`).
- **Xeshlash**: `HMAC-SHA256` domen ajratish kaliti (`"puldaftar-otp-v1"`) bilan, `purpose:phoneDigits:code` bog‘lanishida saqlanadi (`auth.HashOTPCode`). Plaintext OTP kodi bazaga hech qachon yozilmaydi.
- **Konstant vaqtli taqqoslash**: `hmac.Equal` (`auth.VerifyOTPCode`) timing attack’larni bartaraf etadi.
- **Maqsad va telefon bog‘lanishi**: `REGISTER` uchun yaratilgan OTP `LOGIN` yoki boshqa telefon raqamida **ishlamaydi**.
- **Orqaga moslik**: Eski `$2a$`/`$2b$` bcrypt hash yozuvlari o‘qilganda ham xavfsiz tekshiriladi.

## 2. Amal Qilish Muddati, Urinishlar va Qayta Yuborish Cheklovlari

| Parametr | Qiymat |
|---|---|
| Kod muddati (`expires_at`) | **5 daqiqa** (300 soniya) |
| Maksimal noto‘g‘ri urinish (`max_attempts`) | **5 ta** |
| Qayta yuborish sovishi (Cooldown) | **60 soniya** (`phone + purpose`) |
| Telefon bo‘yicha limit | **5 ta / 15 daqiqa** |
| IP bo‘yicha limit | **15 ta / 15 daqiqa** |
| Qurilma (`device_id`) bo‘yicha limit | **10 ta / 15 daqiqa** |

## 3. Bir Martalik Ishlatish va Bekor Qilish

- Har bir verifikatsiya PostgreSQL tranzaksiyasi ichida `FOR UPDATE` qator qulfi bilan bajariladi.
- `REGISTER`, `LOGIN`, `RESET` va `CONFIRM` amallarida kod atomik tarzda `consumed_at = NOW()` bilan belgilanadi — takroriy ishlatish (`OTP_ALREADY_USED`) imkonsiz.
- Yangi OTP muvaffaqiyatli yuborilganda, o‘sha `(phone, purpose)` uchun avvalgi barcha `consumed_at IS NULL` kodlar `invalidated_at = NOW()` bilan bekor qilinadi.
- Parol tiklanganda (`ResetPassword`) foydalanuvchining barcha faol sessiyalari (`user_sessions.revoked_at = NOW()`) bekor qilinadi.

## 4. Maxfiylik va Enumeratsiyadan Himoya

- `POST /api/v1/auth/otp/request` javobi telefon raqamining bazada bor-yo‘qligini **oshkor qilmaydi**.
- Javob hech qachon OTP kodini qaytarmaydi.
- `slog` loglarida telefon raqam maskalanadi (`998***4567`); OTP kodi, `DEVSMS_API_TOKEN` va `Authorization` sarlavhasi **hech qachon loglanmaydi**.
- `backend/internal/sms/devsms.go` xato tafsilotlaridan token tasodifan qaytgan taqdirda `[REDACTED]` bilan tozalaydi.

## 5. Tekshirish Natijalari

- **Go unit testlari**: `backend/internal/sms/devsms_test.go` va `backend/internal/auth/otp_test.go` yozilgan. **Muhitda `go` o‘rnatilmagani uchun ishga tushirilmagan.**
- **Android OTP UI + error mapping**: `compile_applet` muvaffaqiyatli o‘tgan; `PulDaftarPullSyncAndOtpTest` + qolgan JVM/Robolectric testlari (`33/33`) o‘tgan.
