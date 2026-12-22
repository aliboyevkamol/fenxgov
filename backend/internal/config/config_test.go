package config

import (
	"testing"
	"time"
)

func TestValidateFailClosedInProduction(t *testing.T) {
	base := Config{
		AppEnv:               "production",
		Port:                 "8080",
		DatabaseURL:          "postgres://u:p@db.internal:5432/puldaftar?sslmode=require",
		JWTSecret:            "this_is_a_very_long_unique_secret_key_for_testing_1234",
		OTPSecret:            "another_very_long_distinct_otp_secret_key_for_testing_5678",
		CORSAllowedOrigins:   []string{"https://admin.puldaftar.uz"},
		AccessTokenTTL:       15 * time.Minute,
		RefreshTokenTTL:      30 * 24 * time.Hour,
		DevSMSBaseURL:        "https://devsms.uz/api",
		DevSMSServiceName:    "PulDaftar",
		DevSMSEnabled:        true,
		DevSMSTimeoutSeconds: 15,
	}
	if err := base.Validate(); err != nil {
		t.Fatalf("expected valid prod config, got: %v", err)
	}

	insecureSSL := base
	insecureSSL.DatabaseURL = "postgres://u:p@db.internal:5432/puldaftar?sslmode=disable"
	if err := insecureSSL.Validate(); err == nil {
		t.Fatal("expected sslmode=disable to fail in production")
	}

	wildcardCORS := base
	wildcardCORS.CORSAllowedOrigins = []string{"*"}
	if err := wildcardCORS.Validate(); err == nil {
		t.Fatal("expected wildcard CORS to fail in production")
	}

	shortSecret := base
	shortSecret.JWTSecret = "short"
	if err := shortSecret.Validate(); err == nil {
		t.Fatal("expected short JWT secret to fail")
	}

	insecureDevSMS := base
	insecureDevSMS.DevSMSBaseURL = "http://devsms.uz/api"
	if err := insecureDevSMS.Validate(); err == nil {
		t.Fatal("expected http:// DEVSMS_BASE_URL to fail in production")
	}

	invalidTimeout := base
	invalidTimeout.DevSMSTimeoutSeconds = 0
	if err := invalidTimeout.Validate(); err == nil {
		t.Fatal("expected invalid DEVSMS_TIMEOUT_SECONDS to fail")
	}

	emptyServiceName := base
	emptyServiceName.DevSMSServiceName = ""
	if err := emptyServiceName.Validate(); err == nil {
		t.Fatal("expected empty DEVSMS_SERVICE_NAME to fail")
	}

	sameOTPSecret := base
	sameOTPSecret.OTPSecret = base.JWTSecret
	if err := sameOTPSecret.Validate(); err == nil {
		t.Fatal("expected OTP_SECRET equal to JWT_SECRET to fail in production")
	}

	emptyOTPSecret := base
	emptyOTPSecret.OTPSecret = ""
	if err := emptyOTPSecret.Validate(); err == nil {
		t.Fatal("expected empty OTP_SECRET to fail in production")
	}

	shortOTPSecret := base
	shortOTPSecret.OTPSecret = "short"
	if err := shortOTPSecret.Validate(); err == nil {
		t.Fatal("expected short OTP_SECRET to fail")
	}

	validProxy := base
	validProxy.TrustedProxyCIDRs = []string{"10.0.0.0/8", "127.0.0.1"}
	if err := validProxy.Validate(); err != nil {
		t.Fatalf("expected valid TRUSTED_PROXY_CIDRS, got: %v", err)
	}

	badProxy := base
	badProxy.TrustedProxyCIDRs = []string{"not-a-cidr"}
	if err := badProxy.Validate(); err == nil {
		t.Fatal("expected invalid TRUSTED_PROXY_CIDRS to fail")
	}
}
