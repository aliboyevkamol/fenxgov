package auth

import (
	"context"
	"crypto"
	"crypto/rsa"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"math/big"
	"net/http"
	"strconv"
	"strings"
	"sync"
	"time"
)

var (
	ErrGoogleNotConfigured    = errors.New("google authentication is not configured on server")
	ErrGoogleTokenInvalid     = errors.New("invalid google id token")
	ErrGoogleEmailNotVerified = errors.New("google account email is not verified")
	ErrGoogleEmailConflict    = errors.New("an account with this email already exists; sign in with your password and link Google in Security settings")
)

type GoogleIdentity struct {
	Subject       string
	Email         string
	EmailVerified bool
	Name          string
	Nonce         string
}

type GoogleTokenVerifier interface {
	Verify(ctx context.Context, idToken, expectedNonce string) (GoogleIdentity, error)
}

type jwksResponse struct {
	Keys []jwkKey `json:"keys"`
}

type jwkKey struct {
	Kty string `json:"kty"`
	Kid string `json:"kid"`
	Use string `json:"use"`
	Alg string `json:"alg"`
	N   string `json:"n"`
	E   string `json:"e"`
}

// GoogleJWKSVerifier verifies Google Sign-In RS256 ID tokens cryptographically against Google's JWKS.
// Zero third-party dependencies — uses Go standard library crypto/rsa and crypto/sha256.
type GoogleJWKSVerifier struct {
	jwksURL   string
	clientIDs map[string]bool
	client    *http.Client
	nowFn     func() time.Time

	mu        sync.RWMutex
	keys      map[string]*rsa.PublicKey
	expiresAt time.Time
}

func NewGoogleJWKSVerifier(jwksURL string, allowedClientIDs []string) *GoogleJWKSVerifier {
	if strings.TrimSpace(jwksURL) == "" {
		jwksURL = "https://www.googleapis.com/oauth2/v3/certs"
	}
	aud := make(map[string]bool, len(allowedClientIDs))
	for _, id := range allowedClientIDs {
		if t := strings.TrimSpace(id); t != "" {
			aud[t] = true
		}
	}
	return &GoogleJWKSVerifier{
		jwksURL:   jwksURL,
		clientIDs: aud,
		client:    &http.Client{Timeout: 8 * time.Second},
		nowFn:     func() time.Time { return time.Now().UTC() },
		keys:      make(map[string]*rsa.PublicKey),
	}
}

func (v *GoogleJWKSVerifier) Configured() bool {
	return len(v.clientIDs) > 0
}

func (v *GoogleJWKSVerifier) Verify(ctx context.Context, idToken, expectedNonce string) (GoogleIdentity, error) {
	if !v.Configured() {
		return GoogleIdentity{}, ErrGoogleNotConfigured
	}
	parts := strings.Split(strings.TrimSpace(idToken), ".")
	if len(parts) != 3 {
		return GoogleIdentity{}, ErrGoogleTokenInvalid
	}

	hdrBytes, err := base64.RawURLEncoding.DecodeString(parts[0])
	if err != nil {
		return GoogleIdentity{}, ErrGoogleTokenInvalid
	}
	var hdr struct {
		Alg string `json:"alg"`
		Kid string `json:"kid"`
		Typ string `json:"typ"`
	}
	if err := json.Unmarshal(hdrBytes, &hdr); err != nil {
		return GoogleIdentity{}, ErrGoogleTokenInvalid
	}
	if hdr.Alg != "RS256" || strings.TrimSpace(hdr.Kid) == "" {
		return GoogleIdentity{}, ErrGoogleTokenInvalid
	}

	pubKey, err := v.getPublicKey(ctx, hdr.Kid)
	if err != nil {
		return GoogleIdentity{}, err
	}

	sigBytes, err := base64.RawURLEncoding.DecodeString(parts[2])
	if err != nil {
		return GoogleIdentity{}, ErrGoogleTokenInvalid
	}
	signed := []byte(parts[0] + "." + parts[1])
	digest := sha256.Sum256(signed)
	if err := rsa.VerifyPKCS1v15(pubKey, crypto.SHA256, digest[:], sigBytes); err != nil {
		return GoogleIdentity{}, ErrGoogleTokenInvalid
	}

	payloadBytes, err := base64.RawURLEncoding.DecodeString(parts[1])
	if err != nil {
		return GoogleIdentity{}, ErrGoogleTokenInvalid
	}
	var claims struct {
		Issuer        string `json:"iss"`
		Audience      string `json:"aud"`
		AZP           string `json:"azp"`
		Subject       string `json:"sub"`
		Email         string `json:"email"`
		EmailVerified bool   `json:"email_verified"`
		Name          string `json:"name"`
		Nonce         string `json:"nonce"`
		IssuedAt      int64  `json:"iat"`
		ExpiresAt     int64  `json:"exp"`
	}
	if err := json.Unmarshal(payloadBytes, &claims); err != nil {
		return GoogleIdentity{}, ErrGoogleTokenInvalid
	}

	// Strictly validate issuer
	if claims.Issuer != "https://accounts.google.com" && claims.Issuer != "accounts.google.com" {
		return GoogleIdentity{}, fmt.Errorf("%w: invalid issuer", ErrGoogleTokenInvalid)
	}
	// Strictly validate audience against configured Web/Android OAuth Client IDs
	if !v.clientIDs[claims.Audience] {
		return GoogleIdentity{}, fmt.Errorf("%w: invalid audience", ErrGoogleTokenInvalid)
	}
	// Strictly validate expiration and issued-at (allow small 60s clock skew)
	nowUnix := v.nowFn().Unix()
	if claims.ExpiresAt <= nowUnix-60 {
		return GoogleIdentity{}, fmt.Errorf("%w: token expired", ErrGoogleTokenInvalid)
	}
	if claims.IssuedAt > nowUnix+300 {
		return GoogleIdentity{}, fmt.Errorf("%w: token issued in future", ErrGoogleTokenInvalid)
	}
	if strings.TrimSpace(claims.Subject) == "" {
		return GoogleIdentity{}, fmt.Errorf("%w: missing subject", ErrGoogleTokenInvalid)
	}
	if expectedNonce != "" && claims.Nonce != expectedNonce {
		return GoogleIdentity{}, fmt.Errorf("%w: nonce mismatch", ErrGoogleTokenInvalid)
	}
	email := NormalizeEmail(claims.Email)
	if email == "" || !claims.EmailVerified {
		return GoogleIdentity{}, ErrGoogleEmailNotVerified
	}

	return GoogleIdentity{
		Subject:       claims.Subject,
		Email:         email,
		EmailVerified: claims.EmailVerified,
		Name:          strings.TrimSpace(claims.Name),
		Nonce:         claims.Nonce,
	}, nil
}

func (v *GoogleJWKSVerifier) getPublicKey(ctx context.Context, kid string) (*rsa.PublicKey, error) {
	now := v.nowFn()
	v.mu.RLock()
	if now.Before(v.expiresAt) {
		if key, ok := v.keys[kid]; ok {
			v.mu.RUnlock()
			return key, nil
		}
	}
	v.mu.RUnlock()

	if err := v.refreshKeys(ctx); err != nil {
		return nil, err
	}

	v.mu.RLock()
	defer v.mu.RUnlock()
	key, ok := v.keys[kid]
	if !ok {
		return nil, fmt.Errorf("%w: unknown signing key", ErrGoogleTokenInvalid)
	}
	return key, nil
}

func (v *GoogleJWKSVerifier) refreshKeys(ctx context.Context) error {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, v.jwksURL, nil)
	if err != nil {
		return err
	}
	resp, err := v.client.Do(req)
	if err != nil {
		return fmt.Errorf("failed to fetch google JWKS: %w", err)
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		return fmt.Errorf("google JWKS returned HTTP %d", resp.StatusCode)
	}
	var doc jwksResponse
	if err := json.NewDecoder(resp.Body).Decode(&doc); err != nil {
		return fmt.Errorf("failed to decode google JWKS: %w", err)
	}
	parsed := make(map[string]*rsa.PublicKey, len(doc.Keys))
	for _, k := range doc.Keys {
		if k.Kty != "RSA" || k.Kid == "" || k.N == "" || k.E == "" {
			continue
		}
		nb, err := base64.RawURLEncoding.DecodeString(k.N)
		if err != nil {
			continue
		}
		eb, err := base64.RawURLEncoding.DecodeString(k.E)
		if err != nil {
			continue
		}
		var eInt int
		for _, b := range eb {
			eInt = (eInt << 8) | int(b)
		}
		if eInt <= 1 {
			continue
		}
		parsed[k.Kid] = &rsa.PublicKey{
			N: new(big.Int).SetBytes(nb),
			E: eInt,
		}
	}
	if len(parsed) == 0 {
		return errors.New("no valid RSA keys in google JWKS")
	}

	ttl := parseCacheMaxAge(resp.Header.Get("Cache-Control"))
	if ttl <= 0 {
		ttl = 1 * time.Hour
	}
	if ttl > 6*time.Hour {
		ttl = 6 * time.Hour
	}

	v.mu.Lock()
	v.keys = parsed
	v.expiresAt = v.nowFn().Add(ttl)
	v.mu.Unlock()
	return nil
}

func parseCacheMaxAge(header string) time.Duration {
	for _, part := range strings.Split(header, ",") {
		p := strings.TrimSpace(part)
		if strings.HasPrefix(strings.ToLower(p), "max-age=") {
			val := strings.TrimPrefix(strings.ToLower(p), "max-age=")
			if secs, err := strconv.Atoi(val); err == nil && secs > 0 {
				return time.Duration(secs) * time.Second
			}
		}
	}
	return 0
}
