package auth

import (
	"testing"
	"time"
)

func TestPasswordHashAndVerify(t *testing.T) {
	hash, err := HashPassword("strong-pass-123")
	if err != nil {
		t.Fatalf("HashPassword failed: %v", err)
	}
	if !VerifyPassword("strong-pass-123", hash) {
		t.Fatal("expected valid password to verify")
	}
	if VerifyPassword("wrong-pass", hash) {
		t.Fatal("expected invalid password to fail")
	}
}

func TestNormalizeContacts(t *testing.T) {
	if got := NormalizePhone(" +998 (90) 123-45-67 "); got != "+998901234567" {
		t.Fatalf("unexpected normalized phone: %q", got)
	}
	if got := NormalizeEmail("  User@Example.COM "); got != "user@example.com" {
		t.Fatalf("unexpected normalized email: %q", got)
	}
}

func TestJWTSignVerifyAndRejectWrongType(t *testing.T) {
	secret := []byte("0123456789abcdef0123456789abcdef")
	now := time.Now().UTC().Unix()
	tok, err := SignJWT(secret, Claims{
		Issuer:    "puldaftar-api",
		Audience:  "puldaftar-clients",
		Subject:   "user-1",
		SessionID: "sess-1",
		TokenType: "user",
		IssuedAt:  now,
		ExpiresAt: now + 300,
	})
	if err != nil {
		t.Fatalf("SignJWT failed: %v", err)
	}
	if _, err := VerifyJWT(secret, tok, "puldaftar-api", "puldaftar-clients", "user"); err != nil {
		t.Fatalf("VerifyJWT rejected valid token: %v", err)
	}
	if _, err := VerifyJWT(secret, tok, "puldaftar-api", "puldaftar-clients", "admin"); err == nil {
		t.Fatal("expected user token to be rejected for admin tokenType")
	}
	if _, err := VerifyJWT([]byte("wrong-secret-0123456789abcdef012"), tok, "puldaftar-api", "puldaftar-clients", "user"); err == nil {
		t.Fatal("expected token signed with different secret to be rejected")
	}
}

func TestExpiredJWT(t *testing.T) {
	secret := []byte("0123456789abcdef0123456789abcdef")
	now := time.Now().UTC().Unix()
	tok, err := SignJWT(secret, Claims{
		Issuer:    "puldaftar-api",
		Audience:  "puldaftar-clients",
		Subject:   "user-1",
		SessionID: "sess-1",
		TokenType: "user",
		IssuedAt:  now - 600,
		ExpiresAt: now - 10,
	})
	if err != nil {
		t.Fatalf("SignJWT failed: %v", err)
	}
	if _, err := VerifyJWT(secret, tok, "puldaftar-api", "puldaftar-clients", "user"); err != ErrExpiredToken {
		t.Fatalf("expected ErrExpiredToken, got %v", err)
	}
}
