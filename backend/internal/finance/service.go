package finance

import (
	"context"
	"errors"
	"strings"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"
	"puldaftar/backend/internal/audit"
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

type Wallet struct {
	ID             string  `json:"id"`
	Scope          string  `json:"scope"`
	BusinessID     *string `json:"businessId,omitempty"`
	BranchID       *string `json:"branchId,omitempty"`
	Name           string  `json:"name"`
	Type           string  `json:"type"`
	Currency       string  `json:"currency"`
	OpeningBalance int64   `json:"openingBalance"`
	Description    string  `json:"description"`
	Balance        int64   `json:"balance"`
}

type Transaction struct {
	ID             string  `json:"id"`
	IdempotencyKey string  `json:"idempotencyKey"`
	Scope          string  `json:"scope"`
	BusinessID     *string `json:"businessId,omitempty"`
	WalletID       string  `json:"walletId"`
	TargetWalletID *string `json:"targetWalletId,omitempty"`
	Type           string  `json:"type"`
	Category       string  `json:"category"`
	Amount         int64   `json:"amount"`
	Currency       string  `json:"currency"`
	Description    string  `json:"description"`
	Status         string  `json:"status"`
}

func (s *Service) ListPersonalWallets(ctx context.Context, userID string) ([]Wallet, error) {
	rows, err := s.db.Pool.Query(ctx, `
		SELECT w.id, w.scope, w.name, w.wallet_type, w.currency, w.opening_balance::bigint, w.description,
		       (w.opening_balance
		        + COALESCE((SELECT SUM(t.amount) FROM financial_transactions t WHERE t.status='COMPLETED' AND ((t.wallet_id=w.id AND t.tx_type IN ('INCOME','OPENING_BALANCE')) OR (t.target_wallet_id=w.id AND t.tx_type='TRANSFER'))), 0)
		        - COALESCE((SELECT SUM(t.amount) FROM financial_transactions t WHERE t.status='COMPLETED' AND t.wallet_id=w.id AND t.tx_type IN ('EXPENSE','REFUND','TRANSFER')), 0)
		       )::bigint
		FROM wallets w
		WHERE w.scope = 'PERSONAL' AND w.owner_id = $1 AND w.is_archived = FALSE
		ORDER BY w.created_at ASC
	`, userID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]Wallet, 0)
	for rows.Next() {
		var w Wallet
		if err := rows.Scan(&w.ID, &w.Scope, &w.Name, &w.Type, &w.Currency, &w.OpeningBalance, &w.Description, &w.Balance); err != nil {
			return nil, err
		}
		out = append(out, w)
	}
	return out, rows.Err()
}

func (s *Service) CreatePersonalWallet(ctx context.Context, userID string, w Wallet) (Wallet, error) {
	w.Name = strings.TrimSpace(w.Name)
	if w.Name == "" {
		return Wallet{}, errors.New("wallet name is required")
	}
	if w.OpeningBalance < 0 {
		return Wallet{}, errors.New("opening balance cannot be negative")
	}
	if w.Currency == "" {
		w.Currency = "UZS"
	}
	if w.Type == "" {
		w.Type = "CASH"
	}
	w.ID = uuid.NewString()
	w.Scope = "PERSONAL"
	_, err := s.db.Pool.Exec(ctx, `
		INSERT INTO wallets (id, scope, owner_id, name, wallet_type, currency, opening_balance, description)
		VALUES ($1, 'PERSONAL', $2, $3, $4, $5, $6, $7)
	`, w.ID, userID, w.Name, w.Type, w.Currency, w.OpeningBalance, w.Description)
	w.Balance = w.OpeningBalance
	return w, err
}

func (s *Service) RecordPersonalTransaction(ctx context.Context, userID string, t Transaction, ip, reqID string) (Transaction, error) {
	if t.Amount <= 0 {
		return Transaction{}, errors.New("amount must be positive integer minor units")
	}
	if t.IdempotencyKey == "" {
		t.IdempotencyKey = uuid.NewString()
	}
	t.ID = uuid.NewString()
	t.Scope = "PERSONAL"
	t.Status = "COMPLETED"
	if t.Currency == "" {
		t.Currency = "UZS"
	}

	txType := strings.ToUpper(strings.TrimSpace(t.Type))
	if txType == "TRANSFER" {
		if t.TargetWalletID == nil || strings.TrimSpace(*t.TargetWalletID) == "" {
			return Transaction{}, errors.New("targetWalletId is required for TRANSFER")
		}
		if strings.TrimSpace(*t.TargetWalletID) == strings.TrimSpace(t.WalletID) {
			return Transaction{}, errors.New("cannot transfer to the same wallet")
		}
	} else if t.TargetWalletID != nil && strings.TrimSpace(*t.TargetWalletID) != "" {
		return Transaction{}, errors.New("targetWalletId is only allowed for TRANSFER")
	} else {
		t.TargetWalletID = nil
	}

	err := s.db.WithTx(ctx, func(tx pgx.Tx) error {
		if err := database.SetRLSUser(ctx, tx, userID); err != nil {
			return err
		}
		// Enforce wallet ownership and active status strictly server-side
		var ownsWallet bool
		if err := tx.QueryRow(ctx, `SELECT EXISTS(SELECT 1 FROM wallets WHERE id = $1 AND scope = 'PERSONAL' AND owner_id = $2 AND is_archived = FALSE)`, t.WalletID, userID).Scan(&ownsWallet); err != nil || !ownsWallet {
			return business.ErrForbidden
		}
		if t.TargetWalletID != nil {
			var ownsTarget bool
			if err := tx.QueryRow(ctx, `SELECT EXISTS(SELECT 1 FROM wallets WHERE id = $1 AND scope = 'PERSONAL' AND owner_id = $2 AND is_archived = FALSE)`, *t.TargetWalletID, userID).Scan(&ownsTarget); err != nil || !ownsTarget {
				return business.ErrForbidden
			}
		}
		tag, err := tx.Exec(ctx, `
			INSERT INTO financial_transactions (id, idempotency_key, scope, wallet_id, target_wallet_id, tx_type, category, amount, currency, description, status, created_by)
			VALUES ($1, $2, 'PERSONAL', $3, $4, $5, $6, $7, $8, $9, 'COMPLETED', $10)
			ON CONFLICT (idempotency_key) DO NOTHING
		`, t.ID, t.IdempotencyKey, t.WalletID, t.TargetWalletID, txType, t.Category, t.Amount, t.Currency, t.Description, userID)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return errors.New("duplicate idempotencyKey")
		}
		return audit.RecordTx(ctx, tx, audit.Entry{ActorID: &userID, Action: "PERSONAL_TX_" + strings.ToUpper(t.Type), EntityType: "TRANSACTION", EntityID: t.ID, Summary: t.Category, IPAddress: ip, RequestID: reqID})
	})
	return t, err
}

func (s *Service) ListPersonalTransactions(ctx context.Context, userID string, limit, offset int) ([]Transaction, error) {
	if limit <= 0 || limit > 200 {
		limit = 50
	}
	if offset < 0 {
		offset = 0
	}
	rows, err := s.db.Pool.Query(ctx, `
		SELECT t.id, t.idempotency_key, t.scope, t.wallet_id, t.target_wallet_id, t.tx_type, t.category, t.amount::bigint, t.currency, COALESCE(t.description,''), t.status
		FROM financial_transactions t
		JOIN wallets w ON w.id = t.wallet_id
		WHERE t.scope = 'PERSONAL' AND w.owner_id = $1
		ORDER BY t.occurred_at DESC
		LIMIT $2 OFFSET $3
	`, userID, limit, offset)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]Transaction, 0)
	for rows.Next() {
		var t Transaction
		if err := rows.Scan(&t.ID, &t.IdempotencyKey, &t.Scope, &t.WalletID, &t.TargetWalletID, &t.Type, &t.Category, &t.Amount, &t.Currency, &t.Description, &t.Status); err != nil {
			return nil, err
		}
		out = append(out, t)
	}
	return out, rows.Err()
}

type PnLReport struct {
	TotalSales        int64 `json:"totalSales"`
	TotalCOGS         int64 `json:"totalCogs"`
	GrossProfit       int64 `json:"grossProfit"`
	OperatingExpenses int64 `json:"operatingExpenses"`
	NetResult         int64 `json:"netResult"`
}

func (s *Service) GetBusinessPnL(ctx context.Context, userID, businessID string, branchID *string) (PnLReport, error) {
	if _, err := s.biz.AuthorizeWithBranch(ctx, userID, businessID, branchID, "reports.pnl"); err != nil {
		return PnLReport{}, err
	}
	var branchArg *string
	if branchID != nil && strings.TrimSpace(*branchID) != "" {
		b := strings.TrimSpace(*branchID)
		branchArg = &b
	}
	var r PnLReport
	if branchArg != nil {
		if err := s.db.Pool.QueryRow(ctx, `
			SELECT COALESCE(SUM(total_amount),0)::bigint
			FROM sales
			WHERE business_id=$1 AND branch_id=$2 AND status='COMPLETED'
		`, businessID, *branchArg).Scan(&r.TotalSales); err != nil {
			return PnLReport{}, err
		}
		if err := s.db.Pool.QueryRow(ctx, `
			SELECT COALESCE(SUM(si.purchase_cost * si.quantity),0)::bigint
			FROM sale_items si JOIN sales s ON s.id = si.sale_id
			WHERE s.business_id=$1 AND s.branch_id=$2 AND s.status='COMPLETED'
		`, businessID, *branchArg).Scan(&r.TotalCOGS); err != nil {
			return PnLReport{}, err
		}
		if err := s.db.Pool.QueryRow(ctx, `
			SELECT COALESCE(SUM(amount),0)::bigint
			FROM financial_transactions
			WHERE business_id=$1 AND branch_id=$2 AND scope='BUSINESS' AND status='COMPLETED' AND tx_type='EXPENSE' AND COALESCE(ref_type,'') != 'PURCHASE'
		`, businessID, *branchArg).Scan(&r.OperatingExpenses); err != nil {
			return PnLReport{}, err
		}
	} else {
		if err := s.db.Pool.QueryRow(ctx, `SELECT COALESCE(SUM(total_amount),0)::bigint FROM sales WHERE business_id=$1 AND status='COMPLETED'`, businessID).Scan(&r.TotalSales); err != nil {
			return PnLReport{}, err
		}
		if err := s.db.Pool.QueryRow(ctx, `
			SELECT COALESCE(SUM(si.purchase_cost * si.quantity),0)::bigint
			FROM sale_items si JOIN sales s ON s.id = si.sale_id
			WHERE s.business_id=$1 AND s.status='COMPLETED'
		`, businessID).Scan(&r.TotalCOGS); err != nil {
			return PnLReport{}, err
		}
		if err := s.db.Pool.QueryRow(ctx, `
			SELECT COALESCE(SUM(amount),0)::bigint
			FROM financial_transactions
			WHERE business_id=$1 AND scope='BUSINESS' AND status='COMPLETED' AND tx_type='EXPENSE' AND COALESCE(ref_type,'') != 'PURCHASE'
		`, businessID).Scan(&r.OperatingExpenses); err != nil {
			return PnLReport{}, err
		}
	}
	r.GrossProfit = r.TotalSales - r.TotalCOGS
	r.NetResult = r.GrossProfit - r.OperatingExpenses
	return r, nil
}
