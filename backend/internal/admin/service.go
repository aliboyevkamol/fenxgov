package admin

import (
	"context"
	"errors"
	"fmt"
	"strings"
	"time"

	"puldaftar/backend/internal/audit"
	"puldaftar/backend/internal/database"
)

const adminQueryTimeout = 5 * time.Second

type Service struct {
	db *database.DB
}

func NewService(db *database.DB) *Service { return &Service{db: db} }

// Overview returns aggregate platform counts ONLY — NEVER exposes personal finance balances or transactions.
// Every SQL error is propagated explicitly; fake zero values are NEVER returned on database failure.
func (s *Service) Overview(ctx context.Context) (map[string]any, error) {
	qCtx, cancel := context.WithTimeout(ctx, adminQueryTimeout)
	defer cancel()

	var totalUsers, activeUsers, totalBusinesses, activeBusinesses, branches, openConflicts int64
	if err := s.db.Pool.QueryRow(qCtx, `SELECT COUNT(*) FROM users`).Scan(&totalUsers); err != nil {
		return nil, fmt.Errorf("overview totalUsers query failed: %w", err)
	}
	if err := s.db.Pool.QueryRow(qCtx, `SELECT COUNT(*) FROM users WHERE status = 'ACTIVE'`).Scan(&activeUsers); err != nil {
		return nil, fmt.Errorf("overview activeUsers query failed: %w", err)
	}
	if err := s.db.Pool.QueryRow(qCtx, `SELECT COUNT(*) FROM businesses`).Scan(&totalBusinesses); err != nil {
		return nil, fmt.Errorf("overview totalBusinesses query failed: %w", err)
	}
	if err := s.db.Pool.QueryRow(qCtx, `SELECT COUNT(*) FROM businesses WHERE status = 'ACTIVE' AND is_active = TRUE`).Scan(&activeBusinesses); err != nil {
		return nil, fmt.Errorf("overview activeBusinesses query failed: %w", err)
	}
	if err := s.db.Pool.QueryRow(qCtx, `SELECT COUNT(*) FROM branches`).Scan(&branches); err != nil {
		return nil, fmt.Errorf("overview branches query failed: %w", err)
	}
	if err := s.db.Pool.QueryRow(qCtx, `SELECT COUNT(*) FROM sync_conflicts WHERE resolution_status = 'OPEN'`).Scan(&openConflicts); err != nil {
		return nil, fmt.Errorf("overview openConflicts query failed: %w", err)
	}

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
	ID            string    `json:"id"`
	FullName      string    `json:"fullName"`
	Phone         string    `json:"phone"`
	Email         string    `json:"email"`
	Status        string    `json:"status"`
	BusinessCount int64     `json:"businessCount"`
	CreatedAt     time.Time `json:"createdAt"`
}

func (s *Service) ListUsers(ctx context.Context, query string, limit, offset int) ([]AdminUserRow, error) {
	qCtx, cancel := context.WithTimeout(ctx, adminQueryTimeout)
	defer cancel()

	if limit <= 0 || limit > 100 {
		limit = 25
	}
	if offset < 0 {
		offset = 0
	}
	pattern := "%" + strings.TrimSpace(query) + "%"
	rows, err := s.db.Pool.Query(qCtx, `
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
	qCtx, cancel := context.WithTimeout(ctx, adminQueryTimeout)
	defer cancel()

	status = strings.ToUpper(strings.TrimSpace(status))
	if status != "ACTIVE" && status != "SUSPENDED" {
		return errors.New("invalid status: must be ACTIVE or SUSPENDED")
	}
	tag, err := s.db.Pool.Exec(qCtx, `UPDATE users SET status = $1, updated_at = NOW() WHERE id = $2`, status, targetUserID)
	if err != nil {
		return err
	}
	if tag.RowsAffected() == 0 {
		return errors.New("user not found")
	}
	if status == "SUSPENDED" {
		if _, err := s.db.Pool.Exec(qCtx, `UPDATE user_sessions SET revoked_at = NOW() WHERE user_id = $1 AND revoked_at IS NULL`, targetUserID); err != nil {
			return fmt.Errorf("failed to revoke user sessions: %w", err)
		}
	}
	return audit.Record(qCtx, s.db.Pool, audit.Entry{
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
	qCtx, cancel := context.WithTimeout(ctx, adminQueryTimeout)
	defer cancel()

	if limit <= 0 || limit > 100 {
		limit = 25
	}
	if offset < 0 {
		offset = 0
	}
	pattern := "%" + strings.TrimSpace(query) + "%"
	rows, err := s.db.Pool.Query(qCtx, `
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

type AdminBranchRow struct {
	ID           string    `json:"id"`
	BusinessID   string    `json:"businessId"`
	BusinessName string    `json:"businessName"`
	Name         string    `json:"name"`
	Address      string    `json:"address"`
	IsMain       bool      `json:"isMain"`
	IsActive     bool      `json:"isActive"`
	CreatedAt    time.Time `json:"createdAt"`
}

func (s *Service) ListBranches(ctx context.Context, query string, limit, offset int) ([]AdminBranchRow, error) {
	qCtx, cancel := context.WithTimeout(ctx, adminQueryTimeout)
	defer cancel()

	if limit <= 0 || limit > 100 {
		limit = 25
	}
	if offset < 0 {
		offset = 0
	}
	pattern := "%" + strings.TrimSpace(query) + "%"
	rows, err := s.db.Pool.Query(qCtx, `
		SELECT br.id, br.business_id, b.name, br.name, COALESCE(br.address,''), br.is_main, br.is_active, br.created_at
		FROM branches br
		JOIN businesses b ON b.id = br.business_id
		WHERE $1 = '%%' OR br.name ILIKE $1 OR b.name ILIKE $1
		ORDER BY br.created_at DESC
		LIMIT $2 OFFSET $3
	`, pattern, limit, offset)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]AdminBranchRow, 0)
	for rows.Next() {
		var br AdminBranchRow
		if err := rows.Scan(&br.ID, &br.BusinessID, &br.BusinessName, &br.Name, &br.Address, &br.IsMain, &br.IsActive, &br.CreatedAt); err != nil {
			return nil, err
		}
		out = append(out, br)
	}
	return out, rows.Err()
}

type AdminSyncConflictRow struct {
	ID               string     `json:"id"`
	IdempotencyKey   string     `json:"idempotencyKey"`
	BusinessID       *string    `json:"businessId,omitempty"`
	EntityType       string     `json:"entityType"`
	EntityID         string     `json:"entityId"`
	ResolutionStatus string     `json:"resolutionStatus"`
	Reason           string     `json:"reason"`
	CreatedAt        time.Time  `json:"createdAt"`
	ResolvedAt       *time.Time `json:"resolvedAt,omitempty"`
}

// ListSyncConflicts exposes ONLY operational metadata — NEVER exposes raw personal finance payloads.
func (s *Service) ListSyncConflicts(ctx context.Context, statusFilter string, limit, offset int) ([]AdminSyncConflictRow, error) {
	qCtx, cancel := context.WithTimeout(ctx, adminQueryTimeout)
	defer cancel()

	if limit <= 0 || limit > 100 {
		limit = 25
	}
	if offset < 0 {
		offset = 0
	}
	sf := strings.ToUpper(strings.TrimSpace(statusFilter))
	rows, err := s.db.Pool.Query(qCtx, `
		SELECT id, idempotency_key, business_id, entity_type, entity_id, resolution_status, COALESCE(reason,''), created_at, resolved_at
		FROM sync_conflicts
		WHERE ($1 = '' OR resolution_status = $1)
		  AND (business_id IS NOT NULL)
		ORDER BY created_at DESC
		LIMIT $2 OFFSET $3
	`, sf, limit, offset)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]AdminSyncConflictRow, 0)
	for rows.Next() {
		var c AdminSyncConflictRow
		if err := rows.Scan(&c.ID, &c.IdempotencyKey, &c.BusinessID, &c.EntityType, &c.EntityID, &c.ResolutionStatus, &c.Reason, &c.CreatedAt, &c.ResolvedAt); err != nil {
			return nil, err
		}
		out = append(out, c)
	}
	return out, rows.Err()
}

func (s *Service) ResolveSyncConflict(ctx context.Context, adminID, conflictID, resolution, ip, reqID string) error {
	qCtx, cancel := context.WithTimeout(ctx, adminQueryTimeout)
	defer cancel()

	res := strings.ToUpper(strings.TrimSpace(resolution))
	if res != "KEEP_SERVER" && res != "KEEP_CLIENT" && res != "MERGED" {
		return errors.New("invalid resolution: must be KEEP_SERVER, KEEP_CLIENT, or MERGED")
	}
	tag, err := s.db.Pool.Exec(qCtx, `
		UPDATE sync_conflicts
		SET resolution_status = $1, resolved_at = NOW(), resolved_by = $2
		WHERE id = $3 AND business_id IS NOT NULL AND resolution_status = 'OPEN'
	`, res, adminID, conflictID)
	if err != nil {
		return err
	}
	if tag.RowsAffected() == 0 {
		return errors.New("open business sync conflict not found")
	}
	return audit.Record(qCtx, s.db.Pool, audit.Entry{
		ActorID:    &adminID,
		ActorType:  "ADMIN",
		Action:     "ADMIN_SYNC_CONFLICT_RESOLVED",
		EntityType: "SYNC_CONFLICT",
		EntityID:   conflictID,
		Summary:    "Resolved business sync conflict as " + res,
		IPAddress:  ip,
		RequestID:  reqID,
	})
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
	qCtx, cancel := context.WithTimeout(ctx, adminQueryTimeout)
	defer cancel()

	if limit <= 0 || limit > 100 {
		limit = 50
	}
	if offset < 0 {
		offset = 0
	}
	pattern := "%" + strings.TrimSpace(actionFilter) + "%"
	rows, err := s.db.Pool.Query(qCtx, `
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
