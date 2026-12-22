package business

import (
	"context"
	"errors"
	"fmt"
	"strings"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"
	"puldaftar/backend/internal/audit"
	"puldaftar/backend/internal/database"
)

type Service struct {
	db *database.DB
}

func NewService(db *database.DB) *Service { return &Service{db: db} }

var ErrForbidden = errors.New("forbidden: missing required permission")

type Business struct {
	ID               string `json:"id"`
	OwnerID          string `json:"ownerId"`
	Name             string `json:"name"`
	BusinessType     string `json:"businessType"`
	OperatingMode    string `json:"operatingMode"`
	Currency         string `json:"currency"`
	POSEnabled       bool   `json:"posEnabled"`
	InventoryEnabled bool   `json:"inventoryEnabled"`
	ServicesEnabled  bool   `json:"servicesEnabled"`
	DebtsEnabled     bool   `json:"debtsEnabled"`
	EmployeesEnabled bool   `json:"employeesEnabled"`
	Status           string `json:"status"`
}

type Branch struct {
	ID         string `json:"id"`
	BusinessID string `json:"businessId"`
	Name       string `json:"name"`
	Address    string `json:"address"`
	Phone      string `json:"phone"`
	IsMain     bool   `json:"isMain"`
	IsActive   bool   `json:"isActive"`
}

type Role struct {
	ID             string   `json:"id"`
	BusinessID     string   `json:"businessId"`
	RoleKey        string   `json:"roleKey"`
	Name           string   `json:"name"`
	Description    string   `json:"description"`
	BranchScope    string   `json:"branchScope"`
	DataVisibility string   `json:"dataVisibility"`
	ApprovalLimit  int64    `json:"approvalLimit"`
	Permissions    []string `json:"permissions"`
}

// Authorize checks real server-side business membership and RBAC permissions.
// Owners always have full access to their own business; employees must hold the permission.
func (s *Service) Authorize(ctx context.Context, userID, businessID, permission string) error {
	var isOwner bool
	if err := s.db.Pool.QueryRow(ctx, `
		SELECT EXISTS(SELECT 1 FROM businesses WHERE id = $1 AND owner_id = $2 AND status = 'ACTIVE')
	`, businessID, userID).Scan(&isOwner); err != nil {
		return err
	}
	if isOwner {
		return nil
	}
	if permission == "" {
		var isMember bool
		err := s.db.Pool.QueryRow(ctx, `
			SELECT EXISTS(SELECT 1 FROM business_memberships WHERE business_id = $1 AND user_id = $2 AND status = 'ACTIVE')
		`, businessID, userID).Scan(&isMember)
		if err != nil || !isMember {
			return ErrForbidden
		}
		return nil
	}
	var allowed bool
	err := s.db.Pool.QueryRow(ctx, `
		SELECT EXISTS(
			SELECT 1
			FROM business_memberships m
			JOIN roles r ON r.id = m.role_id AND r.is_active = TRUE
			JOIN role_permissions rp ON rp.role_id = r.id
			WHERE m.business_id = $1 AND m.user_id = $2 AND m.status = 'ACTIVE' AND rp.permission_code = $3
		)
	`, businessID, userID, permission).Scan(&allowed)
	if err != nil || !allowed {
		return ErrForbidden
	}
	return nil
}

type MemberAccess struct {
	IsOwner          bool
	BranchScope      string // ALL or SINGLE
	AssignedBranch   *string
	AssignedBranches []string
	ApprovalLimit    int64
}

// AuthorizeWithBranch enforces permission, active membership, and branch scope on the server.
// Owners always have full access to their own active business.
func (s *Service) AuthorizeWithBranch(ctx context.Context, userID, businessID string, branchID *string, permission string) (MemberAccess, error) {
	if strings.TrimSpace(businessID) == "" {
		return MemberAccess{}, ErrForbidden
	}
	if strings.TrimSpace(permission) == "" {
		return MemberAccess{}, ErrForbidden
	}
	var isOwner bool
	if err := s.db.Pool.QueryRow(ctx, `
		SELECT EXISTS(SELECT 1 FROM businesses WHERE id = $1 AND owner_id = $2 AND status = 'ACTIVE')
	`, businessID, userID).Scan(&isOwner); err != nil {
		return MemberAccess{}, err
	}
	if isOwner {
		return MemberAccess{IsOwner: true, BranchScope: "ALL"}, nil
	}

	var branchScope string
	var approvalLimit int64
	var primaryBranch *string
	var assigned []string
	var hasPerm bool
	err := s.db.Pool.QueryRow(ctx, `
		SELECT r.branch_scope, r.approval_limit::bigint, m.branch_id,
		       COALESCE(ARRAY(SELECT unnest(m.assigned_branch_ids)::text), '{}'),
		       EXISTS(SELECT 1 FROM role_permissions rp WHERE rp.role_id = r.id AND rp.permission_code = $3)
		FROM business_memberships m
		JOIN roles r ON r.id = m.role_id AND r.is_active = TRUE
		WHERE m.business_id = $1 AND m.user_id = $2 AND m.status = 'ACTIVE'
		LIMIT 1
	`, businessID, userID, permission).Scan(&branchScope, &approvalLimit, &primaryBranch, &assigned, &hasPerm)
	if err != nil || !hasPerm {
		return MemberAccess{}, ErrForbidden
	}

	access := MemberAccess{
		IsOwner:          false,
		BranchScope:      strings.ToUpper(strings.TrimSpace(branchScope)),
		AssignedBranch:   primaryBranch,
		AssignedBranches: assigned,
		ApprovalLimit:    approvalLimit,
	}

	if branchID != nil && strings.TrimSpace(*branchID) != "" {
		target := strings.TrimSpace(*branchID)
		var branchBelongs bool
		if err := s.db.Pool.QueryRow(ctx, `
			SELECT EXISTS(SELECT 1 FROM branches WHERE id = $1 AND business_id = $2)
		`, target, businessID).Scan(&branchBelongs); err != nil || !branchBelongs {
			return MemberAccess{}, ErrForbidden
		}
		if access.BranchScope != "ALL" {
			matched := primaryBranch != nil && *primaryBranch == target
			if !matched {
				for _, id := range assigned {
					if id == target {
						matched = true
						break
					}
				}
			}
			if !matched {
				return MemberAccess{}, ErrForbidden
			}
		}
	} else if access.BranchScope != "ALL" {
		// Fail closed: branch-restricted employees must never bypass branch checks by omitting branchId.
		return MemberAccess{}, ErrForbidden
	}
	return access, nil
}

// CheckApprovalLimit enforces role monetary approval limits (0 means unlimited for owners/configured roles).
func (m MemberAccess) CheckApprovalLimit(amount int64) error {
	if m.IsOwner || m.ApprovalLimit <= 0 {
		return nil
	}
	if amount > m.ApprovalLimit {
		return errors.New("forbidden: amount exceeds role approval limit")
	}
	return nil
}

func (s *Service) ListForUser(ctx context.Context, userID string) ([]Business, error) {
	rows, err := s.db.Pool.Query(ctx, `
		SELECT DISTINCT b.id, b.owner_id, b.name, COALESCE(b.business_type,''), b.operating_mode, b.currency,
		       b.pos_enabled, b.inventory_enabled, b.services_enabled, b.debts_enabled, b.employees_enabled, b.status
		FROM businesses b
		LEFT JOIN business_memberships m ON m.business_id = b.id AND m.user_id = $1 AND m.status = 'ACTIVE'
		WHERE (b.owner_id = $1 OR m.user_id = $1) AND b.is_active = TRUE
		ORDER BY b.name ASC
	`, userID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]Business, 0)
	for rows.Next() {
		var b Business
		if err := rows.Scan(&b.ID, &b.OwnerID, &b.Name, &b.BusinessType, &b.OperatingMode, &b.Currency,
			&b.POSEnabled, &b.InventoryEnabled, &b.ServicesEnabled, &b.DebtsEnabled, &b.EmployeesEnabled, &b.Status); err != nil {
			return nil, err
		}
		out = append(out, b)
	}
	return out, rows.Err()
}

func (s *Service) Create(ctx context.Context, userID string, b Business, ip, reqID string) (Business, error) {
	b.Name = strings.TrimSpace(b.Name)
	if b.Name == "" {
		return Business{}, errors.New("business name is required")
	}
	if b.OperatingMode == "" {
		b.OperatingMode = "SIMPLE_ACCOUNTING"
	}
	if b.Currency == "" {
		b.Currency = "UZS"
	}
	b.ID = uuid.NewString()
	b.OwnerID = userID
	b.Status = "ACTIVE"

	err := s.db.WithTx(ctx, func(tx pgx.Tx) error {
		if _, err := tx.Exec(ctx, `
			INSERT INTO businesses (id, owner_id, name, business_type, operating_mode, currency,
			                        pos_enabled, inventory_enabled, services_enabled, debts_enabled, employees_enabled, status)
			VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, 'ACTIVE')
		`, b.ID, userID, b.Name, b.BusinessType, b.OperatingMode, b.Currency,
			b.POSEnabled, b.InventoryEnabled, b.ServicesEnabled, b.DebtsEnabled, b.EmployeesEnabled); err != nil {
			return err
		}
		branchID := uuid.NewString()
		if _, err := tx.Exec(ctx, `
			INSERT INTO branches (id, business_id, name, is_main, is_active) VALUES ($1, $2, 'Asosiy filial', TRUE, TRUE)
		`, branchID, b.ID); err != nil {
			return err
		}
		ownerRoleID := uuid.NewString()
		if _, err := tx.Exec(ctx, `
			INSERT INTO roles (id, business_id, role_key, name, description, branch_scope, data_visibility, is_system)
			VALUES ($1, $2, 'OWNER', 'Egasi', 'To‘liq boshqaruv', 'ALL', 'ALL', TRUE)
		`, ownerRoleID, b.ID); err != nil {
			return err
		}
		if _, err := tx.Exec(ctx, `
			INSERT INTO role_permissions (role_id, permission_code)
			SELECT $1, code FROM permissions ON CONFLICT DO NOTHING
		`, ownerRoleID); err != nil {
			return err
		}
		if _, err := tx.Exec(ctx, `
			INSERT INTO business_memberships (business_id, branch_id, user_id, role_id, status)
			VALUES ($1, $2, $3, $4, 'ACTIVE')
		`, b.ID, branchID, userID, ownerRoleID); err != nil {
			return err
		}
		if _, err := tx.Exec(ctx, `
			INSERT INTO wallets (scope, owner_id, business_id, branch_id, name, wallet_type, currency, opening_balance)
			VALUES ('BUSINESS', $1, $2, $3, 'Asosiy kassa', 'CASH', $4, 0)
		`, userID, b.ID, branchID, b.Currency); err != nil {
			return err
		}
		return audit.RecordTx(ctx, tx, audit.Entry{
			BusinessID: &b.ID,
			ActorID:    &userID,
			Action:     "BUSINESS_CREATE",
			EntityType: "BUSINESS",
			EntityID:   b.ID,
			Summary:    b.Name + " (" + b.OperatingMode + ")",
			IPAddress:  ip,
			RequestID:  reqID,
		})
	})
	return b, err
}

func (s *Service) ListBranches(ctx context.Context, userID, businessID string) ([]Branch, error) {
	if err := s.Authorize(ctx, userID, businessID, "branches.view"); err != nil {
		return nil, err
	}
	rows, err := s.db.Pool.Query(ctx, `
		SELECT id, business_id, name, COALESCE(address,''), COALESCE(phone,''), is_main, is_active
		FROM branches WHERE business_id = $1 ORDER BY is_main DESC, name ASC
	`, businessID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]Branch, 0)
	for rows.Next() {
		var br Branch
		if err := rows.Scan(&br.ID, &br.BusinessID, &br.Name, &br.Address, &br.Phone, &br.IsMain, &br.IsActive); err != nil {
			return nil, err
		}
		out = append(out, br)
	}
	return out, rows.Err()
}

func (s *Service) CreateBranch(ctx context.Context, userID, businessID string, br Branch, ip, reqID string) (Branch, error) {
	if err := s.Authorize(ctx, userID, businessID, "branches.manage"); err != nil {
		return Branch{}, err
	}
	br.Name = strings.TrimSpace(br.Name)
	if br.Name == "" {
		return Branch{}, errors.New("branch name is required")
	}
	br.ID = uuid.NewString()
	br.BusinessID = businessID
	br.IsActive = true
	_, err := s.db.Pool.Exec(ctx, `
		INSERT INTO branches (id, business_id, name, address, phone, is_main, is_active)
		VALUES ($1, $2, $3, $4, $5, $6, TRUE)
	`, br.ID, businessID, br.Name, br.Address, br.Phone, br.IsMain)
	if err == nil {
		_ = audit.Record(ctx, s.db.Pool, audit.Entry{BusinessID: &businessID, ActorID: &userID, Action: "BRANCH_CREATE", EntityType: "BRANCH", EntityID: br.ID, Summary: br.Name, IPAddress: ip, RequestID: reqID})
	}
	return br, err
}

func (s *Service) CreateRole(ctx context.Context, userID, businessID string, r Role, ip, reqID string) (Role, error) {
	if err := s.Authorize(ctx, userID, businessID, "roles.manage"); err != nil {
		return Role{}, err
	}
	r.Name = strings.TrimSpace(r.Name)
	if r.Name == "" {
		return Role{}, errors.New("role name is required")
	}
	if r.BranchScope == "" {
		r.BranchScope = "SINGLE"
	}
	if r.DataVisibility == "" {
		r.DataVisibility = "OWN_RECORDS"
	}
	if r.RoleKey == "" {
		r.RoleKey = strings.ToUpper(strings.ReplaceAll(r.Name, " ", "_"))
	}
	r.ID = uuid.NewString()
	r.BusinessID = businessID

	err := s.db.WithTx(ctx, func(tx pgx.Tx) error {
		if _, err := tx.Exec(ctx, `
			INSERT INTO roles (id, business_id, role_key, name, description, branch_scope, data_visibility, approval_limit, is_system, is_active)
			VALUES ($1, $2, $3, $4, $5, $6, $7, $8, FALSE, TRUE)
		`, r.ID, businessID, r.RoleKey, r.Name, r.Description, r.BranchScope, r.DataVisibility, r.ApprovalLimit); err != nil {
			return err
		}
		// Least privilege: only insert explicitly requested valid permission codes.
		for _, code := range r.Permissions {
			if _, err := tx.Exec(ctx, `
				INSERT INTO role_permissions (role_id, permission_code)
				SELECT $1, code FROM permissions WHERE code = $2 ON CONFLICT DO NOTHING
			`, r.ID, code); err != nil {
				return fmt.Errorf("assign permission %s: %w", code, err)
			}
		}
		return audit.RecordTx(ctx, tx, audit.Entry{BusinessID: &businessID, ActorID: &userID, Action: "ROLE_CREATE", EntityType: "ROLE", EntityID: r.ID, Summary: r.Name, IPAddress: ip, RequestID: reqID})
	})
	return r, err
}

func (s *Service) ListRoles(ctx context.Context, userID, businessID string) ([]Role, error) {
	if err := s.Authorize(ctx, userID, businessID, "roles.view"); err != nil {
		return nil, err
	}
	rows, err := s.db.Pool.Query(ctx, `
		SELECT r.id, r.business_id, r.role_key, r.name, r.description, r.branch_scope, r.data_visibility, r.approval_limit::bigint,
		       COALESCE(ARRAY_AGG(rp.permission_code) FILTER (WHERE rp.permission_code IS NOT NULL), '{}')
		FROM roles r
		LEFT JOIN role_permissions rp ON rp.role_id = r.id
		WHERE r.business_id = $1 AND r.is_active = TRUE
		GROUP BY r.id
		ORDER BY r.is_system DESC, r.name ASC
	`, businessID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]Role, 0)
	for rows.Next() {
		var r Role
		if err := rows.Scan(&r.ID, &r.BusinessID, &r.RoleKey, &r.Name, &r.Description, &r.BranchScope, &r.DataVisibility, &r.ApprovalLimit, &r.Permissions); err != nil {
			return nil, err
		}
		out = append(out, r)
	}
	return out, rows.Err()
}
