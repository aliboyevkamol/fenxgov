package sms

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync"
	"testing"
	"time"
)

func newTestLogger(buf *bytes.Buffer) *slog.Logger {
	return slog.New(slog.NewJSONHandler(buf, &slog.HandlerOptions{Level: slog.LevelDebug}))
}

func TestDevSMSSendUniversalOTP_SuccessAndNoSecretLogging(t *testing.T) {
	var gotPath, gotAuth, gotIdem, gotContentType string
	var gotBody devSMSPayload

	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		gotPath = r.URL.Path
		gotAuth = r.Header.Get("Authorization")
		gotIdem = r.Header.Get("Idempotency-Key")
		gotContentType = r.Header.Get("Content-Type")
		_ = json.NewDecoder(r.Body).Decode(&gotBody)
		w.Header().Set("Content-Type", "application/json")
		w.WriteHeader(http.StatusOK)
		_, _ = w.Write([]byte(`{"success":true,"message":"SMS sent","data":{"sms_id":"dev-123","status":"queued"}}`))
	}))
	defer srv.Close()

	var logBuf bytes.Buffer
	token := "super-secret-devsms-token-value"
	otpCode := "654321"
	client, err := NewDevSMSClient(DevSMSConfig{
		BaseURL:     srv.URL + "/api",
		APIToken:    token,
		ServiceName: "PulDaftar",
		Enabled:     true,
		Timeout:     5 * time.Second,
	}, newTestLogger(&logBuf))
	if err != nil {
		t.Fatalf("unexpected init err: %v", err)
	}

	res, err := client.SendUniversalOTP(context.Background(), OTPSendRequest{
		Phone:          "998901234567",
		TemplateType:   TemplateRegistration,
		ServiceName:    "PulDaftar",
		Code:           otpCode,
		IdempotencyKey: "11111111-2222-3333-4444-555555555555",
	})
	if err != nil {
		t.Fatalf("unexpected send err: %v", err)
	}
	if gotPath != "/api/v1/sms" {
		t.Fatalf("expected /api/v1/sms, got %s", gotPath)
	}
	if gotAuth != "Bearer "+token {
		t.Fatalf("unexpected Authorization header: %s", gotAuth)
	}
	if gotContentType != "application/json" {
		t.Fatalf("unexpected Content-Type: %s", gotContentType)
	}
	if gotIdem != "11111111-2222-3333-4444-555555555555" {
		t.Fatalf("unexpected Idempotency-Key: %s", gotIdem)
	}
	if gotBody.Phone != "998901234567" || gotBody.OTP.TemplateType != 3 || gotBody.OTP.ServiceName != "PulDaftar" || gotBody.OTP.Code != otpCode {
		t.Fatalf("unexpected body: %+v", gotBody)
	}
	if res.ProviderMessageID != "dev-123" || res.Status != "queued" {
		t.Fatalf("unexpected result: %+v", res)
	}
	logs := logBuf.String()
	if strings.Contains(logs, otpCode) || strings.Contains(logs, token) {
		t.Fatalf("sensitive data leaked in logs: %s", logs)
	}
	if !strings.Contains(logs, "998***4567") {
		t.Fatalf("expected masked phone in logs: %s", logs)
	}
}

func TestDevSMSSendUniversalOTP_StatusMappings(t *testing.T) {
	cases := []struct {
		name       string
		status     int
		body       string
		retryAfter string
		wantErr    error
		wantRetry  time.Duration
	}{
		{"invalid_token_401", http.StatusUnauthorized, `{"success":false,"message":"unauthorized"}`, "", ErrInvalidToken, 0},
		{"forbidden_balance_403", http.StatusForbidden, `{"success":false,"message":"insufficient balance"}`, "", ErrForbidden, 0},
		{"processing_409", http.StatusConflict, `{"success":false,"message":"still processing"}`, "", ErrProcessing, 0},
		{"idempotency_conflict_422", http.StatusUnprocessableEntity, `{"success":false,"message":"idempotency key reused with different payload"}`, "", ErrIdempotencyConflict, 0},
		{"invalid_payload_422", http.StatusUnprocessableEntity, `{"success":false,"message":"phone format invalid"}`, "", ErrInvalidInput, 0},
		{"rate_limited_429", http.StatusTooManyRequests, `{"success":false,"message":"rate limit"}`, "12", ErrRateLimited, 12 * time.Second},
		{"unknown_502", http.StatusBadGateway, `{"success":false,"message":"bad gateway"}`, "", ErrUnknownOutcome, 0},
		{"malformed_200", http.StatusOK, `{invalid-json`, "", ErrUnknownOutcome, 0},
		{"success_false_200", http.StatusOK, `{"success":false,"message":"moderation rejected"}`, "", ErrForbidden, 0},
	}

	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			var mu sync.Mutex
			calls := 0
			srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
				mu.Lock()
				calls++
				mu.Unlock()
				if tc.retryAfter != "" {
					w.Header().Set("Retry-After", tc.retryAfter)
				}
				w.WriteHeader(tc.status)
				_, _ = w.Write([]byte(tc.body))
			}))
			defer srv.Close()

			client, err := NewDevSMSClient(DevSMSConfig{
				BaseURL:    srv.URL,
				APIToken:   "tok-123",
				Enabled:    true,
				MaxRetries: 1,
			}, nil)
			if err != nil {
				t.Fatalf("init err: %v", err)
			}
			_, err = client.SendUniversalOTP(context.Background(), OTPSendRequest{
				Phone:          "998901234567",
				TemplateType:   TemplateLogin,
				Code:           "123456",
				IdempotencyKey: "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
			})
			if !errors.Is(err, tc.wantErr) {
				t.Fatalf("expected error %v, got %v", tc.wantErr, err)
			}
			if calls != 1 {
				t.Fatalf("expected exactly 1 upstream call for %s (no blind retry), got %d", tc.name, calls)
			}
			if tc.wantRetry > 0 {
				var pe *ProviderError
				if !errors.As(err, &pe) || pe.RetryAfter != tc.wantRetry {
					t.Fatalf("expected RetryAfter=%v, got %v", tc.wantRetry, err)
				}
			}
		})
	}
}

func TestDevSMSSendUniversalOTP_Retry503UsesExactSameIdempotencyKey(t *testing.T) {
	var mu sync.Mutex
	var keys []string

	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		mu.Lock()
		keys = append(keys, r.Header.Get("Idempotency-Key"))
		call := len(keys)
		mu.Unlock()

		if call == 1 {
			w.WriteHeader(http.StatusServiceUnavailable)
			_, _ = w.Write([]byte(`{"success":false,"message":"temporary error"}`))
			return
		}
		w.WriteHeader(http.StatusOK)
		_, _ = w.Write([]byte(`{"success":true,"data":{"id":"ok-after-retry"}}`))
	}))
	defer srv.Close()

	client, err := NewDevSMSClient(DevSMSConfig{
		BaseURL:    srv.URL,
		APIToken:   "tok-xyz",
		Enabled:    true,
		MaxRetries: 1,
	}, nil)
	if err != nil {
		t.Fatalf("init err: %v", err)
	}
	const wantKey = "12345678-1234-1234-1234-123456789012"
	res, err := client.SendUniversalOTP(context.Background(), OTPSendRequest{
		Phone:          "998901234567",
		TemplateType:   TemplatePasswordReset,
		Code:           "987654",
		IdempotencyKey: wantKey,
	})
	if err != nil {
		t.Fatalf("expected retry success, got err: %v", err)
	}
	if len(keys) != 2 || keys[0] != wantKey || keys[1] != wantKey {
		t.Fatalf("expected 2 calls with identical idempotency key, got %v", keys)
	}
	if res.ProviderMessageID != "ok-after-retry" {
		t.Fatalf("unexpected msg id: %s", res.ProviderMessageID)
	}
}

func TestDevSMSSendUniversalOTP_TimeoutReturnsUnknownOutcome(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		time.Sleep(150 * time.Millisecond)
		w.WriteHeader(http.StatusOK)
	}))
	defer srv.Close()

	client, err := NewDevSMSClient(DevSMSConfig{
		BaseURL:    srv.URL,
		APIToken:   "tok-xyz",
		Enabled:    true,
		Timeout:    40 * time.Millisecond,
		MaxRetries: 1,
	}, nil)
	if err != nil {
		t.Fatalf("init err: %v", err)
	}
	_, err = client.SendUniversalOTP(context.Background(), OTPSendRequest{
		Phone:          "998901234567",
		TemplateType:   TemplateConfirmAction,
		Code:           "445566",
		IdempotencyKey: "99999999-8888-7777-6666-555555555555",
	})
	if !errors.Is(err, ErrUnknownOutcome) {
		t.Fatalf("expected ErrUnknownOutcome on timeout, got %v", err)
	}
}

func TestDevSMSSendUniversalOTP_UnconfiguredAndValidation(t *testing.T) {
	client, err := NewDevSMSClient(DevSMSConfig{
		BaseURL: "https://devsms.uz/api",
		Enabled: false,
	}, nil)
	if err != nil {
		t.Fatalf("init err: %v", err)
	}
	_, err = client.SendUniversalOTP(context.Background(), OTPSendRequest{
		Phone:          "998901234567",
		TemplateType:   TemplateLogin,
		Code:           "123456",
		IdempotencyKey: "11111111-1111-1111-1111-111111111111",
	})
	if !errors.Is(err, ErrNotConfigured) {
		t.Fatalf("expected ErrNotConfigured, got %v", err)
	}

	configured, _ := NewDevSMSClient(DevSMSConfig{
		BaseURL:  "https://devsms.uz/api",
		APIToken: "tok",
		Enabled:  true,
	}, nil)
	if _, err := configured.SendUniversalOTP(context.Background(), OTPSendRequest{
		Phone:          "+998901234567", // '+' rejected
		TemplateType:   TemplateLogin,
		Code:           "123456",
		IdempotencyKey: "11111111-1111-1111-1111-111111111111",
	}); !errors.Is(err, ErrInvalidInput) {
		t.Fatalf("expected ErrInvalidInput for '+' phone, got %v", err)
	}
	if _, err := configured.SendUniversalOTP(context.Background(), OTPSendRequest{
		Phone:          "998901234567",
		TemplateType:   TemplateType(9),
		Code:           "123456",
		IdempotencyKey: "11111111-1111-1111-1111-111111111111",
	}); !errors.Is(err, ErrInvalidInput) {
		t.Fatalf("expected ErrInvalidInput for invalid template type, got %v", err)
	}
	if _, err := configured.SendUniversalOTP(context.Background(), OTPSendRequest{
		Phone:          "998901234567",
		TemplateType:   TemplateLogin,
		Code:           "12AB",
		IdempotencyKey: "11111111-1111-1111-1111-111111111111",
	}); !errors.Is(err, ErrInvalidInput) {
		t.Fatalf("expected ErrInvalidInput for non-digit code, got %v", err)
	}
}
