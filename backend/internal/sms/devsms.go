package sms

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"log/slog"
	"net/http"
	"net/url"
	"regexp"
	"strconv"
	"strings"
	"time"
)

var (
	rePhoneDigits = regexp.MustCompile(`^[0-9]{9,15}$`)
	reOTPCode     = regexp.MustCompile(`^[0-9]{4,8}$`)
	reServiceName = regexp.MustCompile(`^[A-Za-z0-9 _.-]{2,50}$`)
)

type DevSMSConfig struct {
	BaseURL     string
	APIToken    string
	ServiceName string
	Enabled     bool
	Timeout     time.Duration
	MaxRetries  int // Additional retries on HTTP 503 with the SAME idempotency key
}

type DevSMSClient struct {
	cfg        DevSMSConfig
	endpoint   string
	httpClient *http.Client
	logger     *slog.Logger
}

func NewDevSMSClient(cfg DevSMSConfig, logger *slog.Logger) (*DevSMSClient, error) {
	if logger == nil {
		logger = slog.New(slog.NewJSONHandler(io.Discard, nil))
	}
	base := strings.TrimSpace(cfg.BaseURL)
	if base == "" {
		base = "https://devsms.uz/api"
	}
	parsed, err := url.Parse(base)
	if err != nil || (parsed.Scheme != "http" && parsed.Scheme != "https") || parsed.Host == "" {
		return nil, fmt.Errorf("%w: invalid DEVSMS_BASE_URL", ErrInvalidInput)
	}
	svcName := strings.TrimSpace(cfg.ServiceName)
	if svcName == "" {
		svcName = "PulDaftar"
	}
	if !reServiceName.MatchString(svcName) {
		return nil, fmt.Errorf("%w: DEVSMS_SERVICE_NAME must be 2-50 safe characters", ErrInvalidInput)
	}
	timeout := cfg.Timeout
	if timeout <= 0 {
		timeout = 15 * time.Second
	}
	maxRetries := cfg.MaxRetries
	if maxRetries < 0 {
		maxRetries = 0
	}
	if maxRetries > 2 {
		maxRetries = 2
	}
	cfg.BaseURL = strings.TrimRight(base, "/")
	cfg.ServiceName = svcName
	cfg.Timeout = timeout
	cfg.MaxRetries = maxRetries

	endpoint := cfg.BaseURL
	switch {
	case strings.HasSuffix(endpoint, "/v1/sms"):
		// already exact endpoint
	default:
		endpoint += "/v1/sms"
	}

	return &DevSMSClient{
		cfg:      cfg,
		endpoint: endpoint,
		httpClient: &http.Client{
			Timeout: timeout,
		},
		logger: logger,
	}, nil
}

func (c *DevSMSClient) Name() string {
	return "devsms"
}

func (c *DevSMSClient) IsConfigured() bool {
	return c != nil && c.cfg.Enabled && strings.TrimSpace(c.cfg.APIToken) != ""
}

type devSMSPayload struct {
	Phone string       `json:"phone"`
	OTP   devSMSOTPReq `json:"otp"`
}

type devSMSOTPReq struct {
	TemplateType int    `json:"template_type"`
	ServiceName  string `json:"service_name"`
	Code         string `json:"code"`
}

type devSMSResponse struct {
	Success *bool           `json:"success"`
	Message string          `json:"message"`
	Error   json.RawMessage `json:"error"`
	Data    json.RawMessage `json:"data"`
}

func (c *DevSMSClient) SendUniversalOTP(ctx context.Context, req OTPSendRequest) (OTPSendResult, error) {
	if !c.IsConfigured() {
		return OTPSendResult{}, ErrNotConfigured
	}
	phone := strings.TrimSpace(req.Phone)
	if !rePhoneDigits.MatchString(phone) {
		return OTPSendResult{}, fmt.Errorf("%w: phone must be 9-15 digits without '+'", ErrInvalidInput)
	}
	if !req.TemplateType.Valid() {
		return OTPSendResult{}, fmt.Errorf("%w: template_type must be 1..4", ErrInvalidInput)
	}
	svcName := strings.TrimSpace(req.ServiceName)
	if svcName == "" {
		svcName = c.cfg.ServiceName
	}
	if !reServiceName.MatchString(svcName) {
		return OTPSendResult{}, fmt.Errorf("%w: service_name must be 2-50 safe characters", ErrInvalidInput)
	}
	code := strings.TrimSpace(req.Code)
	if !reOTPCode.MatchString(code) {
		return OTPSendResult{}, fmt.Errorf("%w: otp code must be 4-8 digits", ErrInvalidInput)
	}
	idemKey := strings.TrimSpace(req.IdempotencyKey)
	if len(idemKey) < 8 || len(idemKey) > 80 {
		return OTPSendResult{}, fmt.Errorf("%w: valid Idempotency-Key is required", ErrInvalidInput)
	}

	bodyBytes, err := json.Marshal(devSMSPayload{
		Phone: phone,
		OTP: devSMSOTPReq{
			TemplateType: int(req.TemplateType),
			ServiceName:  svcName,
			Code:         code,
		},
	})
	if err != nil {
		return OTPSendResult{}, fmt.Errorf("%w: marshal request failed", ErrInvalidInput)
	}

	var lastErr error
	attempts := 1 + c.cfg.MaxRetries
	for attempt := 0; attempt < attempts; attempt++ {
		res, retryable, retryAfter, sendErr := c.doSendOnce(ctx, phone, req.TemplateType, idemKey, bodyBytes, attempt+1)
		if sendErr == nil {
			return res, nil
		}
		lastErr = sendErr
		if !retryable || attempt == attempts-1 {
			return OTPSendResult{
				Provider:       c.Name(),
				IdempotencyKey: idemKey,
			}, lastErr
		}
		wait := retryAfter
		if wait <= 0 {
			wait = time.Duration(attempt+1) * 350 * time.Millisecond
		}
		if wait > 2*time.Second {
			// Do not block HTTP request handlers for long Retry-After windows.
			return OTPSendResult{
				Provider:       c.Name(),
				IdempotencyKey: idemKey,
			}, lastErr
		}
		timer := time.NewTimer(wait)
		select {
		case <-ctx.Done():
			timer.Stop()
			return OTPSendResult{Provider: c.Name(), IdempotencyKey: idemKey}, &ProviderError{
				Sentinel: ErrUnknownOutcome,
				Detail:   "request canceled while waiting to retry",
			}
		case <-timer.C:
		}
	}
	return OTPSendResult{Provider: c.Name(), IdempotencyKey: idemKey}, lastErr
}

func (c *DevSMSClient) doSendOnce(
	ctx context.Context,
	phone string,
	templateType TemplateType,
	idemKey string,
	bodyBytes []byte,
	attempt int,
) (OTPSendResult, bool, time.Duration, error) {
	start := time.Now()
	httpReq, err := http.NewRequestWithContext(ctx, http.MethodPost, c.endpoint, bytes.NewReader(bodyBytes))
	if err != nil {
		return OTPSendResult{}, false, 0, &ProviderError{Sentinel: ErrInvalidInput, Detail: "failed to build request"}
	}
	httpReq.Header.Set("Authorization", "Bearer "+c.cfg.APIToken)
	httpReq.Header.Set("Content-Type", "application/json")
	httpReq.Header.Set("Accept", "application/json")
	httpReq.Header.Set("Idempotency-Key", idemKey)

	resp, err := c.httpClient.Do(httpReq)
	if err != nil {
		// Network/timeout errors have unknown outcome: NEVER generate a new Idempotency-Key automatically.
		c.logger.Warn("devsms_request_unknown_outcome",
			"phone", MaskPhone(phone),
			"templateType", int(templateType),
			"idempotencyKey", idemKey,
			"attempt", attempt,
			"durationMs", time.Since(start).Milliseconds(),
		)
		detail := "network error contacting DevSMS"
		if errors.Is(err, context.DeadlineExceeded) {
			detail = "DevSMS request timed out"
		}
		return OTPSendResult{}, false, 0, &ProviderError{
			Sentinel: ErrUnknownOutcome,
			Detail:   detail,
		}
	}
	defer resp.Body.Close()

	rawBody, err := io.ReadAll(io.LimitReader(resp.Body, 1<<20))
	if err != nil {
		return OTPSendResult{}, false, 0, &ProviderError{
			Sentinel:   ErrUnknownOutcome,
			StatusCode: resp.StatusCode,
			Detail:     "failed reading DevSMS response",
		}
	}

	retryAfter := parseRetryAfter(resp.Header.Get("Retry-After"))
	msg, msgID, status, parseOK, explicitFail := parseDevSMSResponse(rawBody)

	c.logger.Info("devsms_response",
		"phone", MaskPhone(phone),
		"templateType", int(templateType),
		"idempotencyKey", idemKey,
		"attempt", attempt,
		"httpStatus", resp.StatusCode,
		"providerMessageId", msgID,
		"durationMs", time.Since(start).Milliseconds(),
	)

	switch resp.StatusCode {
	case http.StatusOK, http.StatusCreated, http.StatusAccepted:
		if !parseOK && len(bytes.TrimSpace(rawBody)) > 0 {
			return OTPSendResult{}, false, 0, &ProviderError{
				Sentinel:   ErrUnknownOutcome,
				StatusCode: resp.StatusCode,
				Detail:     "malformed JSON response from DevSMS",
			}
		}
		if explicitFail {
			return OTPSendResult{}, false, 0, &ProviderError{
				Sentinel:   ErrForbidden,
				StatusCode: resp.StatusCode,
				Detail:     sanitizeDetail(msg, c.cfg.APIToken),
			}
		}
		return OTPSendResult{
			Provider:          c.Name(),
			ProviderMessageID: msgID,
			Status:            status,
			IdempotencyKey:    idemKey,
			HTTPStatus:        resp.StatusCode,
		}, false, 0, nil

	case http.StatusUnauthorized:
		return OTPSendResult{}, false, 0, &ProviderError{
			Sentinel:   ErrInvalidToken,
			StatusCode: resp.StatusCode,
			Detail:     sanitizeDetail(msg, c.cfg.APIToken),
		}

	case http.StatusForbidden:
		return OTPSendResult{}, false, 0, &ProviderError{
			Sentinel:   ErrForbidden,
			StatusCode: resp.StatusCode,
			Detail:     sanitizeDetail(msg, c.cfg.APIToken),
		}

	case http.StatusConflict:
		return OTPSendResult{}, false, retryAfter, &ProviderError{
			Sentinel:   ErrProcessing,
			StatusCode: resp.StatusCode,
			RetryAfter: retryAfter,
			Detail:     sanitizeDetail(msg, c.cfg.APIToken),
		}

	case http.StatusUnprocessableEntity:
		lower := strings.ToLower(msg)
		sentinel := ErrInvalidInput
		if strings.Contains(lower, "idempotency") || strings.Contains(lower, "duplicate") || strings.Contains(lower, "reused") {
			sentinel = ErrIdempotencyConflict
		}
		return OTPSendResult{}, false, 0, &ProviderError{
			Sentinel:   sentinel,
			StatusCode: resp.StatusCode,
			Detail:     sanitizeDetail(msg, c.cfg.APIToken),
		}

	case http.StatusTooManyRequests:
		return OTPSendResult{}, false, retryAfter, &ProviderError{
			Sentinel:   ErrRateLimited,
			StatusCode: resp.StatusCode,
			RetryAfter: retryAfter,
			Detail:     sanitizeDetail(msg, c.cfg.APIToken),
		}

	case http.StatusBadGateway:
		// Ambiguous upstream outcome — never blindly retry with a new idempotency key.
		return OTPSendResult{}, false, 0, &ProviderError{
			Sentinel:   ErrUnknownOutcome,
			StatusCode: resp.StatusCode,
			Detail:     sanitizeDetail(msg, c.cfg.APIToken),
		}

	case http.StatusServiceUnavailable, http.StatusGatewayTimeout:
		// Safe retry with the EXACT SAME idempotency key only for HTTP 503.
		retryable := resp.StatusCode == http.StatusServiceUnavailable
		sentinel := ErrTemporaryUnavailable
		if resp.StatusCode == http.StatusGatewayTimeout {
			sentinel = ErrUnknownOutcome
		}
		return OTPSendResult{}, retryable, retryAfter, &ProviderError{
			Sentinel:   sentinel,
			StatusCode: resp.StatusCode,
			RetryAfter: retryAfter,
			Detail:     sanitizeDetail(msg, c.cfg.APIToken),
		}

	default:
		return OTPSendResult{}, false, 0, &ProviderError{
			Sentinel:   ErrUnknownOutcome,
			StatusCode: resp.StatusCode,
			Detail:     sanitizeDetail(msg, c.cfg.APIToken),
		}
	}
}

func parseDevSMSResponse(raw []byte) (msg, msgID, status string, parseOK, explicitFail bool) {
	trimmed := bytes.TrimSpace(raw)
	if len(trimmed) == 0 {
		return "", "", "accepted", true, false
	}
	var env devSMSResponse
	if err := json.Unmarshal(trimmed, &env); err != nil {
		return "", "", "", false, false
	}
	parseOK = true
	msg = strings.TrimSpace(env.Message)
	if env.Success != nil && !*env.Success {
		explicitFail = true
	}
	if msg == "" && len(env.Error) > 0 {
		var errStr string
		if json.Unmarshal(env.Error, &errStr) == nil {
			msg = strings.TrimSpace(errStr)
		} else {
			var errObj map[string]any
			if json.Unmarshal(env.Error, &errObj) == nil {
				if m, ok := errObj["message"].(string); ok {
					msg = strings.TrimSpace(m)
				}
			}
		}
	}
	if len(env.Data) > 0 {
		var dataMap map[string]any
		if json.Unmarshal(env.Data, &dataMap) == nil {
			for _, k := range []string{"sms_id", "message_id", "id", "request_id"} {
				if v, ok := dataMap[k]; ok && v != nil {
					s := strings.TrimSpace(fmt.Sprint(v))
					if s != "" && s != "<nil>" {
						msgID = s
						break
					}
				}
			}
			if v, ok := dataMap["status"].(string); ok {
				status = strings.TrimSpace(v)
			}
		}
	}
	if status == "" {
		status = "accepted"
	}
	return msg, msgID, status, parseOK, explicitFail
}

func parseRetryAfter(val string) time.Duration {
	v := strings.TrimSpace(val)
	if v == "" {
		return 0
	}
	if secs, err := strconv.Atoi(v); err == nil && secs > 0 {
		return time.Duration(secs) * time.Second
	}
	if t, err := http.ParseTime(v); err == nil {
		if d := time.Until(t); d > 0 {
			return d
		}
	}
	return 0
}

func sanitizeDetail(detail, token string) string {
	d := strings.TrimSpace(detail)
	if token != "" && d != "" {
		d = strings.ReplaceAll(d, token, "[REDACTED]")
	}
	if len(d) > 200 {
		return d[:200]
	}
	return d
}
