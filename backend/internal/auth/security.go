package auth

import (
	"crypto/aes"
	"crypto/cipher"
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha256"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"math/big"
	"strings"
	"time"

	"golang.org/x/crypto/bcrypt"
)

const bcryptCost = 12

type Claims struct {
	Issuer    string `json:"iss"`
	Audience  string `json:"aud"`
	Subject   string `json:"sub"`
	SessionID string `json:"sid"`
	TokenType string `json:"typ"` // "user" or "admin"
	Role      string `json:"role,omitempty"`
	IssuedAt  int64  `json:"iat"`
	ExpiresAt int64  `json:"exp"`
}

var (
	ErrInvalidToken = errors.New("invalid token")
	ErrExpiredToken = errors.New("token expired")
)

func HashPassword(password string) (string, error) {
	if len(password) < 6 {
		return "", errors.New("password must be at least 6 characters")
	}
	b, err := bcrypt.GenerateFromPassword([]byte(password), bcryptCost)
	if err != nil {
		return "", err
	}
	return string(b), nil
}

func VerifyPassword(password, hash string) bool {
	if password == "" || hash == "" {
		return false
	}
	return bcrypt.CompareHashAndPassword([]byte(hash), []byte(password)) == nil
}

func GenerateOpaqueToken(numBytes int) (string, error) {
	buf := make([]byte, numBytes)
	if _, err := rand.Read(buf); err != nil {
		return "", err
	}
	return base64.RawURLEncoding.EncodeToString(buf), nil
}

func HashTokenSHA256(token string) string {
	sum := sha256.Sum256([]byte(token))
	return hex.EncodeToString(sum[:])
}

func GenerateOTPCode() (string, error) {
	n, err := rand.Int(rand.Reader, big.NewInt(900000))
	if err != nil {
		return "", err
	}
	return fmt.Sprintf("%06d", n.Int64()+100000), nil
}

// HashOTPCode produces a domain-separated HMAC-SHA256 bound to normalized phone digits and purpose.
func HashOTPCode(secret, phoneDigits, purpose, code string) string {
	keyMac := hmac.New(sha256.New, []byte(secret))
	keyMac.Write([]byte("puldaftar-otp-v1"))
	derivedKey := keyMac.Sum(nil)

	mac := hmac.New(sha256.New, derivedKey)
	mac.Write([]byte(strings.ToUpper(strings.TrimSpace(purpose))))
	mac.Write([]byte(":"))
	mac.Write([]byte(strings.TrimSpace(phoneDigits)))
	mac.Write([]byte(":"))
	mac.Write([]byte(strings.TrimSpace(code)))
	return hex.EncodeToString(mac.Sum(nil))
}

// VerifyOTPCode compares HMAC-SHA256 digests in constant time.
func VerifyOTPCode(secret, phoneDigits, purpose, code, expectedHex string) bool {
	if secret == "" || phoneDigits == "" || purpose == "" || code == "" || expectedHex == "" {
		return false
	}
	got := HashOTPCode(secret, phoneDigits, purpose, code)
	return hmac.Equal([]byte(got), []byte(expectedHex))
}

func derivePendingOTPKey(secret string) []byte {
	mac := hmac.New(sha256.New, []byte(secret))
	mac.Write([]byte("puldaftar-otp-pending-v1"))
	return mac.Sum(nil) // 32 bytes for AES-256
}

// EncryptPendingOTPCode encrypts an OTP code with AES-256-GCM so an ambiguous DevSMS
// request can be retried with the exact same payload and Idempotency-Key.
// The column is cleared immediately once sent_at or invalidated_at is recorded.
func EncryptPendingOTPCode(secret, phoneDigits, purpose, code string) (string, error) {
	if secret == "" || phoneDigits == "" || purpose == "" || code == "" {
		return "", errors.New("missing input for pending otp encryption")
	}
	block, err := aes.NewCipher(derivePendingOTPKey(secret))
	if err != nil {
		return "", err
	}
	gcm, err := cipher.NewGCM(block)
	if err != nil {
		return "", err
	}
	nonce := make([]byte, gcm.NonceSize())
	if _, err := rand.Read(nonce); err != nil {
		return "", err
	}
	aad := []byte(strings.ToUpper(strings.TrimSpace(purpose)) + ":" + strings.TrimSpace(phoneDigits))
	sealed := gcm.Seal(nonce, nonce, []byte(strings.TrimSpace(code)), aad)
	return base64.RawURLEncoding.EncodeToString(sealed), nil
}

// DecryptPendingOTPCode decrypts a pending OTP code bound to (phoneDigits, purpose) via GCM AAD.
func DecryptPendingOTPCode(secret, phoneDigits, purpose, encoded string) (string, error) {
	if secret == "" || phoneDigits == "" || purpose == "" || encoded == "" {
		return "", errors.New("missing input for pending otp decryption")
	}
	raw, err := base64.RawURLEncoding.DecodeString(encoded)
	if err != nil {
		return "", err
	}
	block, err := aes.NewCipher(derivePendingOTPKey(secret))
	if err != nil {
		return "", err
	}
	gcm, err := cipher.NewGCM(block)
	if err != nil {
		return "", err
	}
	if len(raw) < gcm.NonceSize()+gcm.Overhead() {
		return "", errors.New("invalid encrypted pending otp payload")
	}
	nonce, ciphertext := raw[:gcm.NonceSize()], raw[gcm.NonceSize():]
	aad := []byte(strings.ToUpper(strings.TrimSpace(purpose)) + ":" + strings.TrimSpace(phoneDigits))
	plain, err := gcm.Open(nil, nonce, ciphertext, aad)
	if err != nil {
		return "", err
	}
	return string(plain), nil
}

func NormalizePhoneDigits(phone string) string {
	var b strings.Builder
	for _, r := range strings.TrimSpace(phone) {
		if r >= '0' && r <= '9' {
			b.WriteRune(r)
		}
	}
	digits := b.String()
	// Normalize 9-digit local Uzbekistan numbers (e.g. 901234567 -> 998901234567)
	if len(digits) == 9 {
		digits = "998" + digits
	}
	return digits
}

func NormalizePhone(phone string) string {
	digits := NormalizePhoneDigits(phone)
	if digits == "" {
		return ""
	}
	return "+" + digits
}

func NormalizeEmail(email string) string {
	return strings.ToLower(strings.TrimSpace(email))
}

func SignJWT(secret []byte, claims Claims) (string, error) {
	header := `{"alg":"HS256","typ":"JWT"}`
	payload, err := json.Marshal(claims)
	if err != nil {
		return "", err
	}
	enc := base64.RawURLEncoding
	unsigned := enc.EncodeToString([]byte(header)) + "." + enc.EncodeToString(payload)
	mac := hmac.New(sha256.New, secret)
	mac.Write([]byte(unsigned))
	sig := enc.EncodeToString(mac.Sum(nil))
	return unsigned + "." + sig, nil
}

func VerifyJWT(secret []byte, token, expectedIssuer, expectedAudience, expectedType string) (Claims, error) {
	parts := strings.Split(token, ".")
	if len(parts) != 3 {
		return Claims{}, ErrInvalidToken
	}
	var hdr struct {
		Alg string `json:"alg"`
		Typ string `json:"typ"`
	}
	hdrBytes, err := base64.RawURLEncoding.DecodeString(parts[0])
	if err != nil || json.Unmarshal(hdrBytes, &hdr) != nil || hdr.Alg != "HS256" {
		return Claims{}, ErrInvalidToken
	}
	unsigned := parts[0] + "." + parts[1]
	mac := hmac.New(sha256.New, secret)
	mac.Write([]byte(unsigned))
	expectedSig := base64.RawURLEncoding.EncodeToString(mac.Sum(nil))
	if !hmac.Equal([]byte(parts[2]), []byte(expectedSig)) {
		return Claims{}, ErrInvalidToken
	}
	payloadBytes, err := base64.RawURLEncoding.DecodeString(parts[1])
	if err != nil {
		return Claims{}, ErrInvalidToken
	}
	var claims Claims
	if err := json.Unmarshal(payloadBytes, &claims); err != nil {
		return Claims{}, ErrInvalidToken
	}
	now := time.Now().UTC().Unix()
	if claims.ExpiresAt <= now {
		return Claims{}, ErrExpiredToken
	}
	if claims.Issuer != expectedIssuer || claims.Audience != expectedAudience || claims.TokenType != expectedType {
		return Claims{}, ErrInvalidToken
	}
	if claims.Subject == "" || claims.SessionID == "" {
		return Claims{}, ErrInvalidToken
	}
	return claims, nil
}
