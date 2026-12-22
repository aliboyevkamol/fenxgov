package sync

import (
	"context"
	"encoding/json"
	"errors"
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
	AcceptedKeys []string `json:"acceptedKeys"`
	ConflictKeys []string `json:"conflictKeys"`
	RejectedKeys []string `json:"rejectedKeys"`
	LatestSeq    int64    `json:"latestSeq"`
	ServerTime   string   `json:"serverTime"`
}

type ChangeItem struct {
	Seq            int64           `json:"seq"`
	IdempotencyKey string          `json:"idempotencyKey"`
	Scope          string          `json:"scope"`
	BusinessID     *string         `json:"businessId,omitempty"`
	EntityType     string          `json:"entityType"`
	EntityID       string          `json:"entityId"`
	Operation      string          `json:"operation"`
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
		ServerTime:   time.Now().UTC().Format(time.RFC3339),
	}

	for _, op := range ops {
		key := strings.TrimSpace(op.IdempotencyKey)
		if key == "" || strings.TrimSpace(op.EntityType) == "" || strings.TrimSpace(op.EntityID) == "" {
			res.RejectedKeys = append(res.RejectedKeys, key)
			continue
		}
		scope := strings.ToUpper(strings.TrimSpace(op.Scope))
		if scope == "" {
			if op.BusinessID != nil && *op.BusinessID != "" {
				scope = "BUSINESS"
			} else {
				scope = "PERSONAL"
			}
		}
		// Enforce authorization on every business-scoped mutation in the batch!
		if scope == "BUSINESS" {
			if op.BusinessID == nil || *op.BusinessID == "" {
				res.RejectedKeys = append(res.RejectedKeys, key)
				continue
			}
			if err := s.biz.Authorize(ctx, userID, *op.BusinessID, ""); err != nil {
				res.RejectedKeys = append(res.RejectedKeys, key)
				continue
			}
		}
		payload := op.PayloadJSON
		if len(payload) == 0 {
			payload = json.RawMessage(`{}`)
		}
		if !json.Valid(payload) {
			res.RejectedKeys = append(res.RejectedKeys, key)
			continue
		}
		ver := op.ClientVersion
		if ver <= 0 {
			ver = 1
		}

		err := s.db.WithTx(ctx, func(tx pgx.Tx) error {
			// Check idempotency first — already accepted keys are acknowledged safely without duplicating data.
			var existingStatus string
			var existingSeq int64
			err := tx.QueryRow(ctx, `SELECT status, seq FROM sync_operations WHERE idempotency_key = $1`, key).Scan(&existingStatus, &existingSeq)
			if err == nil {
				if existingSeq > res.LatestSeq {
					res.LatestSeq = existingSeq
				}
				switch existingStatus {
				case "CONFLICT":
					res.ConflictKeys = append(res.ConflictKeys, key)
				case "REJECTED":
					res.RejectedKeys = append(res.RejectedKeys, key)
				default:
					res.AcceptedKeys = append(res.AcceptedKeys, key)
				}
				return nil
			}

			// Detect financial version conflict: if server already has a newer committed version for this entity, preserve both versions!
			var maxServerVer int64
			var serverPayload []byte
			err = tx.QueryRow(ctx, `
				SELECT client_version, payload_json
				FROM sync_operations
				WHERE user_id = $1 AND entity_type = $2 AND entity_id = $3 AND status = 'ACCEPTED'
				ORDER BY client_version DESC, seq DESC LIMIT 1
			`, userID, op.EntityType, op.EntityID).Scan(&maxServerVer, &serverPayload)
			if err == nil && ver < maxServerVer {
				_, _ = tx.Exec(ctx, `
					INSERT INTO sync_conflicts (idempotency_key, user_id, business_id, entity_type, entity_id, client_payload, server_payload)
					VALUES ($1, $2, $3, $4, $5, $6, $7)
				`, key, userID, op.BusinessID, op.EntityType, op.EntityID, payload, serverPayload)
				var seq int64
				_ = tx.QueryRow(ctx, `
					INSERT INTO sync_operations (idempotency_key, user_id, business_id, scope, entity_type, entity_id, operation, client_version, payload_json, status, server_message)
					VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, 'CONFLICT', 'Stale client version preserved for safe review')
					RETURNING seq
				`, key, userID, op.BusinessID, scope, op.EntityType, op.EntityID, strings.ToUpper(op.Operation), ver, payload).Scan(&seq)
				if seq > res.LatestSeq {
					res.LatestSeq = seq
				}
				res.ConflictKeys = append(res.ConflictKeys, key)
				return nil
			}

			var seq int64
			if err := tx.QueryRow(ctx, `
				INSERT INTO sync_operations (idempotency_key, user_id, business_id, scope, entity_type, entity_id, operation, client_version, payload_json, status)
				VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, 'ACCEPTED')
				RETURNING seq
			`, key, userID, op.BusinessID, scope, op.EntityType, op.EntityID, strings.ToUpper(op.Operation), ver, payload).Scan(&seq); err != nil {
				return err
			}
			if seq > res.LatestSeq {
				res.LatestSeq = seq
			}
			res.AcceptedKeys = append(res.AcceptedKeys, key)
			return nil
		})
		if err != nil {
			res.RejectedKeys = append(res.RejectedKeys, key)
		}
	}
	return res, nil
}

func (s *Service) ChangesSince(ctx context.Context, userID string, sinceSeq int64, limit int) ([]ChangeItem, error) {
	if limit <= 0 || limit > 200 {
		limit = 100
	}
	rows, err := s.db.Pool.Query(ctx, `
		SELECT so.seq, so.idempotency_key, so.scope, so.business_id, so.entity_type, so.entity_id, so.operation, so.payload_json, so.processed_at
		FROM sync_operations so
		LEFT JOIN business_memberships m ON m.business_id = so.business_id AND m.user_id = $1 AND m.status = 'ACTIVE'
		WHERE so.seq > $2 AND so.status = 'ACCEPTED'
		  AND ((so.scope = 'PERSONAL' AND so.user_id = $1) OR (so.scope = 'BUSINESS' AND m.user_id = $1))
		ORDER BY so.seq ASC
		LIMIT $3
	`, userID, sinceSeq, limit)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]ChangeItem, 0)
	for rows.Next() {
		var c ChangeItem
		if err := rows.Scan(&c.Seq, &c.IdempotencyKey, &c.Scope, &c.BusinessID, &c.EntityType, &c.EntityID, &c.Operation, &c.PayloadJSON, &c.ProcessedAt); err != nil {
			return nil, err
		}
		out = append(out, c)
	}
	return out, rows.Err()
}

func (s *Service) Status(ctx context.Context, userID string) (map[string]any, error) {
	var accepted, conflicts int64
	var latestSeq int64
	_ = s.db.Pool.QueryRow(ctx, `SELECT COUNT(*) FROM sync_operations WHERE user_id = $1 AND status = 'ACCEPTED'`, userID).Scan(&accepted)
	_ = s.db.Pool.QueryRow(ctx, `SELECT COUNT(*) FROM sync_conflicts WHERE user_id = $1 AND resolution_status = 'OPEN'`, userID).Scan(&conflicts)
	_ = s.db.Pool.QueryRow(ctx, `SELECT COALESCE(MAX(seq),0) FROM sync_operations WHERE user_id = $1`, userID).Scan(&latestSeq)
	return map[string]any{
		"acceptedCount": accepted,
		"openConflicts": conflicts,
		"latestSeq":     latestSeq,
		"serverTime":    time.Now().UTC().Format(time.RFC3339),
	}, nil
}
