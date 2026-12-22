package auth

import (
	"context"
	"errors"
	"fmt"
	"regexp"
	"sort"
	"strings"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"
	"puldaftar/backend/internal/audit"
	"puldaftar/backend/internal/sms"
)

const (
	OTPCooldownSeconds   = 60
	OTPExpirySeconds     = 300
	OTPMaxAttempts       = 5
	OTPRateWindowMinutes = 15
	OTPMaxPerPhone       = 5
	OTPMaxPerIP          = 15
	OTPMaxPerDevice      = 10
)

var (
	ErrOTPInvalidPhone    = errors.New("valid phone number (9-15 digits) is required")
	ErrOTPInvalidPurpose  = errors.New("invalid otp purpose")
	ErrOTPCooldown        = errors.New("please wait before requesting another code")
	ErrOTPRateLimited     = errors.New("too many otp requests; try again later")
	ErrOTPNotFound        = errors.New("otp challenge not found")
	ErrOTPExpired         = errors.New("otp code expired")
	ErrOTPAttemptLimit    = errors.New("otp attempt limit exceeded")
	ErrOTPInvalidCode     = errors.New("invalid otp code")
	ErrOTPAlreadyConsumed = errors.New("otp code already used")
)

var reDigitsOnly = regexp.MustCompile(`^[0-9]{9,15}$`)
var reCodeDigits = regexp.MustCompile(`^[0-9]{4,8}$`)

type OTPError struct {
	Sentinel          error
	RetryAfterSeconds int
	Message           string
}

func (e *OTPError) Error() string {
	if e.Message != "" {
		return e.Message
	}
	return e.Sentinel.Error()
}

func (e *OTPError) Unwrap() error { return e.Sentinel }

type OTPRequestResult struct {
	Requested         bool   `json:"requested"`
	Purpose           string `json:"purpose"`
	ExpiresInSeconds  int    `json:"expiresInSeconds"`
	CooldownSeconds   int    `json:"cooldownSeconds"`
	RetryAfterSeconds int    `json:"retryAfterSeconds,omitempty"`
}

// ParseOTPPurpose normalizes app purpose labels to canonical DB values and DevSMS template_type (1..4).
func ParseOTPPurpose(raw string) (string, sms.TemplateType, error) {
	switch strings.ToUpper(strings.TrimSpace(raw)) {
	case "CONFIRM", "ACTION_CONFIRM", "TRANSACTION_CONFIRM":
		return "CONFIRM", sms.TemplateConfirmAction, nil
	case "RESET", "PASSWORD_RESET", "FORGOT_PASSWORD":
		return "RESET", sms.TemplatePasswordReset, nil
	case "REGISTER", "SIGNUP", "REGISTRATION":
		return "REGISTER", sms.TemplateRegistration, nil
	case "LOGIN", "SIGNIN", "SIGN_IN":
		return "LOGIN", sms.TemplateLogin, nil
	default:
		return "", 0, ErrOTPInvalidPurpose
	}
}

// SetSMSProvider injects the outbound SMS implementation (DevSMS in production, mock in tests).
func (s *Service) SetSMSProvider(p sms.Provider) {
	s.smsProvider = p
}

func (s *Service) SMSConfigured() bool {
	return s.smsProvider != nil && s.smsProvider.IsConfigured()
}

func (s *Service) SMSProviderName() string {
	if s.smsProvider == nil {
		return "none"
	}
	return s.smsProvider.Name()
}

func otpAdvisoryLockKeys(idemKey, phoneDigits, canonPurpose, ipClean, deviceClean string) []string {
	raw := []string{
		"otp-idem:" + idemKey,
		"otp-phone:" + phoneDigits + ":" + canonPurpose,
	}
	if ipClean != "" {
		raw = append(raw, "otp-ip:"+ipClean)
	}
	if deviceClean != "" {
		raw = append(raw, "otp-dev:"+deviceClean)
	}
	sort.Strings(raw)
	out := raw[:0]
	for _, k := range raw {
		if len(out) == 0 || out[len(out)-1] != k {
			out = append(out, k)
		}
	}
	return out
}

func (s *Service) RequestOTP(ctx context.Context, phoneRaw, purposeRaw, deviceID, ip, idempotencyKey string) (OTPRequestResult, error) {
	if s.smsProvider == nil || !s.smsProvider.IsConfigured() {
		return OTPRequestResult{}, sms.ErrNotConfigured
	}
	phoneDigits := NormalizePhoneDigits(phoneRaw)
	if !reDigitsOnly.MatchString(phoneDigits) {
		return OTPRequestResult{}, ErrOTPInvalidPhone
	}
	canonPurpose, templateType, err := ParseOTPPurpose(purposeRaw)
	if err != nil {
		return OTPRequestResult{}, err
	}
	e164 := "+" + phoneDigits
	deviceClean := trimMax(strings.TrimSpace(deviceID), 120)
	ipClean := trimMax(strings.TrimSpace(ip), 64)

	idemKey := strings.TrimSpace(idempotencyKey)
	if idemKey == "" {
		idemKey = uuid.NewString()
	} else if len(idemKey) < 8 || len(idemKey) > 80 {
		return OTPRequestResult{}, errors.New("invalid idempotencyKey")
	}

	var (
		challengeID    string
		code           string
		expiresInSec   = OTPExpirySeconds
		replayResult   *OTPRequestResult
		expiredOnRetry bool
	)

	// Serialize idempotency check, cooldown, rate limits, and challenge insert per (idemKey, phone, purpose, ip, device).
	lockKeys := otpAdvisoryLockKeys(idemKey, phoneDigits, canonPurpose, ipClean, deviceClean)
	err = s.db.WithTx(ctx, func(tx pgx.Tx) error {
		for _, lk := range lockKeys {
			if _, err := tx.Exec(ctx, `SELECT pg_advisory_xact_lock(hashtextextended($1, 0))`, lk); err != nil {
				return fmt.Errorf("failed to acquire otp lock: %w", err)
			}
		}

		// Idempotent replay check: idempotency_key must stay bound to exact (phone, purpose).
		var existingID, existingPhone, existingPurpose, pendingCodeEnc string
		var alreadySent, alreadyInvalidated bool
		var existingExpires time.Time
		qErr := tx.QueryRow(ctx, `
			SELECT id, COALESCE(phone, ''), COALESCE(purpose, ''), (sent_at IS NOT NULL), (invalidated_at IS NOT NULL), expires_at, COALESCE(pending_code_enc, '')
			FROM otp_challenges
			WHERE idempotency_key = $1
			LIMIT 1
		`, idemKey).Scan(&existingID, &existingPhone, &existingPurpose, &alreadySent, &alreadyInvalidated, &existingExpires, &pendingCodeEnc)
		if qErr == nil {
			if existingPhone != phoneDigits || strings.ToUpper(existingPurpose) != canonPurpose {
				return sms.ErrIdempotencyConflict
			}
			rem := int(time.Until(existingExpires).Seconds())
			if rem < 0 {
				rem = 0
			}
			if alreadySent {
				replayResult = &OTPRequestResult{
					Requested:        true,
					Purpose:          canonPurpose,
					ExpiresInSeconds: rem,
					CooldownSeconds:  OTPCooldownSeconds,
				}
				return nil
			}
			if alreadyInvalidated {
				return sms.ErrIdempotencyConflict
			}
			if time.Now().UTC().After(existingExpires) {
				if _, err := tx.Exec(ctx, `
					UPDATE otp_challenges
					SET invalidated_at = NOW(), pending_code_enc = NULL
					WHERE id = $1
				`, existingID); err != nil {
					return fmt.Errorf("failed to expire stale otp challenge: %w", err)
				}
				expiredOnRetry = true
				return nil
			}
			if pendingCodeEnc == "" {
				return sms.ErrIdempotencyConflict
			}
			decrypted, err := DecryptPendingOTPCode(s.otpSecret(), phoneDigits, canonPurpose, pendingCodeEnc)
			if err != nil {
				return sms.ErrIdempotencyConflict
			}
			// Safe retry on ambiguous 409/502/503/timeout: resend exact same code & Idempotency-Key.
			challengeID = existingID
			code = decrypted
			expiresInSec = rem
			return nil
		}
		if !errors.Is(qErr, pgx.ErrNoRows) {
			return fmt.Errorf("failed to check otp idempotency: %w", qErr)
		}

		// Enforce 60s resend cooldown per (phone, purpose). Fail closed on DB error.
		var lastCreated time.Time
		if err := tx.QueryRow(ctx, `
			SELECT created_at
			FROM otp_challenges
			WHERE phone = $1 AND purpose = $2 AND invalidated_at IS NULL
			ORDER BY created_at DESC
			LIMIT 1
		`, phoneDigits, canonPurpose).Scan(&lastCreated); err == nil {
			elapsed := time.Since(lastCreated)
			if elapsed < OTPCooldownSeconds*time.Second {
				wait := OTPCooldownSeconds - int(elapsed.Seconds())
				if wait < 1 {
					wait = 1
				}
				return &OTPError{
					Sentinel:          ErrOTPCooldown,
					RetryAfterSeconds: wait,
					Message:           fmt.Sprintf("please wait %d seconds before requesting another code", wait),
				}
			}
		} else if !errors.Is(err, pgx.ErrNoRows) {
			return fmt.Errorf("failed to verify otp cooldown: %w", err)
		}

		window := time.Now().UTC().Add(-OTPRateWindowMinutes * time.Minute)
		var phoneCount, ipCount, deviceCount int
		if err := tx.QueryRow(ctx, `
			SELECT COUNT(*) FROM otp_challenges WHERE phone = $1 AND created_at >= $2
		`, phoneDigits, window).Scan(&phoneCount); err != nil {
			return fmt.Errorf("failed to check phone otp rate limit: %w", err)
		}
		if phoneCount >= OTPMaxPerPhone {
			return &OTPError{
				Sentinel:          ErrOTPRateLimited,
				RetryAfterSeconds: OTPRateWindowMinutes * 60,
				Message:           "too many otp requests for this phone number",
			}
		}
		if ipClean != "" {
			if err := tx.QueryRow(ctx, `
				SELECT COUNT(*) FROM otp_challenges WHERE ip_address = $1 AND created_at >= $2
			`, ipClean, window).Scan(&ipCount); err != nil {
				return fmt.Errorf("failed to check network otp rate limit: %w", err)
			}
			if ipCount >= OTPMaxPerIP {
				return &OTPError{
					Sentinel:          ErrOTPRateLimited,
					RetryAfterSeconds: OTPRateWindowMinutes * 60,
					Message:           "too many otp requests from this network",
				}
			}
		}
		if deviceClean != "" {
			if err := tx.QueryRow(ctx, `
				SELECT COUNT(*) FROM otp_challenges WHERE device_id = $1 AND created_at >= $2
			`, deviceClean, window).Scan(&deviceCount); err != nil {
				return fmt.Errorf("failed to check device otp rate limit: %w", err)
			}
			if deviceCount >= OTPMaxPerDevice {
				return &OTPError{
					Sentinel:          ErrOTPRateLimited,
					RetryAfterSeconds: OTPRateWindowMinutes * 60,
					Message:           "too many otp requests from this device",
				}
			}
		}

		genCode, err := GenerateOTPCode()
		if err != nil {
			return err
		}
		codeHash := HashOTPCode(s.otpSecret(), phoneDigits, canonPurpose, genCode)
		encPending, err := EncryptPendingOTPCode(s.otpSecret(), phoneDigits, canonPurpose, genCode)
		if err != nil {
			return fmt.Errorf("failed to protect pending otp code: %w", err)
		}
		newID := uuid.NewString()
		if _, err := tx.Exec(ctx, `
			INSERT INTO otp_challenges
				(id, target, phone, purpose, template_type, code_hash, pending_code_enc, max_attempts, expires_at, provider, idempotency_key, device_id, ip_address)
			VALUES
				($1, $2, $3, $4, $5, $6, $7, $8, NOW() + ($9 || ' seconds')::interval, $10, $11, NULLIF($12,''), NULLIF($13,''))
		`, newID, e164, phoneDigits, canonPurpose, int(templateType), codeHash, encPending, OTPMaxAttempts, fmt.Sprintf("%d", OTPExpirySeconds), s.smsProvider.Name(), idemKey, deviceClean, ipClean); err != nil {
			return fmt.Errorf("failed to persist otp challenge: %w", err)
		}
		challengeID = newID
		code = genCode
		return nil
	})
	if err != nil {
		return OTPRequestResult{}, err
	}
	if expiredOnRetry {
		return OTPRequestResult{}, ErrOTPExpired
	}
	if replayResult != nil {
		return *replayResult, nil
	}

	sendRes, sendErr := s.smsProvider.SendUniversalOTP(ctx, sms.OTPSendRequest{
		Phone:          phoneDigits,
		TemplateType:   templateType,
		ServiceName:    s.cfg.DevSMSServiceName,
		Code:           code,
		IdempotencyKey: idemKey,
	})
	if sendErr != nil {
		sanitized := trimMax(sendErr.Error(), 240)
		// Only invalidate & wipe pending ciphertext on definitive client/auth/forbidden errors;
		// keep ambiguous 409/502/503/timeout traceable for safe retry with the exact same Idempotency-Key.
		definitive := errors.Is(sendErr, sms.ErrInvalidInput) ||
			errors.Is(sendErr, sms.ErrInvalidToken) ||
			errors.Is(sendErr, sms.ErrForbidden) ||
			errors.Is(sendErr, sms.ErrIdempotencyConflict)
		if definitive {
			if _, dbErr := s.db.Pool.Exec(ctx, `
				UPDATE otp_challenges
				SET last_error = $1, invalidated_at = NOW(), pending_code_enc = NULL
				WHERE id = $2
			`, sanitized, challengeID); dbErr != nil {
				return OTPRequestResult{}, fmt.Errorf("%w: failed to invalidate challenge", sendErr)
			}
		} else {
			if _, dbErr := s.db.Pool.Exec(ctx, `
				UPDATE otp_challenges
				SET last_error = $1
				WHERE id = $2
			`, sanitized, challengeID); dbErr != nil {
				return OTPRequestResult{}, fmt.Errorf("%w: failed to record delivery error", sendErr)
			}
		}
		return OTPRequestResult{}, sendErr
	}

	// Mark sent, wipe encrypted pending code, and invalidate any older unconsumed OTP challenges for this (phone, purpose).
	// Never return success if this database transaction fails.
	if err := s.db.WithTx(ctx, func(tx pgx.Tx) error {
		if _, err := tx.Exec(ctx, `
			UPDATE otp_challenges
			SET sent_at = NOW(), provider_message_id = NULLIF($1,''), pending_code_enc = NULL, last_error = NULL
			WHERE id = $2
		`, sendRes.ProviderMessageID, challengeID); err != nil {
			return err
		}
		_, err := tx.Exec(ctx, `
			UPDATE otp_challenges
			SET invalidated_at = NOW(), pending_code_enc = NULL
			WHERE phone = $1 AND purpose = $2 AND id <> $3 AND consumed_at IS NULL AND invalidated_at IS NULL
		`, phoneDigits, canonPurpose, challengeID)
		return err
	}); err != nil {
		return OTPRequestResult{}, fmt.Errorf("otp dispatched but failed to record sent state: %w", err)
	}

	return OTPRequestResult{
		Requested:        true,
		Purpose:          canonPurpose,
		ExpiresInSeconds: expiresInSec,
		CooldownSeconds:  OTPCooldownSeconds,
	}, nil
}

// VerifyOTP checks the latest active challenge without consuming it unless consume=true.
func (s *Service) VerifyOTP(ctx context.Context, phoneRaw, purposeRaw, code string) error {
	return s.verifyOTPWithAttemptCommit(ctx, phoneRaw, purposeRaw, code, false)
}

func (s *Service) ConfirmActionWithOTP(ctx context.Context, phoneRaw, code string) error {
	return s.verifyOTPWithAttemptCommit(ctx, phoneRaw, "CONFIRM", code, true)
}

// ConfirmActionWithOTPForUser binds action confirmation strictly to the authenticated user's phone on file.
func (s *Service) ConfirmActionWithOTPForUser(ctx context.Context, userID, code string) error {
	var phone string
	if err := s.db.Pool.QueryRow(ctx, `
		SELECT COALESCE(phone, '') FROM users WHERE id = $1 AND status = 'ACTIVE'
	`, userID).Scan(&phone); err != nil || strings.TrimSpace(phone) == "" {
		return ErrOTPInvalidPhone
	}
	return s.verifyOTPWithAttemptCommit(ctx, phone, "CONFIRM", code, true)
}

func (s *Service) verifyOTPWithAttemptCommit(ctx context.Context, phoneRaw, purposeRaw, code string, consume bool) error {
	var failedChallengeID string
	err := s.db.WithTx(ctx, func(tx pgx.Tx) error {
		var txErr error
		failedChallengeID, txErr = s.checkAndConsumeOTPTx(ctx, tx, phoneRaw, purposeRaw, code, consume)
		return txErr
	})
	if errors.Is(err, ErrOTPInvalidCode) && failedChallengeID != "" {
		if recErr := s.recordFailedOTPAttempt(ctx, failedChallengeID); recErr != nil {
			return fmt.Errorf("failed to record otp attempt: %w", recErr)
		}
	}
	return err
}

func (s *Service) recordFailedOTPAttempt(ctx context.Context, challengeID string) error {
	_, err := s.db.Pool.Exec(ctx, `
		UPDATE otp_challenges SET attempts = attempts + 1 WHERE id = $1 AND consumed_at IS NULL
	`, challengeID)
	return err
}

// checkAndConsumeOTPTx returns a non-empty failedChallengeID when the code mismatches so the caller
// can commit the failed-attempt increment outside a rolled-back transaction (preventing brute-force resets).
func (s *Service) checkAndConsumeOTPTx(ctx context.Context, tx pgx.Tx, phoneRaw, purposeRaw, codeRaw string, consume bool) (string, error) {
	phoneDigits := NormalizePhoneDigits(phoneRaw)
	if !reDigitsOnly.MatchString(phoneDigits) {
		return "", ErrOTPInvalidPhone
	}
	canonPurpose, _, err := ParseOTPPurpose(purposeRaw)
	if err != nil {
		return "", err
	}
	code := strings.TrimSpace(codeRaw)
	if !reCodeDigits.MatchString(code) {
		return "", ErrOTPInvalidCode
	}

	var id, codeHash string
	var attempts, maxAttempts int
	var expiresAt time.Time
	var consumedAt, invalidatedAt *time.Time
	if err := tx.QueryRow(ctx, `
		SELECT id, code_hash, attempts, max_attempts, expires_at, consumed_at, invalidated_at
		FROM otp_challenges
		WHERE (phone = $1 OR target = $2) AND purpose = $3
		ORDER BY created_at DESC
		LIMIT 1
		FOR UPDATE
	`, phoneDigits, "+"+phoneDigits, canonPurpose).Scan(&id, &codeHash, &attempts, &maxAttempts, &expiresAt, &consumedAt, &invalidatedAt); err != nil {
		if errors.Is(err, pgx.ErrNoRows) {
			return "", ErrOTPNotFound
		}
		return "", fmt.Errorf("failed to load otp challenge: %w", err)
	}
	if consumedAt != nil {
		return "", ErrOTPAlreadyConsumed
	}
	if invalidatedAt != nil {
		return "", ErrOTPExpired
	}
	if time.Now().UTC().After(expiresAt) {
		return "", ErrOTPExpired
	}
	if attempts >= maxAttempts {
		return "", ErrOTPAttemptLimit
	}

	matched := false
	if strings.HasPrefix(codeHash, "$2a$") || strings.HasPrefix(codeHash, "$2b$") {
		matched = VerifyPassword(code, codeHash)
	} else {
		matched = VerifyOTPCode(s.otpSecret(), phoneDigits, canonPurpose, code, codeHash)
	}
	if !matched {
		return id, ErrOTPInvalidCode
	}
	if consume {
		_, err := tx.Exec(ctx, `
			UPDATE otp_challenges
			SET attempts = attempts + 1, verified_at = COALESCE(verified_at, NOW()), consumed_at = NOW(), pending_code_enc = NULL
			WHERE id = $1
		`, id)
		return "", err
	}
	_, err = tx.Exec(ctx, `
		UPDATE otp_challenges SET verified_at = COALESCE(verified_at, NOW()) WHERE id = $1
	`, id)
	return "", err
}

func (s *Service) CompletePhoneRegistration(ctx context.Context, fullName, phoneRaw, password, otpCode, deviceName, ip, reqID string) (TokenPair, error) {
	fullName = strings.TrimSpace(fullName)
	phoneDigits := NormalizePhoneDigits(phoneRaw)
	if fullName == "" {
		return TokenPair{}, errors.New("fullName is required")
	}
	if !reDigitsOnly.MatchString(phoneDigits) {
		return TokenPair{}, ErrOTPInvalidPhone
	}
	passHash, err := HashPassword(password)
	if err != nil {
		return TokenPair{}, err
	}
	e164 := "+" + phoneDigits
	userID := uuid.NewString()
	sessionID := uuid.NewString()
	refreshRaw, err := GenerateOpaqueToken(32)
	if err != nil {
		return TokenPair{}, err
	}
	refreshExp := time.Now().UTC().Add(s.cfg.RefreshTokenTTL)

	var failedChallengeID string
	err = s.db.WithTx(ctx, func(tx pgx.Tx) error {
		var txErr error
		failedChallengeID, txErr = s.checkAndConsumeOTPTx(ctx, tx, phoneDigits, "REGISTER", otpCode, true)
		if txErr != nil {
			return txErr
		}
		if _, err := tx.Exec(ctx, `
			INSERT INTO users (id, full_name, phone, phone_verified, password_hash, has_password, status)
			VALUES ($1, $2, $3, TRUE, $4, TRUE, 'ACTIVE')
		`, userID, fullName, e164, passHash); err != nil {
			return fmt.Errorf("create user (duplicate phone?): %w", err)
		}
		if _, err := tx.Exec(ctx, `
			INSERT INTO wallets (scope, owner_id, name, wallet_type, currency, opening_balance)
			VALUES ('PERSONAL', $1, 'Naqd pul', 'CASH', 'UZS', 0),
			       ('PERSONAL', $1, 'Bank karta', 'CARD', 'UZS', 0)
		`, userID); err != nil {
			return err
		}
		if _, err := tx.Exec(ctx, `
			INSERT INTO user_sessions (id, user_id, refresh_token_hash, refresh_family_id, device_name, ip_address, expires_at)
			VALUES ($1, $2, $3, $1, $4, $5, $6)
		`, sessionID, userID, HashTokenSHA256(refreshRaw), deviceOrDefault(deviceName), ip, refreshExp); err != nil {
			return err
		}
		return audit.RecordTx(ctx, tx, audit.Entry{
			ActorID:    &userID,
			ActorType:  "USER",
			Action:     "USER_REGISTER_OTP",
			EntityType: "USER",
			EntityID:   userID,
			Summary:    "Personal account registered with verified DevSMS OTP",
			IPAddress:  ip,
			RequestID:  reqID,
		})
	})
	if errors.Is(err, ErrOTPInvalidCode) && failedChallengeID != "" {
		if recErr := s.recordFailedOTPAttempt(ctx, failedChallengeID); recErr != nil {
			return TokenPair{}, fmt.Errorf("failed to record otp attempt: %w", recErr)
		}
	}
	if err != nil {
		return TokenPair{}, err
	}
	pair, err := s.signPair(userID, sessionID, fullName, refreshRaw)
	if err != nil {
		return TokenPair{}, err
	}
	pair.IsNewUser = true
	pair.AuthProvider = "otp"
	return pair, nil
}

func (s *Service) LoginWithOTP(ctx context.Context, phoneRaw, otpCode, deviceName, ip, reqID string) (TokenPair, error) {
	phoneDigits := NormalizePhoneDigits(phoneRaw)
	if !reDigitsOnly.MatchString(phoneDigits) {
		return TokenPair{}, ErrOTPInvalidPhone
	}
	e164 := "+" + phoneDigits
	var userID, fullName, status string
	sessionID := uuid.NewString()
	refreshRaw, err := GenerateOpaqueToken(32)
	if err != nil {
		return TokenPair{}, err
	}
	refreshExp := time.Now().UTC().Add(s.cfg.RefreshTokenTTL)

	var failedChallengeID string
	err = s.db.WithTx(ctx, func(tx pgx.Tx) error {
		var txErr error
		failedChallengeID, txErr = s.checkAndConsumeOTPTx(ctx, tx, phoneDigits, "LOGIN", otpCode, true)
		if txErr != nil {
			return txErr
		}
		if err := tx.QueryRow(ctx, `
			SELECT id, full_name, status FROM users WHERE phone = $1 LIMIT 1
		`, e164).Scan(&userID, &fullName, &status); err != nil {
			return errors.New("account not found for this phone number")
		}
		if status != "ACTIVE" {
			return errors.New("account is suspended")
		}
		if _, err := tx.Exec(ctx, `
			INSERT INTO user_sessions (id, user_id, refresh_token_hash, refresh_family_id, device_name, ip_address, expires_at)
			VALUES ($1, $2, $3, $1, $4, $5, $6)
		`, sessionID, userID, HashTokenSHA256(refreshRaw), deviceOrDefault(deviceName), ip, refreshExp); err != nil {
			return err
		}
		return audit.RecordTx(ctx, tx, audit.Entry{
			ActorID:    &userID,
			ActorType:  "USER",
			Action:     "USER_LOGIN_OTP",
			EntityType: "SESSION",
			EntityID:   sessionID,
			Summary:    "User logged in with verified DevSMS OTP",
			IPAddress:  ip,
			RequestID:  reqID,
		})
	})
	if errors.Is(err, ErrOTPInvalidCode) && failedChallengeID != "" {
		if recErr := s.recordFailedOTPAttempt(ctx, failedChallengeID); recErr != nil {
			return TokenPair{}, fmt.Errorf("failed to record otp attempt: %w", recErr)
		}
	}
	if err != nil {
		return TokenPair{}, err
	}
	pair, err := s.signPair(userID, sessionID, fullName, refreshRaw)
	if err != nil {
		return TokenPair{}, err
	}
	pair.AuthProvider = "otp"
	return pair, nil
}

func (s *Service) ResetPassword(ctx context.Context, contact, otpCode, newPassword, ip, reqID string) error {
	trimmed := strings.TrimSpace(contact)
	if trimmed == "" || strings.Contains(trimmed, "@") {
		return ErrOTPInvalidPhone
	}
	phoneDigits := NormalizePhoneDigits(trimmed)
	if !reDigitsOnly.MatchString(phoneDigits) {
		return ErrOTPInvalidPhone
	}
	normPhone := "+" + phoneDigits
	hash, err := HashPassword(newPassword)
	if err != nil {
		return err
	}
	var userID string
	var failedChallengeID string
	err = s.db.WithTx(ctx, func(tx pgx.Tx) error {
		var txErr error
		failedChallengeID, txErr = s.checkAndConsumeOTPTx(ctx, tx, phoneDigits, "RESET", otpCode, true)
		if txErr != nil {
			return txErr
		}
		if err := tx.QueryRow(ctx, `
			UPDATE users SET password_hash = $1, has_password = TRUE, failed_login_attempts = 0, locked_until = NULL, updated_at = NOW()
			WHERE phone = $2
			RETURNING id
		`, hash, normPhone).Scan(&userID); err != nil {
			return errors.New("user not found")
		}
		if _, err := tx.Exec(ctx, `UPDATE user_sessions SET revoked_at = NOW() WHERE user_id = $1 AND revoked_at IS NULL`, userID); err != nil {
			return fmt.Errorf("failed to revoke existing sessions: %w", err)
		}
		return audit.RecordTx(ctx, tx, audit.Entry{
			ActorID:    &userID,
			ActorType:  "USER",
			Action:     "PASSWORD_RESET",
			EntityType: "USER",
			EntityID:   userID,
			Summary:    "Password reset via verified DevSMS OTP; all sessions revoked",
			IPAddress:  ip,
			RequestID:  reqID,
		})
	})
	if errors.Is(err, ErrOTPInvalidCode) && failedChallengeID != "" {
		if recErr := s.recordFailedOTPAttempt(ctx, failedChallengeID); recErr != nil {
			return fmt.Errorf("failed to record otp attempt: %w", recErr)
		}
	}
	return err
}

func (s *Service) otpSecret() string {
	if s.cfg.OTPSecret != "" {
		return s.cfg.OTPSecret
	}
	return s.cfg.JWTSecret
}

func trimMax(s string, max int) string {
	if len(s) <= max {
		return s
	}
	return s[:max]
}
