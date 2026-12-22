package sync

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"strings"
	"time"

	"github.com/jackc/pgx/v5"
	"puldaftar/backend/internal/business"
	"puldaftar/backend/internal/database"
)

type Service struct {
	db  *database.DB
	biz *business.Service
}

func NewService(db *database.DB, biz *business.Service) *Service {
	return &Service{db: db, biz: biz}
}

type Operation struct {
	IdempotencyKey string          `json:"idempotencyKey"`
	Scope          string          `json:"scope"`
	BusinessID     *string         `json:"businessId,omitempty"`
	EntityType     string          `json:"entityType"`
	EntityID       string          `json:"entityId"`
	Operation      string          `json:"operation"`
	ClientVersion  int64           `json:"clientVersion"`
	PayloadJSON    json.RawMessage `json:"payloadJson"`
}

type BatchResult struct {
	AcceptedKeys []string          `json:"acceptedKeys"`
	ConflictKeys []string          `json:"conflictKeys"`
	RejectedKeys []string          `json:"rejectedKeys"`
	Errors       map[string]string `json:"errors,omitempty"`
	LatestSeq    int64             `json:"latestSeq"`
	ServerTime   string            `json:"serverTime"`
}

type ChangeItem struct {
	Seq            int64           `json:"seq"`
	IdempotencyKey string          `json:"idempotencyKey"`
	Scope          string          `json:"scope"`
	BusinessID     *string         `json:"businessId,omitempty"`
	EntityType     string          `json:"entityType"`
	EntityID       string          `json:"entityId"`
	Operation      string          `json:"operation"`
	ClientVersion  int64           `json:"clientVersion"`
	PayloadJSON    json.RawMessage `json:"payloadJson"`
	ProcessedAt    time.Time       `json:"processedAt"`
}

func (s *Service) ProcessBatch(ctx context.Context, userID string, ops []Operation) (BatchResult, error) {
	if len(ops) == 0 {
		return BatchResult{}, errors.New("operations list cannot be empty")
	}
	if len(ops) > 200 {
		return BatchResult{}, errors.New("maximum 200 operations per sync batch")
	}

	res := BatchResult{
		AcceptedKeys: make([]string, 0, len(ops)),
		ConflictKeys: make([]string, 0),
		RejectedKeys: make([]string, 0),
		Errors:       make(map[string]string),
		ServerTime:   time.Now().UTC().Format(time.RFC3339),
	}

	reject := func(key, reason string) {
		res.RejectedKeys = append(res.RejectedKeys, key)
		if key != "" && reason != "" {
			res.Errors[key] = reason
		}
	}

	for _, op := range ops {
		key := strings.TrimSpace(op.IdempotencyKey)
		entityType := strings.ToUpper(strings.TrimSpace(op.EntityType))
		entityID := strings.TrimSpace(op.EntityID)
		operation := strings.ToUpper(strings.TrimSpace(op.Operation))

		if key == "" || entityType == "" || entityID == "" {
			reject(key, "missing idempotencyKey, entityType, or entityId")
			continue
		}

		scope := strings.ToUpper(strings.TrimSpace(op.Scope))
		if scope == "" {
			if op.BusinessID != nil && strings.TrimSpace(*op.BusinessID) != "" {
				scope = "BUSINESS"
			} else {
				scope = "PERSONAL"
			}
		}
		if scope != "PERSONAL" && scope != "BUSINESS" {
			reject(key, "invalid scope")
			continue
		}

		payload := op.PayloadJSON
		if len(payload) == 0 {
			reject(key, "missing payloadJson")
			continue
		}
		if !json.Valid(payload) {
			reject(key, "invalid JSON payload")
			continue
		}

		// 1. Validate entity type & operation strictly before touching DB.
		perm, known, opValid := RequiredPermission(scope, entityType, operation)
		if !known {
			reject(key, fmt.Sprintf("unsupported entity type: %s", entityType))
			continue
		}
		if !opValid || perm == "" {
			reject(key, fmt.Sprintf("unsupported operation %s for entity %s", operation, entityType))
			continue
		}

		// Resolve dynamic transaction permission (income vs expense vs transfer).
		if scope == "BUSINESS" && (entityType == "TRANSACTION" || entityType == "BUSINESS_TRANSACTION") {
			perm = resolveTxPermission(operation, payload)
		}

		// 2. Enforce strict server-side RBAC, branch scope, and approval limits for BUSINESS scope.
		var resolvedBizID *string
		if scope == "BUSINESS" {
			if op.BusinessID == nil || strings.TrimSpace(*op.BusinessID) == "" {
				reject(key, "businessId is required for BUSINESS scope")
				continue
			}
			bizID := strings.TrimSpace(*op.BusinessID)
			resolvedBizID = &bizID

			branchRaw, amount, err := extractBranchAndAmount(entityType, payload)
			if err != nil {
				reject(key, err.Error())
				continue
			}
			var branchUUID *string
			if branchRaw != nil && *branchRaw != "" {
				bu := resolveUUID(bizID+":BRANCH", *branchRaw)
				branchUUID = &bu
			}
			access, err := s.biz.AuthorizeWithBranch(ctx, userID, bizID, branchUUID, perm)
			if err != nil {
				reject(key, "forbidden: missing permission "+perm+" or branch scope")
				continue
			}
			if amount > 0 {
				if err := access.CheckApprovalLimit(amount); err != nil {
					reject(key, err.Error())
					continue
				}
			}
		}

		ver := op.ClientVersion
		if ver <= 0 {
			ver = 1
		}

		var txOutcome string
		var txReason string
		var txSeq int64
		err := s.db.WithTx(ctx, func(tx pgx.Tx) error {
			if err := database.SetRLSUser(ctx, tx, userID); err != nil {
				return err
			}

			// 3. Idempotency check (scoped safely by key).
			var existingStatus, existingUser string
			var existingSeq int64
			idErr := tx.QueryRow(ctx, `SELECT user_id::text, status, seq FROM sync_operations WHERE idempotency_key = $1`, key).Scan(&existingUser, &existingStatus, &existingSeq)
			if idErr == nil {
				if existingUser != userID {
					txOutcome = "REJECTED"
					txReason = "idempotencyKey belongs to another user"
					return nil
				}
				txSeq = existingSeq
				txOutcome = existingStatus
				return nil
			}
			if !errors.Is(idErr, pgx.ErrNoRows) {
				return idErr
			}

			// 3b. Serialize concurrent mutations for the same entity in this scope.
			lockKey := scope + ":" + userID + ":" + entityType + ":" + entityID
			if scope == "BUSINESS" && resolvedBizID != nil {
				lockKey = scope + ":" + *resolvedBizID + ":" + entityType + ":" + entityID
			}
			if _, err := tx.Exec(ctx, `SELECT pg_advisory_xact_lock(hashtextextended($1, 0))`, lockKey); err != nil {
				return err
			}

			// 4. Version conflict detection — compare against latest accepted operation for this entity within the same scope.
			var maxServerVer int64
			var serverPayload []byte
			var verErr error
			if scope == "BUSINESS" {
				verErr = tx.QueryRow(ctx, `
					SELECT client_version, payload_json
					FROM sync_operations
					WHERE business_id = $1 AND entity_type = $2 AND entity_id = $3 AND status = 'ACCEPTED'
					ORDER BY client_version DESC, seq DESC LIMIT 1
				`, *resolvedBizID, entityType, entityID).Scan(&maxServerVer, &serverPayload)
			} else {
				verErr = tx.QueryRow(ctx, `
					SELECT client_version, payload_json
					FROM sync_operations
					WHERE user_id = $1 AND scope = 'PERSONAL' AND entity_type = $2 AND entity_id = $3 AND status = 'ACCEPTED'
					ORDER BY client_version DESC, seq DESC LIMIT 1
				`, userID, entityType, entityID).Scan(&maxServerVer, &serverPayload)
			}
			if verErr != nil && !errors.Is(verErr, pgx.ErrNoRows) {
				return verErr
			}
			isMutationConflict := verErr == nil && (ver < maxServerVer || (ver == maxServerVer && operation != "CREATE"))
			if isMutationConflict {
				if _, err := tx.Exec(ctx, `
					INSERT INTO sync_conflicts (idempotency_key, user_id, business_id, entity_type, entity_id, client_payload, server_payload, reason)
					VALUES ($1, $2, $3, $4, $5, $6, $7, $8)
				`, key, userID, resolvedBizID, entityType, entityID, payload, serverPayload,
					fmt.Sprintf("Client version %d conflicts with server version %d", ver, maxServerVer)); err != nil {
					return err
				}
				if err := tx.QueryRow(ctx, `
					INSERT INTO sync_operations (idempotency_key, user_id, business_id, scope, entity_type, entity_id, operation, client_version, payload_json, status, server_message)
					VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, 'CONFLICT', 'Conflicting client version preserved for safe review')
					RETURNING seq
				`, key, userID, resolvedBizID, scope, entityType, entityID, operation, ver, payload).Scan(&txSeq); err != nil {
					return err
				}
				txOutcome = "CONFLICT"
				txReason = "version conflict preserved"
				return nil
			}

			// 5. Persist entity mutation into its ACTUAL PostgreSQL domain table inside this transaction.
			// If domain persistence fails, the entire transaction rolls back and the key is NOT marked ACCEPTED!
			if err := applyEntityTx(ctx, tx, userID, scope, resolvedBizID, entityType, entityID, operation, ver, payload); err != nil {
				return err
			}

			// 6. Only record ACCEPTED after the domain table write succeeds.
			if err := tx.QueryRow(ctx, `
				INSERT INTO sync_operations (idempotency_key, user_id, business_id, scope, entity_type, entity_id, operation, client_version, payload_json, status)
				VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, 'ACCEPTED')
				RETURNING seq
			`, key, userID, resolvedBizID, scope, entityType, entityID, operation, ver, payload).Scan(&txSeq); err != nil {
				return err
			}
			txOutcome = "ACCEPTED"
			return nil
		})
		if err != nil {
			reject(key, err.Error())
			continue
		}
		if txSeq > res.LatestSeq {
			res.LatestSeq = txSeq
		}
		switch txOutcome {
		case "CONFLICT":
			res.ConflictKeys = append(res.ConflictKeys, key)
			if txReason != "" {
				res.Errors[key] = txReason
			}
		case "REJECTED":
			reject(key, txReason)
		default:
			res.AcceptedKeys = append(res.AcceptedKeys, key)
		}
	}
	return res, nil
}

func (s *Service) ChangesSince(ctx context.Context, userID string, sinceSeq int64, limit int) ([]ChangeItem, error) {
	if limit <= 0 || limit > 200 {
		limit = 100
	}
	rows, err := s.db.Pool.Query(ctx, `
		SELECT so.seq, so.idempotency_key, so.user_id::text, so.scope, so.business_id, so.entity_type, so.entity_id,
		       so.operation, so.client_version, so.payload_json, so.processed_at,
		       COALESCE(b.owner_id = $1, FALSE) AS is_owner,
		       COALESCE(r.data_visibility, '') AS data_visibility
		FROM sync_operations so
		LEFT JOIN businesses b ON b.id = so.business_id
		LEFT JOIN business_memberships m ON m.business_id = so.business_id AND m.user_id = $1 AND m.status = 'ACTIVE'
		LEFT JOIN roles r ON r.id = m.role_id AND r.is_active = TRUE
		WHERE so.seq > $2 AND so.status = 'ACCEPTED'
		  AND (
		      (so.scope = 'PERSONAL' AND so.user_id = $1)
		      OR (so.scope = 'BUSINESS' AND (b.owner_id = $1 OR m.user_id = $1))
		  )
		ORDER BY so.seq ASC
		LIMIT $3
	`, userID, sinceSeq, limit)
	if err != nil {
		return nil, err
	}
	type rawChange struct {
		item           ChangeItem
		opUserID       string
		dataVisibility string
		isOwner        bool
	}
	raw := make([]rawChange, 0)
	for rows.Next() {
		var rc rawChange
		if err := rows.Scan(&rc.item.Seq, &rc.item.IdempotencyKey, &rc.opUserID, &rc.item.Scope, &rc.item.BusinessID, &rc.item.EntityType, &rc.item.EntityID, &rc.item.Operation, &rc.item.ClientVersion, &rc.item.PayloadJSON, &rc.item.ProcessedAt, &rc.isOwner, &rc.dataVisibility); err != nil {
			return nil, err
		}
		raw = append(raw, rc)
	}
	if err := rows.Err(); err != nil {
		return nil, err
	}
	rows.Close()

	out := make([]ChangeItem, 0, len(raw))
	for _, rc := range raw {
		c := rc.item
		if c.Scope == "BUSINESS" && !rc.isOwner && c.BusinessID != nil {
			if strings.EqualFold(rc.dataVisibility, "OWN_RECORDS") && rc.opUserID != userID {
				continue
			}
			perm := viewPermissionForEntity(c.EntityType)
			branchRaw, _, bErr := extractBranchAndAmount(c.EntityType, c.PayloadJSON)
			var branchUUID *string
			if bErr == nil && branchRaw != nil && strings.TrimSpace(*branchRaw) != "" {
				bu := resolveUUID(*c.BusinessID+":BRANCH", *branchRaw)
				branchUUID = &bu
			}
			if _, err := s.biz.AuthorizeWithBranch(ctx, userID, *c.BusinessID, branchUUID, perm); err != nil {
				continue
			}
		}
		out = append(out, c)
	}
	return out, nil
}

func viewPermissionForEntity(entityType string) string {
	switch strings.ToUpper(strings.TrimSpace(entityType)) {
	case "WALLET":
		return "finance.wallets_view"
	case "TRANSACTION", "BUSINESS_TRANSACTION":
		return "finance.income_view"
	case "PRODUCT":
		return "products.view"
	case "STOCK_BATCH", "STOCK_MOVEMENT":
		return "inventory.view"
	case "SALE", "SALE_ITEM":
		return "sales.view"
	case "PURCHASE", "PURCHASE_ITEM":
		return "purchases.view"
	case "CONTACT":
		return "customers.view"
	case "DEBT", "DEBT_REPAYMENT":
		return "debts.view"
	case "SERVICE_ITEM", "SERVICE_ORDER":
		return "sales.view"
	case "EMPLOYEE":
		return "employees.view"
	case "BRANCH":
		return "branches.view"
	case "BUSINESS":
		return "settings.manage"
	default:
		return "dashboard.view"
	}
}

func (s *Service) Status(ctx context.Context, userID string) (map[string]any, error) {
	var accepted, conflicts, rejected int64
	var latestSeq int64
	if err := s.db.Pool.QueryRow(ctx, `SELECT COUNT(*) FROM sync_operations WHERE user_id = $1 AND status = 'ACCEPTED'`, userID).Scan(&accepted); err != nil {
		return nil, err
	}
	if err := s.db.Pool.QueryRow(ctx, `SELECT COUNT(*) FROM sync_conflicts WHERE user_id = $1 AND resolution_status = 'OPEN'`, userID).Scan(&conflicts); err != nil {
		return nil, err
	}
	if err := s.db.Pool.QueryRow(ctx, `SELECT COUNT(*) FROM sync_operations WHERE user_id = $1 AND status = 'REJECTED'`, userID).Scan(&rejected); err != nil {
		return nil, err
	}
	if err := s.db.Pool.QueryRow(ctx, `SELECT COALESCE(MAX(seq),0) FROM sync_operations WHERE user_id = $1`, userID).Scan(&latestSeq); err != nil {
		return nil, err
	}
	return map[string]any{
		"acceptedCount": accepted,
		"openConflicts": conflicts,
		"rejectedCount": rejected,
		"latestSeq":     latestSeq,
		"serverTime":    time.Now().UTC().Format(time.RFC3339),
	}, nil
}
