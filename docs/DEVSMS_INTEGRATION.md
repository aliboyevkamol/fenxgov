# PulDaftar 2.0 — DevSMS Universal OTP Integratsiyasi

## 1. Rasmiy API v1 Kontrakti

PulDaftar 2.0 backend qatlami (`backend/internal/sms/devsms.go`) **faqat rasmiy DevSMS API v1** endpointiga ulanadi:

- **Hujjatlar**: `https://devsms.uz/docs/api`
- **Endpoint**: `POST https://devsms.uz/api/v1/sms` (`{DEVSMS_BASE_URL}/v1/sms`)
- **HTTP Headers**:
  - `Authorization: Bearer <DEVSMS_API_TOKEN>`
  - `Content-Type: application/json`
  - `Accept: application/json`
  - `Idempotency-Key: <UNIQUE_UUID>`
- **So‘rov tanasi (JSON)**:

```json
{
  "phone": "998901234567",
  "otp": {
    "template_type": 3,
    "service_name": "PulDaftar",
    "code": "123456"
  }
}
```

> Eski `/api/sms/send` endpointi ishlatilmaydi.

## 2. Shablon turlari (`template_type`)

| `template_type` | Maqsad | PulDaftar `purpose` qiymatlari |
|---|---|---|
| `1` | Amalni tasdiqlash | `CONFIRM`, `ACTION_CONFIRM`, `TRANSACTION_CONFIRM` |
| `2` | Parolni tiklash | `RESET`, `PASSWORD_RESET`, `FORGOT_PASSWORD` |
| `3` | Ro‘yxatdan o‘tish | `REGISTER`, `SIGNUP`, `REGISTRATION` |
| `4` | Tizimga kirish | `LOGIN`, `SIGNIN`, `SIGN_IN` |

- `service_name`: `"PulDaftar"` (2–50 xavfsiz belgi)
- `phone`: faqat raqamlar, `+` belgisiz (`998901234567`, 9–15 raqam)
- `code`: 4–8 raqam (standart 6 raqam, kriptografik `crypto/rand`)

## 3. Server Environment O‘zgaruvchilari (`backend/.env`)

```env
DEVSMS_BASE_URL=https://devsms.uz/api
DEVSMS_API_TOKEN=
DEVSMS_SERVICE_NAME=PulDaftar
DEVSMS_ENABLED=true
DEVSMS_TIMEOUT_SECONDS=15
```

> **MUHIM XAVFSIZLIK QOIDASI**: `DEVSMS_API_TOKEN` **faqat backend serverda** saqlanadi. Android ilova, `strings.xml`, `BuildConfig`, APK, Next.js frontend yoki GitHub repositoriyasiga hech qachon yozilmaydi.

## 4. API Kalit Talablari va Sozlash

1. `https://devsms.uz` kabinetiga kiring va `sms:send` ruxsatiga ega API token yarating.
2. Balans to‘ldirilganligini va Universal OTP shablonlari faol ekanligini tekshiring.
3. Tokenni production server / AI Studio Secrets / Docker Compose `.env` faylida `DEVSMS_API_TOKEN` sifatida o‘rnating.
4. Backend `/api/v1/health` javobida `"devsmsConfigured": true` va `"smsStatus": "configured"` ko‘rinishini tekshiring.

## 5. HTTP Status Xatoliklari va Qayta Urinish (Retry) Xavfsizligi

| DevSMS HTTP Status | Backend Xatosi | Xatti-harakat |
|---|---|---|
| `200` / `201` / `202` | — | `provider_message_id` saqlanadi, avvalgi aktiv OTP kodlar bekor qilinadi (`invalidated_at`) |
| `401` | `ErrInvalidToken` → `502 SMS_AUTH_FAILED` | Qayta urinilmaydi; server tokenini tekshirish kerak |
| `403` | `ErrForbidden` → `503 SMS_REJECTED` | Balans yetishmovchiligi yoki moderatsiya/bloklash; qayta urinilmaydi |
| `409` | `ErrProcessing` → `409 SMS_PROCESSING` | So‘rov hali qayta ishlanmoqda; yangi key yaratmasdan xuddi shu `Idempotency-Key` bilan qayta tekshirish |
| `422` | `ErrIdempotencyConflict` / `ErrInvalidInput` | Yaroqsiz payload yoki takrorlangan kalit; qayta urinilmaydi |
| `429` | `ErrRateLimited` → `429 SMS_RATE_LIMITED` | `Retry-After` sarlavhasi clientga uzatiladi |
| `502` | `ErrUnknownOutcome` → `502 SMS_UNKNOWN_OUTCOME` | Noma’lum natija — yangi `Idempotency-Key` yaratilmaydi! |
| `503` | `ErrTemporaryUnavailable` → `503 SMS_UNAVAILABLE` | Faqat 1 marta **aynan o‘sha `Idempotency-Key`** bilan qisqa kutishdan keyin retry |
| Timeout / Network | `ErrUnknownOutcome` | Yangi `Idempotency-Key` yaratilmaydi; challenge yozuvi trace uchun saqlanadi |

## 6. Backend Endpointlari

- `POST /api/v1/auth/otp/request` (`phone`, `purpose`, `deviceId`, `Idempotency-Key`)
- `POST /api/v1/auth/otp/verify` (`phone`, `purpose`, `code`)
- `POST /api/v1/auth/otp/register` (`fullName`, `phone`, `password`, `otpCode`, `deviceName`) — telefon bilan ro‘yxatdan o‘tish uchun OTP **majburiy**
- `POST /api/v1/auth/otp/login` (`phone`, `otpCode`, `deviceName`)
- `POST /api/v1/auth/otp/confirm` (JWT talab qilinadi; `phone`, `code`)
- `POST /api/v1/auth/password/reset` (`contact`, `otpCode`, `newPassword`) — muvaffaqiyatli tiklangandan so‘ng barcha sessiyalar bekor qilinadi

## 7. Muammolarni Bartaraf Etish (Troubleshooting)

- `503 SMS_UNCONFIGURED`: `DEVSMS_API_TOKEN` o‘rnatilmagan yoki `DEVSMS_ENABLED=false`.
- `502 SMS_AUTH_FAILED`: token xato, muddati o‘tgan yoki `sms:send` ruxsati yo‘q.
- `503 SMS_REJECTED`: DevSMS balansini yoki `service_name` (`PulDaftar`) cheklovlarini tekshiring.
- `429 OTP_COOLDOWN`: bitta telefon+maqsad uchun 60 soniya qayta yuborish taymeri faol.

## 8. Holat

- **Kod integratsiyasi (Go client + Auth OTP + Android UI)**: `COMPLETE`
- **Jonli DevSMS SMS yetkazish testi**: `BLOCKED` (haqiqiy `DEVSMS_API_TOKEN` va Go/PostgreSQL ishga tushirish muhiti mavjud emas)
