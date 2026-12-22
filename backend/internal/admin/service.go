package admin

import (
	"context"
	"strings"
	"time"

	"puldaftar/backend/internal/audit"
	"puldaftar/backend/internal/database"
)

type Service struct {
	db *database.DB
}

func NewService(db *database.DB) *Service { return &Service{db: db} }

// Overview returns aggregate platform counts ONLY — NEVER exposes personal finance balances or transactions.
func (s *Service) Overview(ctx context.Context) (map[string]any, error) {
	var totalUsers, activeUsers, totalBusinesses, activeBusinesses, branches, openConflicts int64
	_ = s.db.Pool.QueryRow(ctx, `SELECT COUNT(*) FROM users`).Scan(&totalUsers)
	_ = s.db.Pool.QueryRow(ctx, `SELECT COUNT(*) FROM users WHERE status = 'ACTIVE'`).Scan(&activeUsers)
	_ = s.db.Pool.QueryRow(ctx, `SELECT COUNT(*) FROM businesses`).Scan(&totalBusinesses)
	_ = s.db.Pool.QueryRow(ctx, `SELECT COUNT(*) FROM businesses WHERE status = 'ACTIVE' AND is_active = TRUE`).Scan(&activeBusinesses)
	_ = s.db.Pool.QueryRow(ctx, `SELECT COUNT(*) FROM branches`).Scan(&branches)
	_ = s.db.Pool.QueryRow(ctx, `SELECT COUNT(*) FROM sync_conflicts WHERE resolution_status = 'OPEN'`).Scan(&openConflicts)
	return map[string]any{
		"totalUsers":       totalUsers,
		"activeUsers":      activeUsers,
		"totalBusinesses":  totalBusinesses,
		"activeBusinesses": activeBusinesses,
		"totalBranches":    branches,
		"openConflicts":    openConflicts,
		"privacyBoundary":  "personal_finance_excluded",
		"generatedAt":      time.Now().UTC().Format(time.RFC3339),
	}, nil
}

type AdminUserRow struct {
	ID              string    `json:"id"`
	FullName        string    `json:"fullName"`
	Phone           string    `json:"phone"`
	Email           string    `json:"email"`
	Status          string    `json:"status"`
	BusinessCount   int64     `json:"businessCount"`
	CreatedAt       time.Time `json:"createdAt"`
}

func (s *Service) ListUsers(ctx context.Context, query string, limit, offset int) ([]AdminUserRow, error) {
	if limit <= 0 || limit > 100 {
		limit = 25
	}
	if offset < 0 {
		offset = 0
	}
	pattern := "%" + strings.TrimSpace(query) + "%"
	rows, err := s.db.Pool.Query(ctx, `
		SELECT u.id, u.full_name, COALESCE(u.phone,''), COALESCE(u.email,''), u.status,
		       (SELECT COUNT(*) FROM business_memberships m WHERE m.user_id = u.id AND m.status='ACTIVE'),
		       u.created_at
		FROM users u
		WHERE $1 = '%%' OR u.full_name ILIKE $1 OR COALESCE(u.phone,'') ILIKE $1 OR COALESCE(u.email,'') ILIKE $1
		ORDER BY u.created_at DESC
		LIMIT $2 OFFSET $3
	`, pattern, limit, offset)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]AdminUserRow, 0)
	for rows.Next() {
		var u AdminUserRow
		if err := rows.Scan(&u.ID, &u.FullName, &u.Phone, &u.Email, &u.Status, &u.BusinessCount, &u.CreatedAt); err != nil {
			return nil, err
		}
		out = append(out, u)
	}
	return out, rows.Err()
}

func (s *Service) SetUserStatus(ctx context.Context, adminID, targetUserID, status, ip, reqID string) error {
	if status != "ACTIVE" && status != "SUSPENDED" {
		status = "SUSPENDED"
	}
	if _, err := s.db.Pool.Exec(ctx, `UPDATE users SET status = $1, updated_at = NOW() WHERE id = $2`, status, targetUserID); err != nil {
		return err
	}
	if status == "SUSPENDED" {
		_, _ = s.db.Pool.Exec(ctx, `UPDATE user_sessions SET revoked_at = NOW() WHERE user_id = $1 AND revoked_at IS NULL`, targetUserID)
	}
	return audit.Record(ctx, s.db.Pool, audit.Entry{
		ActorID:    &adminID,
		ActorType:  "ADMIN",
		Action:     "ADMIN_USER_" + status,
		EntityType: "USER",
		EntityID:   targetUserID,
		Summary:    "Platform admin changed user status to " + status,
		IPAddress:  ip,
		RequestID:  reqID,
	})
}

type AdminBusinessRow struct {
	ID            string    `json:"id"`
	Name          string    `json:"name"`
	OperatingMode string    `json:"operatingMode"`
	Currency      string    `json:"currency"`
	Status        string    `json:"status"`
	BranchCount   int64     `json:"branchCount"`
	CreatedAt     time.Time `json:"createdAt"`
}

func (s *Service) ListBusinesses(ctx context.Context, query string, limit, offset int) ([]AdminBusinessRow, error) {
	if limit <= 0 || limit > 100 {
		limit = 25
	}
	pattern := "%" + strings.TrimSpace(query) + "%"
	rows, err := s.db.Pool.Query(ctx, `
		SELECT b.id, b.name, b.operating_mode, b.currency, b.status,
		       (SELECT COUNT(*) FROM branches br WHERE br.business_id = b.id),
		       b.created_at
		FROM businesses b
		WHERE $1 = '%%' OR b.name ILIKE $1
		ORDER BY b.created_at DESC
		LIMIT $2 OFFSET $3
	`, pattern, limit, offset)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]AdminBusinessRow, 0)
	for rows.Next() {
		var b AdminBusinessRow
		if err := rows.Scan(&b.ID, &b.Name, &b.OperatingMode, &b.Currency, &b.Status, &b.BranchCount, &b.CreatedAt); err != nil {
			return nil, err
		}
		out = append(out, b)
	}
	return out, rows.Err()
}

type AuditRow struct {
	ID         string    `json:"id"`
	ActorType  string    `json:"actorType"`
	Action     string    `json:"action"`
	EntityType string    `json:"entityType"`
	EntityID   string    `json:"entityId"`
	Summary    string    `json:"summary"`
	IPAddress  string    `json:"ipAddress"`
	CreatedAt  time.Time `json:"createdAt"`
}

func (s *Service) ListAuditLogs(ctx context.Context, actionFilter string, limit, offset int) ([]AuditRow, error) {
	if limit <= 0 || limit > 100 {
		limit = 50
	}
	pattern := "%" + strings.TrimSpace(actionFilter) + "%"
	rows, err := s.db.Pool.Query(ctx, `
		SELECT id, actor_type, action, entity_type, entity_id, COALESCE(summary,''), COALESCE(ip_address,''), created_at
		FROM audit_logs
		WHERE $1 = '%%' OR action ILIKE $1 OR entity_type ILIKE $1
		ORDER BY created_at DESC
		LIMIT $2 OFFSET $3
	`, pattern, limit, offset)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]AuditRow, 0)
	for rows.Next() {
		var a AuditRow
		if err := rows.Scan(&a.ID, &a.ActorType, &a.Action, &a.EntityType, &a.EntityID, &a.Summary, &a.IPAddress, &a.CreatedAt); err != nil {
			return nil, err
		}
		out = append(out, a)
	}
	return out, rows.Err()
}
