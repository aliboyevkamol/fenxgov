package config

import (
	"errors"
	"fmt"
	"net"
	"os"
	"strconv"
	"strings"
	"time"
)

type Config struct {
	AppEnv                 string
	Port                   string
	DatabaseURL            string
	JWTSecret              string
	OTPSecret              string
	JWTIssuer              string
	JWTAudience            string
	AccessTokenTTL         time.Duration
	RefreshTokenTTL        time.Duration
	CORSAllowedOrigins     []string
	TrustedProxyCIDRs      []string
	AdminBootstrapEmail    string
	AdminBootstrapPassword string
	SMSProvider            string
	SMSAPIKey              string
	DevSMSBaseURL          string
	DevSMSAPIToken         string
	DevSMSServiceName      string
	DevSMSEnabled          bool
	DevSMSTimeoutSeconds   int
	GoogleClientIDs        []string
	GoogleJWKSURL          string
}

var insecureSecrets = map[string]bool{
	"change_me":                   true,
	"change_me_in_env":            true,
	"replace_with_32_byte_secret": true,
	"secret":                      true,
	"dev-secret":                  true,
}

func Load() (Config, error) {
	cfg := Config{
		AppEnv:                 envOr("APP_ENV", "development"),
		Port:                   envOr("PORT", "8080"),
		DatabaseURL:            strings.TrimSpace(os.Getenv("DATABASE_URL")),
		JWTSecret:              strings.TrimSpace(os.Getenv("JWT_SECRET")),
		OTPSecret:              strings.TrimSpace(os.Getenv("OTP_SECRET")),
		JWTIssuer:              envOr("JWT_ISSUER", "puldaftar-api"),
		JWTAudience:            envOr("JWT_AUDIENCE", "puldaftar-clients"),
		AccessTokenTTL:         time.Duration(envInt("ACCESS_TOKEN_TTL_MINUTES", 15)) * time.Minute,
		RefreshTokenTTL:        time.Duration(envInt("REFRESH_TOKEN_TTL_DAYS", 30)) * 24 * time.Hour,
		CORSAllowedOrigins:     splitCSV(envOr("CORS_ALLOWED_ORIGINS", "http://localhost:3000")),
		TrustedProxyCIDRs:      splitCSV(os.Getenv("TRUSTED_PROXY_CIDRS")),
		AdminBootstrapEmail:    strings.ToLower(strings.TrimSpace(os.Getenv("ADMIN_BOOTSTRAP_EMAIL"))),
		AdminBootstrapPassword: os.Getenv("ADMIN_BOOTSTRAP_PASSWORD"),
		SMSProvider:            envOr("SMS_PROVIDER", "devsms"),
		SMSAPIKey:              strings.TrimSpace(os.Getenv("SMS_API_KEY")),
		DevSMSBaseURL:          envOr("DEVSMS_BASE_URL", "https://devsms.uz/api"),
		DevSMSAPIToken:         strings.TrimSpace(os.Getenv("DEVSMS_API_TOKEN")),
		DevSMSServiceName:      envOr("DEVSMS_SERVICE_NAME", "PulDaftar"),
		DevSMSEnabled:          envBool("DEVSMS_ENABLED", true),
		DevSMSTimeoutSeconds:   envInt("DEVSMS_TIMEOUT_SECONDS", 15),
		GoogleClientIDs:        splitCSV(os.Getenv("GOOGLE_CLIENT_IDS")),
		GoogleJWKSURL:          envOr("GOOGLE_JWKS_URL", "https://www.googleapis.com/oauth2/v3/certs"),
	}
	if err := cfg.Validate(); err != nil {
		return Config{}, err
	}
	return cfg, nil
}

func (c Config) IsProduction() bool {
	return strings.EqualFold(c.AppEnv, "production") || strings.EqualFold(c.AppEnv, "prod")
}

func (c Config) Validate() error {
	if c.DatabaseURL == "" {
		return errors.New("DATABASE_URL is required")
	}
	if len(c.JWTSecret) < 32 {
		return errors.New("JWT_SECRET must be at least 32 characters")
	}
	if insecureSecrets[strings.ToLower(c.JWTSecret)] {
		return errors.New("JWT_SECRET cannot use a known insecure placeholder value")
	}
	if c.IsProduction() && c.OTPSecret == "" {
		return errors.New("production OTP_SECRET is required")
	}
	if c.OTPSecret != "" {
		if len(c.OTPSecret) < 32 {
			return errors.New("OTP_SECRET must be at least 32 characters when provided")
		}
		if insecureSecrets[strings.ToLower(c.OTPSecret)] {
			return errors.New("OTP_SECRET cannot use a known insecure placeholder value")
		}
		if c.IsProduction() && c.OTPSecret == c.JWTSecret {
			return errors.New("production OTP_SECRET must be distinct from JWT_SECRET")
		}
	}
	for _, cidr := range c.TrustedProxyCIDRs {
		if _, _, err := net.ParseCIDR(cidr); err != nil && net.ParseIP(cidr) == nil {
			return fmt.Errorf("invalid TRUSTED_PROXY_CIDRS entry: %s", cidr)
		}
	}
	if c.IsProduction() {
		if strings.Contains(strings.ToLower(c.DatabaseURL), "sslmode=disable") {
			return errors.New("production DATABASE_URL must not disable TLS (sslmode=disable)")
		}
		for _, o := range c.CORSAllowedOrigins {
			if o == "*" {
				return errors.New("production CORS_ALLOWED_ORIGINS must not contain wildcard '*'")
			}
			if strings.HasPrefix(o, "http://") {
				return fmt.Errorf("production CORS origin must use HTTPS: %s", o)
			}
		}
		if c.DevSMSEnabled && !strings.HasPrefix(strings.ToLower(c.DevSMSBaseURL), "https://") {
			return errors.New("production DEVSMS_BASE_URL must use HTTPS")
		}
	}
	if c.DevSMSTimeoutSeconds <= 0 || c.DevSMSTimeoutSeconds > 60 {
		return errors.New("DEVSMS_TIMEOUT_SECONDS must be between 1 and 60")
	}
	if len(c.DevSMSServiceName) < 2 || len(c.DevSMSServiceName) > 50 {
		return errors.New("DEVSMS_SERVICE_NAME must be between 2 and 50 characters")
	}
	if c.AccessTokenTTL <= 0 || c.RefreshTokenTTL <= 0 {
		return errors.New("token TTLs must be positive")
	}
	return nil
}

func envOr(k, fallback string) string {
	if v := strings.TrimSpace(os.Getenv(k)); v != "" {
		return v
	}
	return fallback
}

func envInt(k string, fallback int) int {
	if v := strings.TrimSpace(os.Getenv(k)); v != "" {
		if n, err := strconv.Atoi(v); err == nil {
			return n
		}
	}
	return fallback
}

func envBool(k string, fallback bool) bool {
	if v := strings.ToLower(strings.TrimSpace(os.Getenv(k))); v != "" {
		switch v {
		case "true", "1", "yes", "on":
			return true
		case "false", "0", "no", "off":
			return false
		}
	}
	return fallback
}

func splitCSV(raw string) []string {
	parts := strings.Split(raw, ",")
	out := make([]string, 0, len(parts))
	for _, p := range parts {
		if t := strings.TrimSpace(p); t != "" {
			out = append(out, t)
		}
	}
	return out
}
