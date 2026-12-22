package httpapi

import (
	"encoding/json"
	"errors"
	"log/slog"
	"net/http"
	"strconv"
	"strings"
	"time"

	"puldaftar/backend/internal/admin"
	"puldaftar/backend/internal/auth"
	"puldaftar/backend/internal/business"
	"puldaftar/backend/internal/config"
	"puldaftar/backend/internal/database"
	"puldaftar/backend/internal/finance"
	"puldaftar/backend/internal/middleware"
	"puldaftar/backend/internal/sms"
	"puldaftar/backend/internal/sync"
)

type Server struct {
	cfg    config.Config
	db     *database.DB
	logger *slog.Logger
	auth   *auth.Service
	biz    *business.Service
	fin    *finance.Service
	sync   *sync.Service
	admin  *admin.Service
	authRL *middleware.RateLimiter
}

func NewRouter(
	cfg config.Config,
	db *database.DB,
	logger *slog.Logger,
	authSvc *auth.Service,
	bizSvc *business.Service,
	finSvc *finance.Service,
	syncSvc *sync.Service,
	adminSvc *admin.Service,
) http.Handler {
	s := &Server{
		cfg:    cfg,
		db:     db,
		logger: logger,
		auth:   authSvc,
		biz:    bizSvc,
		fin:    finSvc,
		sync:   syncSvc,
		admin:  adminSvc,
		authRL: middleware.NewRateLimiter(20, time.Minute),
	}

	middleware.SetTrustedProxies(cfg.TrustedProxyCIDRs)

	mux := http.NewServeMux()
	secret := []byte(cfg.JWTSecret)

	requireUser := func(h http.HandlerFunc) http.HandlerFunc {
		return middleware.RequireJWT(secret, cfg.JWTIssuer, cfg.JWTAudience, "user", func(w http.ResponseWriter, r *http.Request) {
			claims, ok := middleware.ClaimsFromContext(r.Context())
			if !ok || !s.auth.VerifyActiveUserSession(r.Context(), claims.SessionID, claims.Subject) {
				middleware.WriteError(w, http.StatusUnauthorized, "SESSION_REVOKED", "User session is invalid or revoked")
				return
			}
			h(w, r)
		})
	}
	requireAdmin := func(h http.HandlerFunc) http.HandlerFunc {
		return middleware.RequireJWT(secret, cfg.JWTIssuer, cfg.JWTAudience, "admin", func(w http.ResponseWriter, r *http.Request) {
			claims, ok := middleware.ClaimsFromContext(r.Context())
			if !ok || !s.auth.VerifyActiveAdminSession(r.Context(), claims.SessionID, claims.Subject) {
				middleware.WriteError(w, http.StatusUnauthorized, "ADMIN_SESSION_REVOKED", "Admin session is invalid or revoked")
				return
			}
			h(w, r)
		})
	}

	// Health
	mux.HandleFunc("GET /api/v1/health", s.handleHealth)

	// User Authentication & Sessions
	mux.HandleFunc("POST /api/v1/auth/register", s.rateLimit(s.handleRegister))
	mux.HandleFunc("POST /api/v1/auth/login", s.rateLimit(s.handleLogin))
	mux.HandleFunc("POST /api/v1/auth/google", s.rateLimit(s.handleGoogleAuth))
	mux.HandleFunc("POST /api/v1/auth/google/link", requireUser(s.handleGoogleLink))
	mux.HandleFunc("DELETE /api/v1/auth/google/unlink", requireUser(s.handleGoogleUnlink))
	mux.HandleFunc("GET /api/v1/auth/identities", requireUser(s.handleListIdentities))
	mux.HandleFunc("POST /api/v1/auth/refresh", s.rateLimit(s.handleRefresh))
	mux.HandleFunc("POST /api/v1/auth/logout", requireUser(s.handleLogout))
	mux.HandleFunc("POST /api/v1/auth/otp/request", s.rateLimit(s.handleOTPRequest))
	mux.HandleFunc("POST /api/v1/auth/otp/verify", s.rateLimit(s.handleOTPVerify))
	mux.HandleFunc("POST /api/v1/auth/otp/register", s.rateLimit(s.handleOTPRegister))
	mux.HandleFunc("POST /api/v1/auth/otp/login", s.rateLimit(s.handleOTPLogin))
	mux.HandleFunc("POST /api/v1/auth/otp/confirm", requireUser(s.handleOTPConfirm))
	mux.HandleFunc("POST /api/v1/auth/password/reset", s.rateLimit(s.handlePasswordReset))
	mux.HandleFunc("GET /api/v1/auth/sessions", requireUser(s.handleListSessions))
	mux.HandleFunc("DELETE /api/v1/auth/sessions/{id}", requireUser(s.handleRevokeSession))

	// Personal Finance (strictly isolated from business & admin)
	mux.HandleFunc("GET /api/v1/personal/wallets", requireUser(s.handleListPersonalWallets))
	mux.HandleFunc("POST /api/v1/personal/wallets", requireUser(s.handleCreatePersonalWallet))
	mux.HandleFunc("GET /api/v1/personal/transactions", requireUser(s.handleListPersonalTransactions))
	mux.HandleFunc("POST /api/v1/personal/transactions", requireUser(s.handleRecordPersonalTransaction))

	// Business, Branches, Roles & Reports
	mux.HandleFunc("GET /api/v1/businesses", requireUser(s.handleListBusinesses))
	mux.HandleFunc("POST /api/v1/businesses", requireUser(s.handleCreateBusiness))
	mux.HandleFunc("GET /api/v1/businesses/{businessId}/branches", requireUser(s.handleListBranches))
	mux.HandleFunc("POST /api/v1/businesses/{businessId}/branches", requireUser(s.handleCreateBranch))
	mux.HandleFunc("GET /api/v1/businesses/{businessId}/roles", requireUser(s.handleListRoles))
	mux.HandleFunc("POST /api/v1/businesses/{businessId}/roles", requireUser(s.handleCreateRole))
	mux.HandleFunc("POST /api/v1/businesses/{businessId}/invites", requireUser(s.handleCreateInvite))
	mux.HandleFunc("DELETE /api/v1/businesses/{businessId}/invites/{id}", requireUser(s.handleRevokeInvite))
	mux.HandleFunc("POST /api/v1/invites/accept", requireUser(s.handleAcceptInvite))
	mux.HandleFunc("GET /api/v1/businesses/{businessId}/reports/pnl", requireUser(s.handleBusinessPnL))

	// Offline-first Sync Engine
	mux.HandleFunc("POST /api/v1/sync/batch", requireUser(s.handleSyncBatch))
	mux.HandleFunc("GET /api/v1/sync/changes", requireUser(s.handleSyncChanges))
	mux.HandleFunc("GET /api/v1/sync/status", requireUser(s.handleSyncStatus))

	// Platform Admin (strictly separate auth & NEVER exposes personal finance)
	mux.HandleFunc("POST /api/v1/admin/auth/login", s.rateLimit(s.handleAdminLogin))
	mux.HandleFunc("POST /api/v1/admin/auth/logout", requireAdmin(s.handleAdminLogout))
	mux.HandleFunc("GET /api/v1/admin/overview", requireAdmin(s.handleAdminOverview))
	mux.HandleFunc("GET /api/v1/admin/users", requireAdmin(s.handleAdminListUsers))
	mux.HandleFunc("PATCH /api/v1/admin/users/{id}/status", requireAdmin(s.handleAdminSetUserStatus))
	mux.HandleFunc("GET /api/v1/admin/businesses", requireAdmin(s.handleAdminListBusinesses))
	mux.HandleFunc("GET /api/v1/admin/branches", requireAdmin(s.handleAdminListBranches))
	mux.HandleFunc("GET /api/v1/admin/sync-conflicts", requireAdmin(s.handleAdminListSyncConflicts))
	mux.HandleFunc("POST /api/v1/admin/sync-conflicts/{id}/resolve", requireAdmin(s.handleAdminResolveSyncConflict))
	mux.HandleFunc("GET /api/v1/admin/audit-logs", requireAdmin(s.handleAdminAuditLogs))

	var handler http.Handler = mux
	handler = middleware.CORS(cfg.CORSAllowedOrigins, handler)
	handler = middleware.Logger(logger, handler)
	handler = middleware.RequestID(handler)
	handler = middleware.SecurityHeaders(handler)
	return handler
}

func (s *Server) rateLimit(next http.HandlerFunc) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		key := middleware.ClientIP(r) + ":" + r.URL.Path
		if !s.authRL.Allow(key) {
			middleware.WriteError(w, http.StatusTooManyRequests, "RATE_LIMITED", "Too many requests, please try again shortly")
			return
		}
		next(w, r)
	}
}

func writeOK(w http.ResponseWriter, status int, data any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(map[string]any{
		"success": true,
		"data":    data,
	})
}

func decodeJSON(w http.ResponseWriter, r *http.Request, dst any) bool {
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 2<<20)).Decode(dst); err != nil {
		middleware.WriteError(w, http.StatusBadRequest, "VALIDATION_ERROR", "Invalid JSON payload")
		return false
	}
	return true
}

func mapServiceErr(w http.ResponseWriter, err error) {
	switch {
	case errors.Is(err, business.ErrForbidden):
		middleware.WriteError(w, http.StatusForbidden, "FORBIDDEN", "Missing required permission")
	case errors.Is(err, auth.ErrExpiredToken):
		middleware.WriteError(w, http.StatusUnauthorized, "TOKEN_EXPIRED", "Token expired")
	case errors.Is(err, auth.ErrInvalidToken):
		middleware.WriteError(w, http.StatusUnauthorized, "UNAUTHORIZED", "Invalid credentials or token")
	case errors.Is(err, auth.ErrGoogleNotConfigured):
		middleware.WriteError(w, http.StatusServiceUnavailable, "GOOGLE_AUTH_UNCONFIGURED", err.Error())
	case errors.Is(err, auth.ErrGoogleEmailConflict):
		middleware.WriteError(w, http.StatusConflict, "EMAIL_ACCOUNT_EXISTS", err.Error())
	case errors.Is(err, auth.ErrGoogleEmailNotVerified):
		middleware.WriteError(w, http.StatusForbidden, "GOOGLE_EMAIL_UNVERIFIED", err.Error())
	case errors.Is(err, auth.ErrGoogleTokenInvalid):
		middleware.WriteError(w, http.StatusUnauthorized, "INVALID_GOOGLE_TOKEN", err.Error())
	case errors.Is(err, sms.ErrNotConfigured):
		middleware.WriteError(w, http.StatusServiceUnavailable, "SMS_UNCONFIGURED", "DevSMS OTP provider is not configured on server")
	case errors.Is(err, sms.ErrInvalidToken):
		middleware.WriteError(w, http.StatusBadGateway, "SMS_AUTH_FAILED", "SMS provider authentication failed; check server configuration")
	case errors.Is(err, sms.ErrForbidden):
		middleware.WriteError(w, http.StatusServiceUnavailable, "SMS_REJECTED", "SMS provider rejected the request")
	case errors.Is(err, sms.ErrProcessing):
		middleware.WriteError(w, http.StatusConflict, "SMS_PROCESSING", "SMS request is still being processed; retry shortly with the same key")
	case errors.Is(err, sms.ErrIdempotencyConflict):
		middleware.WriteError(w, http.StatusUnprocessableEntity, "SMS_IDEMPOTENCY_CONFLICT", "SMS idempotency key conflict")
	case errors.Is(err, sms.ErrRateLimited):
		var pe *sms.ProviderError
		if errors.As(err, &pe) && pe.RetryAfter > 0 {
			w.Header().Set("Retry-After", strconv.Itoa(int(pe.RetryAfter.Seconds())))
		}
		middleware.WriteError(w, http.StatusTooManyRequests, "SMS_RATE_LIMITED", "Too many SMS requests; please try again shortly")
	case errors.Is(err, sms.ErrTemporaryUnavailable):
		var pe *sms.ProviderError
		if errors.As(err, &pe) && pe.RetryAfter > 0 {
			w.Header().Set("Retry-After", strconv.Itoa(int(pe.RetryAfter.Seconds())))
		}
		middleware.WriteError(w, http.StatusServiceUnavailable, "SMS_UNAVAILABLE", "SMS service is temporarily unavailable")
	case errors.Is(err, sms.ErrUnknownOutcome):
		middleware.WriteError(w, http.StatusBadGateway, "SMS_UNKNOWN_OUTCOME", "SMS delivery outcome is unknown; retry with the same idempotency key")
	case errors.Is(err, sms.ErrInvalidInput):
		middleware.WriteError(w, http.StatusBadRequest, "SMS_INVALID_REQUEST", err.Error())
	case errors.Is(err, auth.ErrOTPCooldown):
		var oe *auth.OTPError
		if errors.As(err, &oe) && oe.RetryAfterSeconds > 0 {
			w.Header().Set("Retry-After", strconv.Itoa(oe.RetryAfterSeconds))
		}
		middleware.WriteError(w, http.StatusTooManyRequests, "OTP_COOLDOWN", err.Error())
	case errors.Is(err, auth.ErrOTPRateLimited):
		var oe *auth.OTPError
		if errors.As(err, &oe) && oe.RetryAfterSeconds > 0 {
			w.Header().Set("Retry-After", strconv.Itoa(oe.RetryAfterSeconds))
		}
		middleware.WriteError(w, http.StatusTooManyRequests, "OTP_RATE_LIMITED", err.Error())
	case errors.Is(err, auth.ErrOTPInvalidPhone), errors.Is(err, auth.ErrOTPInvalidPurpose):
		middleware.WriteError(w, http.StatusBadRequest, "OTP_INVALID_REQUEST", err.Error())
	case errors.Is(err, auth.ErrOTPNotFound):
		middleware.WriteError(w, http.StatusBadRequest, "OTP_NOT_FOUND", err.Error())
	case errors.Is(err, auth.ErrOTPExpired):
		middleware.WriteError(w, http.StatusBadRequest, "OTP_EXPIRED", err.Error())
	case errors.Is(err, auth.ErrOTPAttemptLimit):
		middleware.WriteError(w, http.StatusTooManyRequests, "OTP_ATTEMPTS_EXCEEDED", err.Error())
	case errors.Is(err, auth.ErrOTPInvalidCode):
		middleware.WriteError(w, http.StatusBadRequest, "OTP_INVALID", err.Error())
	case errors.Is(err, auth.ErrOTPAlreadyConsumed):
		middleware.WriteError(w, http.StatusConflict, "OTP_ALREADY_USED", err.Error())
	default:
		msg := err.Error()
		if strings.Contains(msg, "not found") {
			middleware.WriteError(w, http.StatusNotFound, "NOT_FOUND", msg)
			return
		}
		if strings.Contains(msg, "already linked") {
			middleware.WriteError(w, http.StatusConflict, "IDENTITY_ALREADY_LINKED", msg)
			return
		}
		if strings.Contains(msg, "no longer active") || strings.Contains(msg, "expired") {
			middleware.WriteError(w, http.StatusConflict, "INVITE_UNAVAILABLE", msg)
			return
		}
		if strings.Contains(msg, "required") || strings.Contains(msg, "cannot") || strings.Contains(msg, "invalid") || strings.Contains(msg, "duplicate") || strings.Contains(msg, "maximum") || strings.Contains(msg, "positive") {
			middleware.WriteError(w, http.StatusBadRequest, "VALIDATION_ERROR", msg)
			return
		}
		middleware.WriteError(w, http.StatusInternalServerError, "INTERNAL_ERROR", "Request failed")
	}
}

func (s *Server) handleHealth(w http.ResponseWriter, r *http.Request) {
	dbStatus := "ok"
	code := http.StatusOK
	if err := s.db.Ping(r.Context()); err != nil {
		dbStatus = "unreachable"
		code = http.StatusServiceUnavailable
	}
	smsStatus := "unconfigured"
	if s.auth.SMSConfigured() {
		smsStatus = "configured"
	}
	googleStatus := "unconfigured"
	if s.auth.GoogleConfigured() {
		googleStatus = "configured"
	}
	writeOK(w, code, map[string]any{
		"status":           map[bool]string{true: "ok", false: "degraded"}[dbStatus == "ok"],
		"service":          "puldaftar-api",
		"version":          "2.0.0",
		"database":         dbStatus,
		"authSigning":      "configured",
		"googleAuth":       googleStatus,
		"smsProvider":      s.auth.SMSProviderName(),
		"smsStatus":        smsStatus,
		"devsmsConfigured": s.auth.SMSConfigured(),
		"privacyMode":      "personal_finance_excluded_from_admin",
		"timestamp":        time.Now().UTC().Format(time.RFC3339),
	})
}

func (s *Server) handleRegister(w http.ResponseWriter, r *http.Request) {
	var req struct {
		FullName   string `json:"fullName"`
		Phone      string `json:"phone"`
		Email      string `json:"email"`
		Password   string `json:"password"`
		DeviceName string `json:"deviceName"`
	}
	if !decodeJSON(w, r, &req) {
		return
	}
	// Phone-only signup requires verified DevSMS OTP via POST /api/v1/auth/otp/register.
	if strings.TrimSpace(req.Email) == "" && strings.TrimSpace(req.Phone) != "" {
		middleware.WriteError(w, http.StatusBadRequest, "OTP_REQUIRED", "Phone registration requires OTP verification via /api/v1/auth/otp/register")
		return
	}
	pair, err := s.auth.Register(r.Context(), req.FullName, req.Phone, req.Email, req.Password, req.DeviceName, middleware.ClientIP(r), middleware.RequestIDFromContext(r.Context()))
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusCreated, pair)
}

func (s *Server) handleLogin(w http.ResponseWriter, r *http.Request) {
	var req struct {
		Contact    string `json:"contact"`
		Password   string `json:"password"`
		DeviceName string `json:"deviceName"`
	}
	if !decodeJSON(w, r, &req) {
		return
	}
	pair, err := s.auth.Login(r.Context(), req.Contact, req.Password, req.DeviceName, middleware.ClientIP(r), middleware.RequestIDFromContext(r.Context()))
	if err != nil {
		middleware.WriteError(w, http.StatusUnauthorized, "INVALID_CREDENTIALS", err.Error())
		return
	}
	writeOK(w, http.StatusOK, pair)
}

func (s *Server) handleGoogleAuth(w http.ResponseWriter, r *http.Request) {
	var req struct {
		IDToken    string `json:"idToken"`
		Nonce      string `json:"nonce"`
		DeviceName string `json:"deviceName"`
	}
	if !decodeJSON(w, r, &req) {
		return
	}
	pair, err := s.auth.GoogleAuth(r.Context(), req.IDToken, req.Nonce, req.DeviceName, middleware.ClientIP(r), middleware.RequestIDFromContext(r.Context()))
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	status := http.StatusOK
	if pair.IsNewUser {
		status = http.StatusCreated
	}
	writeOK(w, status, pair)
}

func (s *Server) handleGoogleLink(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	var req struct {
		IDToken string `json:"idToken"`
		Nonce   string `json:"nonce"`
	}
	if !decodeJSON(w, r, &req) {
		return
	}
	info, err := s.auth.LinkGoogle(r.Context(), claims.Subject, req.IDToken, req.Nonce, middleware.ClientIP(r), middleware.RequestIDFromContext(r.Context()))
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, info)
}

func (s *Server) handleGoogleUnlink(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	if err := s.auth.UnlinkGoogle(r.Context(), claims.Subject, middleware.ClientIP(r), middleware.RequestIDFromContext(r.Context())); err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, map[string]bool{"unlinked": true})
}

func (s *Server) handleListIdentities(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	items, hasPassword, err := s.auth.ListIdentities(r.Context(), claims.Subject)
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, map[string]any{
		"identities":  items,
		"hasPassword": hasPassword,
	})
}

func (s *Server) handleRefresh(w http.ResponseWriter, r *http.Request) {
	var req struct {
		RefreshToken string `json:"refreshToken"`
	}
	if !decodeJSON(w, r, &req) {
		return
	}
	pair, err := s.auth.Refresh(r.Context(), req.RefreshToken, middleware.ClientIP(r))
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, pair)
}

func (s *Server) handleLogout(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	if err := s.auth.Logout(r.Context(), claims.Subject, claims.SessionID); err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, map[string]bool{"loggedOut": true})
}

func (s *Server) handleOTPRequest(w http.ResponseWriter, r *http.Request) {
	var req struct {
		Phone          string `json:"phone"`
		Target         string `json:"target"`
		Purpose        string `json:"purpose"`
		DeviceID       string `json:"deviceId"`
		IdempotencyKey string `json:"idempotencyKey"`
	}
	if !decodeJSON(w, r, &req) {
		return
	}
	phone := strings.TrimSpace(req.Phone)
	if phone == "" {
		phone = strings.TrimSpace(req.Target)
	}
	idemKey := strings.TrimSpace(r.Header.Get("Idempotency-Key"))
	if idemKey == "" {
		idemKey = strings.TrimSpace(req.IdempotencyKey)
	}
	res, err := s.auth.RequestOTP(r.Context(), phone, req.Purpose, req.DeviceID, middleware.ClientIP(r), idemKey)
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, res)
}

func (s *Server) handleOTPVerify(w http.ResponseWriter, r *http.Request) {
	var req struct {
		Phone   string `json:"phone"`
		Target  string `json:"target"`
		Purpose string `json:"purpose"`
		Code    string `json:"code"`
	}
	if !decodeJSON(w, r, &req) {
		return
	}
	phone := strings.TrimSpace(req.Phone)
	if phone == "" {
		phone = strings.TrimSpace(req.Target)
	}
	if err := s.auth.VerifyOTP(r.Context(), phone, req.Purpose, req.Code); err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, map[string]bool{"verified": true})
}

func (s *Server) handleOTPRegister(w http.ResponseWriter, r *http.Request) {
	var req struct {
		FullName   string `json:"fullName"`
		Phone      string `json:"phone"`
		Password   string `json:"password"`
		OTPCode    string `json:"otpCode"`
		DeviceName string `json:"deviceName"`
	}
	if !decodeJSON(w, r, &req) {
		return
	}
	pair, err := s.auth.CompletePhoneRegistration(r.Context(), req.FullName, req.Phone, req.Password, req.OTPCode, req.DeviceName, middleware.ClientIP(r), middleware.RequestIDFromContext(r.Context()))
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusCreated, pair)
}

func (s *Server) handleOTPLogin(w http.ResponseWriter, r *http.Request) {
	var req struct {
		Phone      string `json:"phone"`
		OTPCode    string `json:"otpCode"`
		DeviceName string `json:"deviceName"`
	}
	if !decodeJSON(w, r, &req) {
		return
	}
	pair, err := s.auth.LoginWithOTP(r.Context(), req.Phone, req.OTPCode, req.DeviceName, middleware.ClientIP(r), middleware.RequestIDFromContext(r.Context()))
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, pair)
}

func (s *Server) handleOTPConfirm(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	var req struct {
		Code string `json:"code"`
	}
	if !decodeJSON(w, r, &req) {
		return
	}
	if err := s.auth.ConfirmActionWithOTPForUser(r.Context(), claims.Subject, req.Code); err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, map[string]bool{"confirmed": true})
}

func (s *Server) handlePasswordReset(w http.ResponseWriter, r *http.Request) {
	var req struct {
		Contact     string `json:"contact"`
		OTPCode     string `json:"otpCode"`
		NewPassword string `json:"newPassword"`
	}
	if !decodeJSON(w, r, &req) {
		return
	}
	if err := s.auth.ResetPassword(r.Context(), req.Contact, req.OTPCode, req.NewPassword, middleware.ClientIP(r), middleware.RequestIDFromContext(r.Context())); err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, map[string]bool{"reset": true})
}

func (s *Server) handleListSessions(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	items, err := s.auth.ListSessions(r.Context(), claims.Subject)
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, items)
}

func (s *Server) handleRevokeSession(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	if err := s.auth.RevokeSession(r.Context(), claims.Subject, r.PathValue("id")); err != nil {
		middleware.WriteError(w, http.StatusNotFound, "NOT_FOUND", err.Error())
		return
	}
	writeOK(w, http.StatusOK, map[string]bool{"revoked": true})
}

func (s *Server) handleListPersonalWallets(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	items, err := s.fin.ListPersonalWallets(r.Context(), claims.Subject)
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, items)
}

func (s *Server) handleCreatePersonalWallet(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	var req finance.Wallet
	if !decodeJSON(w, r, &req) {
		return
	}
	created, err := s.fin.CreatePersonalWallet(r.Context(), claims.Subject, req)
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusCreated, created)
}

func (s *Server) handleListPersonalTransactions(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	limit, offset := parsePaging(r, 50)
	items, err := s.fin.ListPersonalTransactions(r.Context(), claims.Subject, limit, offset)
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, items)
}

func (s *Server) handleRecordPersonalTransaction(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	var req finance.Transaction
	if !decodeJSON(w, r, &req) {
		return
	}
	if hdrKey := strings.TrimSpace(r.Header.Get("Idempotency-Key")); hdrKey != "" && req.IdempotencyKey == "" {
		req.IdempotencyKey = hdrKey
	}
	created, err := s.fin.RecordPersonalTransaction(r.Context(), claims.Subject, req, middleware.ClientIP(r), middleware.RequestIDFromContext(r.Context()))
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusCreated, created)
}

func (s *Server) handleListBusinesses(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	items, err := s.biz.ListForUser(r.Context(), claims.Subject)
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, items)
}

func (s *Server) handleCreateBusiness(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	var req business.Business
	if !decodeJSON(w, r, &req) {
		return
	}
	created, err := s.biz.Create(r.Context(), claims.Subject, req, middleware.ClientIP(r), middleware.RequestIDFromContext(r.Context()))
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusCreated, created)
}

func (s *Server) handleListBranches(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	items, err := s.biz.ListBranches(r.Context(), claims.Subject, r.PathValue("businessId"))
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, items)
}

func (s *Server) handleCreateBranch(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	var req business.Branch
	if !decodeJSON(w, r, &req) {
		return
	}
	created, err := s.biz.CreateBranch(r.Context(), claims.Subject, r.PathValue("businessId"), req, middleware.ClientIP(r), middleware.RequestIDFromContext(r.Context()))
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusCreated, created)
}

func (s *Server) handleListRoles(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	items, err := s.biz.ListRoles(r.Context(), claims.Subject, r.PathValue("businessId"))
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, items)
}

func (s *Server) handleCreateRole(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	var req business.Role
	if !decodeJSON(w, r, &req) {
		return
	}
	created, err := s.biz.CreateRole(r.Context(), claims.Subject, r.PathValue("businessId"), req, middleware.ClientIP(r), middleware.RequestIDFromContext(r.Context()))
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusCreated, created)
}

func (s *Server) handleCreateInvite(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	var req business.EmployeeInviteRequest
	if !decodeJSON(w, r, &req) {
		return
	}
	created, err := s.biz.CreateInvite(r.Context(), claims.Subject, r.PathValue("businessId"), req, middleware.ClientIP(r), middleware.RequestIDFromContext(r.Context()))
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusCreated, created)
}

func (s *Server) handleAcceptInvite(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	var req struct {
		InviteToken string `json:"inviteToken"`
	}
	if !decodeJSON(w, r, &req) {
		return
	}
	res, err := s.biz.AcceptInvite(r.Context(), claims.Subject, req.InviteToken, middleware.ClientIP(r), middleware.RequestIDFromContext(r.Context()))
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, res)
}

func (s *Server) handleRevokeInvite(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	if err := s.biz.RevokeInvite(r.Context(), claims.Subject, r.PathValue("businessId"), r.PathValue("id"), middleware.ClientIP(r), middleware.RequestIDFromContext(r.Context())); err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, map[string]string{"status": "REVOKED"})
}

func (s *Server) handleBusinessPnL(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	var branchID *string
	if raw := strings.TrimSpace(r.URL.Query().Get("branchId")); raw != "" {
		branchID = &raw
	}
	report, err := s.fin.GetBusinessPnL(r.Context(), claims.Subject, r.PathValue("businessId"), branchID)
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, report)
}

func (s *Server) handleSyncBatch(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	var req struct {
		BusinessID *string `json:"businessId"`
		Operations []struct {
			IdempotencyKey string          `json:"idempotencyKey"`
			Scope          string          `json:"scope"`
			BusinessID     *string         `json:"businessId"`
			EntityType     string          `json:"entityType"`
			EntityID       string          `json:"entityId"`
			Operation      string          `json:"operation"`
			ClientVersion  int64           `json:"clientVersion"`
			PayloadJSON    json.RawMessage `json:"payloadJson"`
		} `json:"operations"`
	}
	if !decodeJSON(w, r, &req) {
		return
	}
	ops := make([]sync.Operation, 0, len(req.Operations))
	for _, raw := range req.Operations {
		bizID := raw.BusinessID
		if bizID == nil || *bizID == "" {
			bizID = req.BusinessID
		}
		payload := raw.PayloadJSON
		// Support clients sending payloadJson as a JSON-encoded string or a raw object.
		if len(payload) > 0 && payload[0] == '"' {
			var unquoted string
			if err := json.Unmarshal(payload, &unquoted); err == nil && json.Valid([]byte(unquoted)) {
				payload = json.RawMessage(unquoted)
			}
		}
		ops = append(ops, sync.Operation{
			IdempotencyKey: raw.IdempotencyKey,
			Scope:          raw.Scope,
			BusinessID:     bizID,
			EntityType:     raw.EntityType,
			EntityID:       raw.EntityID,
			Operation:      raw.Operation,
			ClientVersion:  raw.ClientVersion,
			PayloadJSON:    payload,
		})
	}
	res, err := s.sync.ProcessBatch(r.Context(), claims.Subject, ops)
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, res)
}

func (s *Server) handleSyncChanges(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	sinceSeq, _ := strconv.ParseInt(r.URL.Query().Get("sinceSeq"), 10, 64)
	limit, _ := strconv.Atoi(r.URL.Query().Get("limit"))
	items, err := s.sync.ChangesSince(r.Context(), claims.Subject, sinceSeq, limit)
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, items)
}

func (s *Server) handleSyncStatus(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	status, err := s.sync.Status(r.Context(), claims.Subject)
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, status)
}

func (s *Server) handleAdminLogin(w http.ResponseWriter, r *http.Request) {
	var req struct {
		Email    string `json:"email"`
		Password string `json:"password"`
	}
	if !decodeJSON(w, r, &req) {
		return
	}
	token, fullName, exp, err := s.auth.AdminLogin(r.Context(), req.Email, req.Password, middleware.ClientIP(r), middleware.RequestIDFromContext(r.Context()))
	if err != nil {
		middleware.WriteError(w, http.StatusUnauthorized, "ADMIN_UNAUTHORIZED", "Invalid administrator credentials")
		return
	}
	writeOK(w, http.StatusOK, map[string]any{
		"accessToken": token,
		"fullName":    fullName,
		"expiresAt":   exp.Format(time.RFC3339),
	})
}

func (s *Server) handleAdminLogout(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	if err := s.auth.AdminLogout(r.Context(), claims.Subject, claims.SessionID); err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, map[string]bool{"loggedOut": true})
}

func (s *Server) handleAdminOverview(w http.ResponseWriter, r *http.Request) {
	data, err := s.admin.Overview(r.Context())
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, data)
}

func (s *Server) handleAdminListUsers(w http.ResponseWriter, r *http.Request) {
	limit, offset := parsePaging(r, 25)
	items, err := s.admin.ListUsers(r.Context(), r.URL.Query().Get("q"), limit, offset)
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, items)
}

func (s *Server) handleAdminSetUserStatus(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	var req struct {
		Status string `json:"status"`
	}
	if !decodeJSON(w, r, &req) {
		return
	}
	if err := s.admin.SetUserStatus(r.Context(), claims.Subject, r.PathValue("id"), strings.ToUpper(req.Status), middleware.ClientIP(r), middleware.RequestIDFromContext(r.Context())); err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, map[string]bool{"updated": true})
}

func (s *Server) handleAdminListBusinesses(w http.ResponseWriter, r *http.Request) {
	limit, offset := parsePaging(r, 25)
	items, err := s.admin.ListBusinesses(r.Context(), r.URL.Query().Get("q"), limit, offset)
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, items)
}

func (s *Server) handleAdminListBranches(w http.ResponseWriter, r *http.Request) {
	limit, offset := parsePaging(r, 25)
	items, err := s.admin.ListBranches(r.Context(), r.URL.Query().Get("q"), limit, offset)
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, items)
}

func (s *Server) handleAdminListSyncConflicts(w http.ResponseWriter, r *http.Request) {
	limit, offset := parsePaging(r, 25)
	items, err := s.admin.ListSyncConflicts(r.Context(), r.URL.Query().Get("status"), limit, offset)
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, items)
}

func (s *Server) handleAdminResolveSyncConflict(w http.ResponseWriter, r *http.Request) {
	claims, _ := middleware.ClaimsFromContext(r.Context())
	var req struct {
		Resolution string `json:"resolution"`
	}
	if !decodeJSON(w, r, &req) {
		return
	}
	if err := s.admin.ResolveSyncConflict(r.Context(), claims.Subject, r.PathValue("id"), req.Resolution, middleware.ClientIP(r), middleware.RequestIDFromContext(r.Context())); err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, map[string]bool{"resolved": true})
}

func (s *Server) handleAdminAuditLogs(w http.ResponseWriter, r *http.Request) {
	limit, offset := parsePaging(r, 50)
	items, err := s.admin.ListAuditLogs(r.Context(), r.URL.Query().Get("action"), limit, offset)
	if err != nil {
		mapServiceErr(w, err)
		return
	}
	writeOK(w, http.StatusOK, items)
}

func parsePaging(r *http.Request, defaultLimit int) (int, int) {
	limit, err := strconv.Atoi(r.URL.Query().Get("limit"))
	if err != nil || limit <= 0 {
		limit = defaultLimit
	}
	offset, err := strconv.Atoi(r.URL.Query().Get("offset"))
	if err != nil || offset < 0 {
		offset = 0
	}
	return limit, offset
}
