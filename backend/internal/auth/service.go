package auth

import (
	"context"
	"errors"
	"fmt"
	"strings"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"
	"puldaftar/backend/internal/audit"
	"puldaftar/backend/internal/config"
	"puldaftar/backend/internal/database"
)

type Service struct {
	db  *database.DB
	cfg config.Config
}

func NewService(db *database.DB, cfg config.Config) *Service {
	return &Service{db: db, cfg: cfg}
}

type TokenPair struct {
	AccessToken  string `json:"accessToken"`
	RefreshToken string `json:"refreshToken"`
	ExpiresIn    int64  `json:"expiresIn"`
	UserID       string `json:"userId"`
	SessionID    string `json:"sessionId"`
	FullName     string `json:"fullName"`
}

type SessionInfo struct {
	ID         string    `json:"id"`
	DeviceName string    `json:"deviceName"`
	IPAddress  string    `json:"ipAddress"`
	CreatedAt  time.Time `json:"createdAt"`
	LastUsedAt time.Time `json:"lastUsedAt"`
	ExpiresAt  time.Time `json:"expiresAt"`
}

func (s *Service) Register(ctx context.Context, fullName, phone, email, password, deviceName, ip, reqID string) (TokenPair, error) {
	fullName = strings.TrimSpace(fullName)
	normPhone := NormalizePhone(phone)
	normEmail := NormalizeEmail(email)
	if fullName == "" {
		return TokenPair{}, errors.New("fullName is required")
	}
	if normPhone == "" && normEmail == "" {
		return TokenPair{}, errors.New("phone or email is required")
	}
	hash, err := HashPassword(password)
	if err != nil {
		return TokenPair{}, err
	}

	var phonePtr, emailPtr *string
	if normPhone != "" {
		phonePtr = &normPhone
	}
	if normEmail != "" {
		emailPtr = &normEmail
	}

	userID := uuid.NewString()
	sessionID := uuid.NewString()
	refreshRaw, err := GenerateOpaqueToken(32)
	if err != nil {
		return TokenPair{}, err
	}
	refreshHash := HashTokenSHA256(refreshRaw)
	refreshExp := time.Now().UTC().Add(s.cfg.RefreshTokenTTL)

	err = s.db.WithTx(ctx, func(tx pgx.Tx) error {
		_, err := tx.Exec(ctx, `
			INSERT INTO users (id, full_name, phone, email, password_hash, status)
			VALUES ($1, $2, $3, $4, $5, 'ACTIVE')
		`, userID, fullName, phonePtr, emailPtr, hash)
		if err != nil {
			return fmt.Errorf("create user (duplicate phone/email?): %w", err)
		}
		// Always provision isolated PERSONAL wallets first; business creation is strictly optional.
		if _, err := tx.Exec(ctx, `
			INSERT INTO wallets (scope, owner_id, name, wallet_type, currency, opening_balance)
			VALUES ('PERSONAL', $1, 'Naqd pul', 'CASH', 'UZS', 0),
			       ('PERSONAL', $1, 'Bank karta', 'CARD', 'UZS', 0)
		`, userID); err != nil {
			return err
		}
		if _, err := tx.Exec(ctx, `
			INSERT INTO user_sessions (id, user_id, refresh_token_hash, device_name, ip_address, expires_at)
			VALUES ($1, $2, $3, $4, $5, $6)
		`, sessionID, userID, refreshHash, deviceOrDefault(deviceName), ip, refreshExp); err != nil {
			return err
		}
		return audit.RecordTx(ctx, tx, audit.Entry{
			ActorID:    &userID,
			ActorType:  "USER",
			Action:     "USER_REGISTER",
			EntityType: "USER",
			EntityID:   userID,
			Summary:    "Personal account registered",
			IPAddress:  ip,
			RequestID:  reqID,
		})
	})
	if err != nil {
		return TokenPair{}, err
	}
	return s.signPair(userID, sessionID, fullName, refreshRaw)
}

func (s *Service) Login(ctx context.Context, contact, password, deviceName, ip, reqID string) (TokenPair, error) {
	raw := strings.TrimSpace(contact)
	if raw == "" || password == "" {
		return TokenPair{}, errors.New("contact and password are required")
	}
	normPhone := NormalizePhone(raw)
	normEmail := NormalizeEmail(raw)

	var userID, fullName, hash, status string
	err := s.db.Pool.QueryRow(ctx, `
		SELECT id, full_name, password_hash, status
		FROM users
		WHERE (phone = $1 AND $1 != '') OR (LOWER(email) = $2 AND $2 != '')
		LIMIT 1
	`, normPhone, normEmail).Scan(&userID, &fullName, &hash, &status)
	if err != nil {
		return TokenPair{}, errors.New("invalid credentials")
	}
	if status != "ACTIVE" {
		return TokenPair{}, errors.New("account is suspended")
	}
	if !VerifyPassword(password, hash) {
		return TokenPair{}, errors.New("invalid credentials")
	}

	sessionID := uuid.NewString()
	refreshRaw, err := GenerateOpaqueToken(32)
	if err != nil {
		return TokenPair{}, err
	}
	refreshExp := time.Now().UTC().Add(s.cfg.RefreshTokenTTL)
	if _, err := s.db.Pool.Exec(ctx, `
		INSERT INTO user_sessions (id, user_id, refresh_token_hash, device_name, ip_address, expires_at)
		VALUES ($1, $2, $3, $4, $5, $6)
	`, sessionID, userID, HashTokenSHA256(refreshRaw), deviceOrDefault(deviceName), ip, refreshExp); err != nil {
		return TokenPair{}, err
	}
	_ = audit.Record(ctx, s.db.Pool, audit.Entry{
		ActorID:    &userID,
		ActorType:  "USER",
		Action:     "USER_LOGIN",
		EntityType: "SESSION",
		EntityID:   sessionID,
		Summary:    "User logged in",
		IPAddress:  ip,
		RequestID:  reqID,
	})
	return s.signPair(userID, sessionID, fullName, refreshRaw)
}

func (s *Service) Refresh(ctx context.Context, refreshToken, ip string) (TokenPair, error) {
	if strings.TrimSpace(refreshToken) == "" {
		return TokenPair{}, ErrInvalidToken
	}
	oldHash := HashTokenSHA256(refreshToken)
	newRefresh, err := GenerateOpaqueToken(32)
	if err != nil {
		return TokenPair{}, err
	}
	newHash := HashTokenSHA256(newRefresh)
	newExp := time.Now().UTC().Add(s.cfg.RefreshTokenTTL)

	var userID, sessionID, fullName string
	err = s.db.WithTx(ctx, func(tx pgx.Tx) error {
		var expiresAt time.Time
		var revokedAt *time.Time
		if err := tx.QueryRow(ctx, `
			SELECT s.id, s.user_id, s.expires_at, s.revoked_at, u.full_name
			FROM user_sessions s
			JOIN users u ON u.id = s.user_id
			WHERE s.refresh_token_hash = $1 AND u.status = 'ACTIVE'
			FOR UPDATE
		`, oldHash).Scan(&sessionID, &userID, &expiresAt, &revokedAt, &fullName); err != nil {
			return ErrInvalidToken
		}
		if revokedAt != nil || time.Now().UTC().After(expiresAt) {
			return ErrExpiredToken
		}
		// Atomic refresh token rotation
		_, err := tx.Exec(ctx, `
			UPDATE user_sessions
			SET refresh_token_hash = $1, expires_at = $2, last_used_at = NOW(), ip_address = $3
			WHERE id = $4
		`, newHash, newExp, ip, sessionID)
		return err
	})
	if err != nil {
		return TokenPair{}, err
	}
	return s.signPair(userID, sessionID, fullName, newRefresh)
}

func (s *Service) Logout(ctx context.Context, userID, sessionID string) error {
	_, err := s.db.Pool.Exec(ctx, `
		UPDATE user_sessions SET revoked_at = NOW() WHERE id = $1 AND user_id = $2 AND revoked_at IS NULL
	`, sessionID, userID)
	return err
}

func (s *Service) ListSessions(ctx context.Context, userID string) ([]SessionInfo, error) {
	rows, err := s.db.Pool.Query(ctx, `
		SELECT id, device_name, ip_address, created_at, last_used_at, expires_at
		FROM user_sessions
		WHERE user_id = $1 AND revoked_at IS NULL AND expires_at > NOW()
		ORDER BY last_used_at DESC
	`, userID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]SessionInfo, 0)
	for rows.Next() {
		var si SessionInfo
		if err := rows.Scan(&si.ID, &si.DeviceName, &si.IPAddress, &si.CreatedAt, &si.LastUsedAt, &si.ExpiresAt); err != nil {
			return nil, err
		}
		out = append(out, si)
	}
	return out, rows.Err()
}

func (s *Service) RevokeSession(ctx context.Context, userID, targetSessionID string) error {
	tag, err := s.db.Pool.Exec(ctx, `
		UPDATE user_sessions SET revoked_at = NOW()
		WHERE id = $1 AND user_id = $2 AND revoked_at IS NULL
	`, targetSessionID, userID)
	if err != nil {
		return err
	}
	if tag.RowsAffected() == 0 {
		return errors.New("session not found")
	}
	return nil
}

func (s *Service) RequestOTP(ctx context.Context, target, purpose string) error {
	if s.cfg.SMSProvider == "" || s.cfg.SMSAPIKey == "" {
		return errors.New("SMS provider is not configured on server")
	}
	code, err := GenerateOTPCode()
	if err != nil {
		return err
	}
	hash, err := HashPassword(code)
	if err != nil {
		return err
	}
	_, err = s.db.Pool.Exec(ctx, `
		INSERT INTO otp_challenges (target, purpose, code_hash, expires_at)
		VALUES ($1, $2, $3, NOW() + INTERVAL '5 minutes')
	`, NormalizePhone(target), strings.ToUpper(purpose), hash)
	return err
}

func (s *Service) VerifyOTP(ctx context.Context, target, purpose, code string) error {
	normTarget := NormalizePhone(target)
	if normTarget == "" {
		normTarget = NormalizeEmail(target)
	}
	return s.db.WithTx(ctx, func(tx pgx.Tx) error {
		var id, codeHash string
		var attempts, maxAttempts int
		var expiresAt time.Time
		if err := tx.QueryRow(ctx, `
			SELECT id, code_hash, attempts, max_attempts, expires_at
			FROM otp_challenges
			WHERE target = $1 AND purpose = $2 AND verified_at IS NULL
			ORDER BY created_at DESC LIMIT 1 FOR UPDATE
		`, normTarget, strings.ToUpper(purpose)).Scan(&id, &codeHash, &attempts, &maxAttempts, &expiresAt); err != nil {
			return errors.New("otp challenge not found")
		}
		if time.Now().UTC().After(expiresAt) {
			return errors.New("otp code expired")
		}
		if attempts >= maxAttempts {
			return errors.New("otp attempt limit exceeded")
		}
		if !VerifyPassword(strings.TrimSpace(code), codeHash) {
			_, _ = tx.Exec(ctx, `UPDATE otp_challenges SET attempts = attempts + 1 WHERE id = $1`, id)
			return errors.New("invalid otp code")
		}
		_, err := tx.Exec(ctx, `UPDATE otp_challenges SET attempts = attempts + 1, verified_at = NOW() WHERE id = $1`, id)
		return err
	})
}

func (s *Service) ResetPassword(ctx context.Context, contact, otpCode, newPassword, ip, reqID string) error {
	if err := s.VerifyOTP(ctx, contact, "RESET", otpCode); err != nil {
		return err
	}
	hash, err := HashPassword(newPassword)
	if err != nil {
		return err
	}
	normPhone := NormalizePhone(contact)
	normEmail := NormalizeEmail(contact)
	var userID string
	err = s.db.WithTx(ctx, func(tx pgx.Tx) error {
		if err := tx.QueryRow(ctx, `
			UPDATE users SET password_hash = $1, updated_at = NOW()
			WHERE (phone = $2 AND $2 != '') OR (LOWER(email) = $3 AND $3 != '')
			RETURNING id
		`, hash, normPhone, normEmail).Scan(&userID); err != nil {
			return errors.New("user not found")
		}
		// Revoke all existing sessions after password reset
		_, _ = tx.Exec(ctx, `UPDATE user_sessions SET revoked_at = NOW() WHERE user_id = $1 AND revoked_at IS NULL`, userID)
		return audit.RecordTx(ctx, tx, audit.Entry{
			ActorID:    &userID,
			ActorType:  "USER",
			Action:     "PASSWORD_RESET",
			EntityType: "USER",
			EntityID:   userID,
			Summary:    "Password reset via verified OTP; all sessions revoked",
			IPAddress:  ip,
			RequestID:  reqID,
		})
	})
	return err
}

func (s *Service) BootstrapAdmin(ctx context.Context) error {
	if s.cfg.AdminBootstrapEmail == "" || len(s.cfg.AdminBootstrapPassword) < 12 {
		return nil
	}
	hash, err := HashPassword(s.cfg.AdminBootstrapPassword)
	if err != nil {
		return err
	}
	_, err = s.db.Pool.Exec(ctx, `
		INSERT INTO platform_admins (email, full_name, password_hash, role, status)
		VALUES ($1, 'Platform Administrator', $2, 'PLATFORM_ADMIN', 'ACTIVE')
		ON CONFLICT (email) DO NOTHING
	`, s.cfg.AdminBootstrapEmail, hash)
	return err
}

func (s *Service) AdminLogin(ctx context.Context, email, password, ip, reqID string) (string, string, time.Time, error) {
	normEmail := NormalizeEmail(email)
	var adminID, fullName, hash, role, status string
	if err := s.db.Pool.QueryRow(ctx, `
		SELECT id, full_name, password_hash, role, status FROM platform_admins WHERE LOWER(email) = $1 LIMIT 1
	`, normEmail).Scan(&adminID, &fullName, &hash, &role, &status); err != nil {
		return "", "", time.Time{}, errors.New("invalid admin credentials")
	}
	if status != "ACTIVE" || !VerifyPassword(password, hash) {
		return "", "", time.Time{}, errors.New("invalid admin credentials")
	}
	sessionID := uuid.NewString()
	exp := time.Now().UTC().Add(4 * time.Hour)
	token, err := SignJWT([]byte(s.cfg.JWTSecret), Claims{
		Issuer:    s.cfg.JWTIssuer,
		Audience:  s.cfg.JWTAudience,
		Subject:   adminID,
		SessionID: sessionID,
		TokenType: "admin",
		Role:      role,
		IssuedAt:  time.Now().UTC().Unix(),
		ExpiresAt: exp.Unix(),
	})
	if err != nil {
		return "", "", time.Time{}, err
	}
	if _, err := s.db.Pool.Exec(ctx, `
		INSERT INTO admin_sessions (id, admin_id, token_hash, ip_address, expires_at)
		VALUES ($1, $2, $3, $4, $5)
	`, sessionID, adminID, HashTokenSHA256(token), ip, exp); err != nil {
		return "", "", time.Time{}, err
	}
	_, _ = s.db.Pool.Exec(ctx, `UPDATE platform_admins SET last_login_at = NOW() WHERE id = $1`, adminID)
	_ = audit.Record(ctx, s.db.Pool, audit.Entry{
		ActorID:    &adminID,
		ActorType:  "ADMIN",
		Action:     "ADMIN_LOGIN",
		EntityType: "ADMIN_SESSION",
		EntityID:   sessionID,
		Summary:    "Platform admin signed in",
		IPAddress:  ip,
		RequestID:  reqID,
	})
	return token, fullName, exp, nil
}

func (s *Service) VerifyActiveAdminSession(ctx context.Context, sessionID, adminID string) bool {
	var ok bool
	_ = s.db.Pool.QueryRow(ctx, `
		SELECT EXISTS(
			SELECT 1 FROM admin_sessions s
			JOIN platform_admins a ON a.id = s.admin_id
			WHERE s.id = $1 AND s.admin_id = $2 AND s.revoked_at IS NULL AND s.expires_at > NOW() AND a.status = 'ACTIVE'
		)
	`, sessionID, adminID).Scan(&ok)
	return ok
}

func (s *Service) AdminLogout(ctx context.Context, adminID, sessionID string) error {
	_, err := s.db.Pool.Exec(ctx, `UPDATE admin_sessions SET revoked_at = NOW() WHERE id = $1 AND admin_id = $2`, sessionID, adminID)
	return err
}

func (s *Service) signPair(userID, sessionID, fullName, refreshRaw string) (TokenPair, error) {
	now := time.Now().UTC()
	exp := now.Add(s.cfg.AccessTokenTTL)
	access, err := SignJWT([]byte(s.cfg.JWTSecret), Claims{
		Issuer:    s.cfg.JWTIssuer,
		Audience:  s.cfg.JWTAudience,
		Subject:   userID,
		SessionID: sessionID,
		TokenType: "user",
		IssuedAt:  now.Unix(),
		ExpiresAt: exp.Unix(),
	})
	if err != nil {
		return TokenPair{}, err
	}
	return TokenPair{
		AccessToken:  access,
		RefreshToken: refreshRaw,
		ExpiresIn:    int64(s.cfg.AccessTokenTTL.Seconds()),
		UserID:       userID,
		SessionID:    sessionID,
		FullName:     fullName,
	}, nil
}

func deviceOrDefault(name string) string {
	t := strings.TrimSpace(name)
	if t == "" {
		return "Android"
	}
	if len(t) > 120 {
		return t[:120]
	}
	return t
}
