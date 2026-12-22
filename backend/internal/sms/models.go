package sms

import (
	"errors"
	"fmt"
	"time"
)

// TemplateType maps directly to DevSMS Universal OTP template types (POST /api/v1/sms).
type TemplateType int

const (
	TemplateConfirmAction TemplateType = 1 // 1 = Confirm action
	TemplatePasswordReset TemplateType = 2 // 2 = Password reset
	TemplateRegistration  TemplateType = 3 // 3 = Registration
	TemplateLogin         TemplateType = 4 // 4 = Login
)

func (t TemplateType) Valid() bool {
	return t >= TemplateConfirmAction && t <= TemplateLogin
}

type OTPSendRequest struct {
	Phone          string       // Digits only, e.g. "998901234567"
	TemplateType   TemplateType // 1..4
	ServiceName    string       // 2..50 chars, e.g. "PulDaftar"
	Code           string       // 4..8 digits
	IdempotencyKey string       // Unique UUID per logical OTP challenge
}

type OTPSendResult struct {
	Provider          string
	ProviderMessageID string
	Status            string
	IdempotencyKey    string
	HTTPStatus        int
}

var (
	ErrNotConfigured        = errors.New("sms provider is not configured")
	ErrInvalidInput         = errors.New("invalid sms otp request")
	ErrInvalidToken         = errors.New("sms provider authentication failed")
	ErrForbidden            = errors.New("sms provider rejected request (forbidden or insufficient balance)")
	ErrProcessing           = errors.New("sms request is still processing")
	ErrIdempotencyConflict  = errors.New("sms idempotency key conflict or invalid")
	ErrRateLimited          = errors.New("sms provider rate limit exceeded")
	ErrUnknownOutcome       = errors.New("sms delivery outcome is unknown; retry with same idempotency key")
	ErrTemporaryUnavailable = errors.New("sms provider is temporarily unavailable")
)

type ProviderError struct {
	Sentinel   error
	StatusCode int
	RetryAfter time.Duration
	Detail     string
}

func (e *ProviderError) Error() string {
	if e.Detail != "" {
		return fmt.Sprintf("%s (status %d): %s", e.Sentinel.Error(), e.StatusCode, e.Detail)
	}
	if e.StatusCode > 0 {
		return fmt.Sprintf("%s (status %d)", e.Sentinel.Error(), e.StatusCode)
	}
	return e.Sentinel.Error()
}

func (e *ProviderError) Unwrap() error {
	return e.Sentinel
}

// MaskPhone hides middle digits for safe structured logging (e.g. 998***4567).
func MaskPhone(digits string) string {
	n := len(digits)
	if n <= 4 {
		return "****"
	}
	if n <= 7 {
		return digits[:2] + "***" + digits[n-2:]
	}
	return digits[:3] + "***" + digits[n-4:]
}
