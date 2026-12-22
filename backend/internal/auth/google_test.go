package auth

import (
	"context"
	"crypto"
	"crypto/rand"
	"crypto/rsa"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"errors"
	"math/big"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"
)

func makeTestRSAKey(t *testing.T) (*rsa.PrivateKey, string, string) {
	t.Helper()
	priv, err := rsa.GenerateKey(rand.Reader, 2048)
	if err != nil {
		t.Fatalf("generate rsa key: %v", err)
	}
	n := base64.RawURLEncoding.EncodeToString(priv.PublicKey.N.Bytes())
	e := base64.RawURLEncoding.EncodeToString(big.NewInt(int64(priv.PublicKey.E)).Bytes())
	return priv, n, e
}

func signRS256Token(t *testing.T, priv *rsa.PrivateKey, kid string, claims map[string]any) string {
	t.Helper()
	hdrBytes, _ := json.Marshal(map[string]any{"alg": "RS256", "kid": kid, "typ": "JWT"})
	payBytes, _ := json.Marshal(claims)
	enc := base64.RawURLEncoding
	unsigned := enc.EncodeToString(hdrBytes) + "." + enc.EncodeToString(payBytes)
	digest := sha256.Sum256([]byte(unsigned))
	sig, err := rsa.SignPKCS1v15(rand.Reader, priv, crypto.SHA256, digest[:])
	if err != nil {
		t.Fatalf("sign rs256: %v", err)
	}
	return unsigned + "." + enc.EncodeToString(sig)
}

func TestGoogleJWKSVerifier(t *testing.T) {
	priv, n, e := makeTestRSAKey(t)
	otherPriv, _, _ := makeTestRSAKey(t)
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Cache-Control", "public, max-age=3600")
		_ = json.NewEncoder(w).Encode(map[string]any{
			"keys": []map[string]string{
				{"kty": "RSA", "kid": "kid-1", "use": "sig", "alg": "RS256", "n": n, "e": e},
			},
		})
	}))
	defer srv.Close()

	const clientID = "test-web-client.apps.googleusercontent.com"
	verifier := NewGoogleJWKSVerifier(srv.URL, []string{clientID})
	now := time.Now().UTC()

	t.Run("valid token passes verification", func(t *testing.T) {
		tok := signRS256Token(t, priv, "kid-1", map[string]any{
			"iss":            "https://accounts.google.com",
			"aud":            clientID,
			"sub":            "google-sub-123",
			"email":          "USER@Example.com",
			"email_verified": true,
			"name":           "Test User",
			"nonce":          "nonce-abc",
			"iat":            now.Unix(),
			"exp":            now.Add(time.Hour).Unix(),
		})
		id, err := verifier.Verify(context.Background(), tok, "nonce-abc")
		if err != nil {
			t.Fatalf("expected valid token, got error: %v", err)
		}
		if id.Subject != "google-sub-123" || id.Email != "user@example.com" || !id.EmailVerified {
			t.Fatalf("unexpected identity parsed: %+v", id)
		}
	})

	t.Run("rejects wrong signature", func(t *testing.T) {
		tok := signRS256Token(t, otherPriv, "kid-1", map[string]any{
			"iss": "https://accounts.google.com", "aud": clientID, "sub": "sub",
			"email": "user@example.com", "email_verified": true,
			"iat": now.Unix(), "exp": now.Add(time.Hour).Unix(),
		})
		if _, err := verifier.Verify(context.Background(), tok, ""); !errors.Is(err, ErrGoogleTokenInvalid) {
			t.Fatalf("expected ErrGoogleTokenInvalid, got %v", err)
		}
	})

	t.Run("rejects wrong audience", func(t *testing.T) {
		tok := signRS256Token(t, priv, "kid-1", map[string]any{
			"iss": "https://accounts.google.com", "aud": "evil-client.apps.googleusercontent.com", "sub": "sub",
			"email": "user@example.com", "email_verified": true,
			"iat": now.Unix(), "exp": now.Add(time.Hour).Unix(),
		})
		if _, err := verifier.Verify(context.Background(), tok, ""); !errors.Is(err, ErrGoogleTokenInvalid) {
			t.Fatalf("expected ErrGoogleTokenInvalid for bad aud, got %v", err)
		}
	})

	t.Run("rejects wrong issuer", func(t *testing.T) {
		tok := signRS256Token(t, priv, "kid-1", map[string]any{
			"iss": "https://evil.example.com", "aud": clientID, "sub": "sub",
			"email": "user@example.com", "email_verified": true,
			"iat": now.Unix(), "exp": now.Add(time.Hour).Unix(),
		})
		if _, err := verifier.Verify(context.Background(), tok, ""); !errors.Is(err, ErrGoogleTokenInvalid) {
			t.Fatalf("expected ErrGoogleTokenInvalid for bad iss, got %v", err)
		}
	})

	t.Run("rejects expired token", func(t *testing.T) {
		tok := signRS256Token(t, priv, "kid-1", map[string]any{
			"iss": "https://accounts.google.com", "aud": clientID, "sub": "sub",
			"email": "user@example.com", "email_verified": true,
			"iat": now.Add(-2 * time.Hour).Unix(), "exp": now.Add(-10 * time.Minute).Unix(),
		})
		if _, err := verifier.Verify(context.Background(), tok, ""); !errors.Is(err, ErrGoogleTokenInvalid) {
			t.Fatalf("expected ErrGoogleTokenInvalid for expired token, got %v", err)
		}
	})

	t.Run("rejects unverified email", func(t *testing.T) {
		tok := signRS256Token(t, priv, "kid-1", map[string]any{
			"iss": "https://accounts.google.com", "aud": clientID, "sub": "sub",
			"email": "user@example.com", "email_verified": false,
			"iat": now.Unix(), "exp": now.Add(time.Hour).Unix(),
		})
		if _, err := verifier.Verify(context.Background(), tok, ""); !errors.Is(err, ErrGoogleEmailNotVerified) {
			t.Fatalf("expected ErrGoogleEmailNotVerified, got %v", err)
		}
	})

	t.Run("rejects nonce mismatch", func(t *testing.T) {
		tok := signRS256Token(t, priv, "kid-1", map[string]any{
			"iss": "https://accounts.google.com", "aud": clientID, "sub": "sub",
			"email": "user@example.com", "email_verified": true, "nonce": "nonce-1",
			"iat": now.Unix(), "exp": now.Add(time.Hour).Unix(),
		})
		if _, err := verifier.Verify(context.Background(), tok, "nonce-2"); !errors.Is(err, ErrGoogleTokenInvalid) {
			t.Fatalf("expected ErrGoogleTokenInvalid for nonce mismatch, got %v", err)
		}
	})

	t.Run("rejects unconfigured verifier", func(t *testing.T) {
		unconf := NewGoogleJWKSVerifier(srv.URL, nil)
		if _, err := unconf.Verify(context.Background(), "a.b.c", ""); !errors.Is(err, ErrGoogleNotConfigured) {
			t.Fatalf("expected ErrGoogleNotConfigured, got %v", err)
		}
	})
}

func TestVerifyPasswordRejectsEmpty(t *testing.T) {
	if VerifyPassword("", "$2a$12$something") {
		t.Fatal("empty password must never verify")
	}
	if VerifyPassword("secret123", "") {
		t.Fatal("empty hash (Google-only account) must never verify via password login")
	}
}
