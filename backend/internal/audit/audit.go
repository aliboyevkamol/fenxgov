package audit

import (
	"context"

	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"
)

type Entry struct {
	BusinessID *string
	ActorID    *string
	ActorType  string // USER / ADMIN
	Action     string
	EntityType string
	EntityID   string
	Summary    string
	IPAddress  string
	RequestID  string
}

func Record(ctx context.Context, pool *pgxpool.Pool, e Entry) error {
	actorType := e.ActorType
	if actorType == "" {
		actorType = "USER"
	}
	_, err := pool.Exec(ctx, `
		INSERT INTO audit_logs (business_id, actor_id, actor_type, action, entity_type, entity_id, summary, ip_address, request_id)
		VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9)
	`, e.BusinessID, e.ActorID, actorType, e.Action, e.EntityType, e.EntityID, e.Summary, e.IPAddress, e.RequestID)
	return err
}

func RecordTx(ctx context.Context, tx pgx.Tx, e Entry) error {
	actorType := e.ActorType
	if actorType == "" {
		actorType = "USER"
	}
	_, err := tx.Exec(ctx, `
		INSERT INTO audit_logs (business_id, actor_id, actor_type, action, entity_type, entity_id, summary, ip_address, request_id)
		VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9)
	`, e.BusinessID, e.ActorID, actorType, e.Action, e.EntityType, e.EntityID, e.Summary, e.IPAddress, e.RequestID)
	return err
}
