package config

import (
	"testing"
	"time"
)

func TestValidateFailClosedInProduction(t *testing.T) {
	base := Config{
		AppEnv:             "production",
		Port:               "8080",
		DatabaseURL:        "postgres://u:p@db.internal:5432/puldaftar?sslmode=require",
		JWTSecret:          "this_is_a_very_long_unique_secret_key_for_testing_1234",
		CORSAllowedOrigins: []string{"https://admin.puldaftar.uz"},
		AccessTokenTTL:     15 * time.Minute,
		RefreshTokenTTL:    30 * 24 * time.Hour,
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
}
