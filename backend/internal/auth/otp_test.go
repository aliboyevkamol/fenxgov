package auth

import (
	"strings"
	"testing"

	"puldaftar/backend/internal/sms"
)

func TestParseOTPPurposeMapping(t *testing.T) {
	cases := []struct {
		raw      string
		wantName string
		wantType sms.TemplateType
	}{
		{"CONFIRM", "CONFIRM", sms.TemplateConfirmAction},
		{"action_confirm", "CONFIRM", sms.TemplateConfirmAction},
		{"RESET", "RESET", sms.TemplatePasswordReset},
		{"password_reset", "RESET", sms.TemplatePasswordReset},
		{"REGISTER", "REGISTER", sms.TemplateRegistration},
		{"signup", "REGISTER", sms.TemplateRegistration},
		{"LOGIN", "LOGIN", sms.TemplateLogin},
		{"sign_in", "LOGIN", sms.TemplateLogin},
	}
	for _, tc := range cases {
		gotName, gotType, err := ParseOTPPurpose(tc.raw)
		if err != nil {
			t.Fatalf("unexpected error for %s: %v", tc.raw, err)
		}
		if gotName != tc.wantName || gotType != tc.wantType {
			t.Fatalf("for %s expected (%s,%d) got (%s,%d)", tc.raw, tc.wantName, tc.wantType, gotName, gotType)
		}
	}
	if _, _, err := ParseOTPPurpose("UNKNOWN"); err == nil {
		t.Fatal("expected error for unknown purpose")
	}
}

func TestOTPCodeHMACConstantTimeAndBinding(t *testing.T) {
	secret := "test-jwt-secret-with-more-than-32-characters!!"
	hash := HashOTPCode(secret, "998901234567", "REGISTER", "123456")

	if !VerifyOTPCode(secret, "998901234567", "REGISTER", "123456", hash) {
		t.Fatal("expected valid OTP to verify")
	}
	if VerifyOTPCode(secret, "998901234567", "REGISTER", "654321", hash) {
		t.Fatal("wrong OTP code must fail verification")
	}
	if VerifyOTPCode(secret, "998901234567", "LOGIN", "123456", hash) {
		t.Fatal("OTP bound to REGISTER must NOT verify for LOGIN")
	}
	if VerifyOTPCode(secret, "998909999999", "REGISTER", "123456", hash) {
		t.Fatal("OTP bound to another phone must NOT verify")
	}
	if VerifyOTPCode("another-secret-012345678901234567890123", "998901234567", "REGISTER", "123456", hash) {
		t.Fatal("OTP verified with different secret must fail")
	}
	if strings.Contains(hash, "123456") {
		t.Fatal("hash must never contain plaintext OTP code")
	}
}

func TestNormalizePhoneDigits(t *testing.T) {
	if got := NormalizePhoneDigits("+998 (90) 123-45-67"); got != "998901234567" {
		t.Fatalf("expected 998901234567, got %s", got)
	}
	if got := NormalizePhoneDigits("90 123 45 67"); got != "998901234567" {
		t.Fatalf("expected local 9-digit number to get 998 prefix, got %s", got)
	}
	if got := NormalizePhone("901234567"); got != "+998901234567" {
		t.Fatalf("expected +998901234567, got %s", got)
	}
}

func TestGenerateOTPCodeSixDigits(t *testing.T) {
	for i := 0; i < 50; i++ {
		code, err := GenerateOTPCode()
		if err != nil {
			t.Fatalf("unexpected error: %v", err)
		}
		if len(code) != 6 {
			t.Fatalf("expected 6-digit code, got %q", code)
		}
		for _, r := range code {
			if r < '0' || r > '9' {
				t.Fatalf("non-digit in OTP code: %q", code)
			}
		}
	}
}
