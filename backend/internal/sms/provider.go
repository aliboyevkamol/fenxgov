package sms

import "context"

// Provider abstracts outbound SMS delivery for Universal OTP challenges.
type Provider interface {
	Name() string
	IsConfigured() bool
	SendUniversalOTP(ctx context.Context, req OTPSendRequest) (OTPSendResult, error)
}
