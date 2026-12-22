package sync

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"strings"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"
)

var (
	ErrUnsupportedEntity    = errors.New("unsupported entity type")
	ErrUnsupportedOperation = errors.New("unsupported operation for entity type")
	ErrInvalidPayload       = errors.New("invalid payload schema")
	ErrApprovalLimit        = errors.New("amount exceeds role approval limit")
)

var supportedOps = map[string]bool{
	"CREATE": true,
	"UPDATE": true,
	"DELETE": true,
	"VOID":   true,
}

// RequiredPermission maps every supported (scope, entityType, operation) to an explicit canonical RBAC permission.
// Unknown entity types or unsupported operations are strictly rejected — NEVER allowed by empty permission.
func RequiredPermission(scope, entityType, operation string) (perm string, known bool, opValid bool) {
	et := strings.ToUpper(strings.TrimSpace(entityType))
	op := strings.ToUpper(strings.TrimSpace(operation))
	sc := strings.ToUpper(strings.TrimSpace(scope))

	if !supportedOps[op] {
		return "", true, false
	}

	// Personal entities are isolated to the authenticated owner (checked via user_id/owner_id).
	if sc == "PERSONAL" {
		switch et {
		case "PERSONAL_WALLET", "WALLET", "PERSONAL_TRANSACTION", "TRANSACTION",
			"BUDGET", "SAVINGS_GOAL", "SAVINGS_CONTRIBUTION", "RECURRING_TRANSACTION", "CUSTOM_CATEGORY":
			return "personal.own", true, true
		default:
			return "", false, true
		}
	}

	// Business entities require explicit non-empty permission codes.
	switch et {
	case "WALLET", "BUSINESS_WALLET":
		return "finance.wallets_manage", true, true
	case "TRANSACTION", "BUSINESS_TRANSACTION":
		switch op {
		case "CREATE":
			return "finance.income_create", true, true
		case "UPDATE", "VOID", "DELETE":
			return "finance.wallets_manage", true, true
		default:
			return "", true, false
		}
	case "PRODUCT":
		switch op {
		case "CREATE":
			return "products.create", true, true
		case "UPDATE":
			return "products.edit", true, true
		case "DELETE", "VOID":
			return "products.archive", true, true
		default:
			return "", true, false
		}
	case "STOCK_BATCH":
		if op == "CREATE" || op == "UPDATE" {
			return "inventory.stock_in", true, true
		}
		return "inventory.adjust", true, true
	case "STOCK_MOVEMENT":
		return "inventory.adjust", true, true
	case "SALE":
		switch op {
		case "CREATE":
			return "sales.create", true, true
		case "UPDATE":
			return "sales.edit", true, true
		case "VOID":
			return "sales.refund", true, true
		case "DELETE":
			return "sales.cancel", true, true
		default:
			return "", true, false
		}
	case "SALE_ITEM":
		return "sales.create", true, true
	case "PURCHASE":
		if op == "CREATE" || op == "UPDATE" {
			return "purchases.create", true, true
		}
		return "purchases.pay", true, true
	case "PURCHASE_ITEM":
		return "purchases.create", true, true
	case "CONTACT", "CUSTOMER":
		return "customers.manage", true, true
	case "SUPPLIER":
		return "suppliers.manage", true, true
	case "DEBT":
		if op == "CREATE" {
			return "debts.create", true, true
		}
		return "debts.repay", true, true
	case "DEBT_REPAYMENT":
		return "debts.repay", true, true
	case "SERVICE_ITEM":
		return "services.manage", true, true
	case "SERVICE_ORDER":
		if op == "CREATE" {
			return "services.orders_create", true, true
		}
		return "services.orders_complete", true, true
	case "EMPLOYEE", "MEMBERSHIP":
		if op == "CREATE" {
			return "employees.invite", true, true
		}
		return "employees.edit", true, true
	case "BRANCH":
		return "branches.manage", true, true
	case "BUSINESS":
		return "settings.manage", true, true
	default:
		return "", false, true
	}
}

// resolveUUID accepts canonical UUIDs directly or deterministically hashes client string IDs
// scoped by owner/business so foreign keys remain consistent inside PostgreSQL UUID columns.
func resolveUUID(scopeKey, raw string) string {
	t := strings.TrimSpace(raw)
	if t == "" {
		return ""
	}
	if parsed, err := uuid.Parse(t); err == nil {
		return parsed.String()
	}
	return uuid.NewSHA1(uuid.NameSpaceOID, []byte(scopeKey+":"+t)).String()
}

func extractBranchAndAmount(entityType string, payload json.RawMessage) (branchID *string, amount int64, err error) {
	var m map[string]any
	if err := json.Unmarshal(payload, &m); err != nil {
		return nil, 0, fmt.Errorf("%w: must be JSON object", ErrInvalidPayload)
	}
	if v := strField(m, "branchId", "branch_id"); v != "" {
		branchID = &v
	}
	switch strings.ToUpper(entityType) {
	case "TRANSACTION", "BUSINESS_TRANSACTION", "PERSONAL_TRANSACTION", "DEBT_REPAYMENT":
		amount = intField(m, "amount")
	case "SALE", "PURCHASE", "SERVICE_ORDER":
		amount = intField(m, "totalAmount", "total_amount")
	case "DEBT":
		amount = intField(m, "originalAmount", "original_amount", "amount")
	}
	return branchID, amount, nil
}

func resolveTxPermission(op string, payload json.RawMessage) string {
	if strings.ToUpper(op) != "CREATE" {
		return "finance.wallets_manage"
	}
	var m map[string]any
	if err := json.Unmarshal(payload, &m); err != nil {
		return "finance.income_create"
	}
	switch strings.ToUpper(strField(m, "type", "txType", "tx_type")) {
	case "EXPENSE", "REFUND":
		return "expenses.create"
	case "TRANSFER":
		return "finance.transfer"
	default:
		return "finance.income_create"
	}
}

func applyEntityTx(ctx context.Context, tx pgx.Tx, userID string, scope string, businessID *string, entityType, entityID, op string, version int64, payload json.RawMessage) error {
	var m map[string]any
	if err := json.Unmarshal(payload, &m); err != nil {
		return fmt.Errorf("%w: JSON object required", ErrInvalidPayload)
	}
	et := strings.ToUpper(strings.TrimSpace(entityType))
	operation := strings.ToUpper(strings.TrimSpace(op))
	scopePrefix := userID
	if businessID != nil && *businessID != "" {
		scopePrefix = *businessID
	}
	id := resolveUUID(scopePrefix+":"+et, entityID)
	if id == "" {
		return fmt.Errorf("%w: missing entityId", ErrInvalidPayload)
	}

	switch et {
	case "PERSONAL_WALLET", "WALLET", "BUSINESS_WALLET":
		return applyWallet(ctx, tx, userID, scope, businessID, id, operation, version, m)
	case "PERSONAL_TRANSACTION", "TRANSACTION", "BUSINESS_TRANSACTION":
		return applyTransaction(ctx, tx, userID, scope, businessID, id, operation, version, m)
	case "PRODUCT":
		return applyProduct(ctx, tx, *businessID, id, operation, version, m)
	case "STOCK_BATCH":
		return applyStockBatch(ctx, tx, *businessID, id, operation, version, m)
	case "STOCK_MOVEMENT":
		return applyStockMovement(ctx, tx, userID, *businessID, id, m)
	case "SALE":
		return applySale(ctx, tx, userID, *businessID, id, operation, version, m)
	case "SALE_ITEM":
		return applySaleItem(ctx, tx, *businessID, id, m)
	case "PURCHASE":
		return applyPurchase(ctx, tx, userID, *businessID, id, operation, version, m)
	case "PURCHASE_ITEM":
		return applyPurchaseItem(ctx, tx, *businessID, id, m)
	case "CONTACT", "CUSTOMER", "SUPPLIER":
		return applyContact(ctx, tx, *businessID, et, id, operation, version, m)
	case "DEBT":
		return applyDebt(ctx, tx, *businessID, id, operation, version, m)
	case "DEBT_REPAYMENT":
		return applyDebtRepayment(ctx, tx, userID, *businessID, id, m)
	case "SERVICE_ITEM":
		return applyServiceItem(ctx, tx, *businessID, id, operation, version, m)
	case "SERVICE_ORDER":
		return applyServiceOrder(ctx, tx, userID, *businessID, id, operation, version, m)
	case "BRANCH":
		return applyBranch(ctx, tx, *businessID, id, operation, version, m)
	case "BUSINESS":
		return applyBusiness(ctx, tx, *businessID, operation, version, m)
	case "EMPLOYEE", "MEMBERSHIP":
		return applyMembership(ctx, tx, *businessID, id, operation, version, m)
	case "BUDGET":
		return applyBudget(ctx, tx, userID, id, operation, version, m)
	case "SAVINGS_GOAL":
		return applySavingsGoal(ctx, tx, userID, id, operation, version, m)
	case "SAVINGS_CONTRIBUTION":
		return applySavingsContribution(ctx, tx, userID, id, m)
	case "RECURRING_TRANSACTION":
		return applyRecurringTransaction(ctx, tx, userID, scope, businessID, id, operation, version, m)
	case "CUSTOM_CATEGORY":
		return applyCustomCategory(ctx, tx, userID, scope, businessID, id, operation, version, m)
	default:
		return ErrUnsupportedEntity
	}
}

func requireBusinessBranch(ctx context.Context, tx pgx.Tx, businessID, branchID string) error {
	var ok bool
	if err := tx.QueryRow(ctx, `SELECT EXISTS(SELECT 1 FROM branches WHERE id = $1 AND business_id = $2)`, branchID, businessID).Scan(&ok); err != nil {
		return err
	}
	if !ok {
		return fmt.Errorf("%w: branch does not belong to business", ErrInvalidPayload)
	}
	return nil
}

func requireBusinessEntity(ctx context.Context, tx pgx.Tx, table, id, businessID string) error {
	var query string
	switch table {
	case "products":
		query = `SELECT EXISTS(SELECT 1 FROM products WHERE id = $1 AND business_id = $2)`
	case "stock_batches":
		query = `SELECT EXISTS(SELECT 1 FROM stock_batches WHERE id = $1 AND business_id = $2)`
	case "sales":
		query = `SELECT EXISTS(SELECT 1 FROM sales WHERE id = $1 AND business_id = $2)`
	case "purchases":
		query = `SELECT EXISTS(SELECT 1 FROM purchases WHERE id = $1 AND business_id = $2)`
	case "contacts":
		query = `SELECT EXISTS(SELECT 1 FROM contacts WHERE id = $1 AND business_id = $2)`
	case "service_items":
		query = `SELECT EXISTS(SELECT 1 FROM service_items WHERE id = $1 AND business_id = $2)`
	default:
		return fmt.Errorf("%w: unsupported fk verification table", ErrInvalidPayload)
	}
	var ok bool
	if err := tx.QueryRow(ctx, query, id, businessID).Scan(&ok); err != nil {
		return err
	}
	if !ok {
		return fmt.Errorf("%w: referenced %s record not found in business", ErrInvalidPayload, table)
	}
	return nil
}

func applyWallet(ctx context.Context, tx pgx.Tx, userID, scope string, businessID *string, id, op string, version int64, m map[string]any) error {
	if op == "DELETE" || op == "VOID" {
		tag, err := tx.Exec(ctx, `
			UPDATE wallets SET is_archived = TRUE, is_active = FALSE, version = $2, updated_at = NOW()
			WHERE id = $1 AND (($3 = 'PERSONAL' AND owner_id = $4) OR ($3 = 'BUSINESS' AND business_id = $5))
		`, id, version, scope, userID, businessID)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return fmt.Errorf("%w: wallet not found or not owned", ErrInvalidPayload)
		}
		return nil
	}
	name := strField(m, "name")
	if name == "" {
		return fmt.Errorf("%w: wallet name is required", ErrInvalidPayload)
	}
	wType := strDefault(strField(m, "type", "walletType", "wallet_type"), "CASH")
	currency := strDefault(strField(m, "currency"), "UZS")
	opening := intField(m, "openingBalance", "opening_balance")
	if opening < 0 {
		return fmt.Errorf("%w: openingBalance cannot be negative", ErrInvalidPayload)
	}
	desc := strField(m, "description")
	archived := boolField(m, "isArchived", "is_archived")
	var branchID *string
	if b := strField(m, "branchId", "branch_id"); b != "" && businessID != nil {
		rb := resolveUUID(*businessID+":BRANCH", b)
		if err := requireBusinessBranch(ctx, tx, *businessID, rb); err != nil {
			return err
		}
		branchID = &rb
	}
	if op == "CREATE" {
		_, err := tx.Exec(ctx, `
			INSERT INTO wallets (id, scope, owner_id, business_id, branch_id, name, wallet_type, currency, opening_balance, description, is_archived, is_active, version, updated_at)
			VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, NOT $11, $12, NOW())
		`, id, scope, userID, businessID, branchID, name, wType, currency, opening, desc, archived, version)
		return err
	}
	tag, err := tx.Exec(ctx, `
		UPDATE wallets SET
			name = $5,
			wallet_type = $6,
			description = $7,
			is_archived = $8,
			is_active = NOT $8,
			version = GREATEST(version, $9),
			updated_at = NOW()
		WHERE id = $1 AND (($2 = 'PERSONAL' AND owner_id = $3) OR ($2 = 'BUSINESS' AND business_id = $4))
	`, id, scope, userID, businessID, name, wType, desc, archived, version)
	if err != nil {
		return err
	}
	if tag.RowsAffected() == 0 {
		return fmt.Errorf("%w: wallet not found or not owned", ErrInvalidPayload)
	}
	return nil
}

func verifyWalletOwnership(ctx context.Context, tx pgx.Tx, scope, userID string, businessID *string, walletID string) error {
	var owns bool
	var err error
	if scope == "PERSONAL" {
		err = tx.QueryRow(ctx, `SELECT EXISTS(SELECT 1 FROM wallets WHERE id = $1 AND scope = 'PERSONAL' AND owner_id = $2)`, walletID, userID).Scan(&owns)
	} else {
		err = tx.QueryRow(ctx, `SELECT EXISTS(SELECT 1 FROM wallets WHERE id = $1 AND scope = 'BUSINESS' AND business_id = $2)`, walletID, businessID).Scan(&owns)
	}
	if err != nil {
		return err
	}
	if !owns {
		return fmt.Errorf("%w: wallet not found or not owned in scope", ErrInvalidPayload)
	}
	return nil
}

func applyTransaction(ctx context.Context, tx pgx.Tx, userID, scope string, businessID *string, id, op string, version int64, m map[string]any) error {
	if op == "VOID" || op == "DELETE" {
		tag, err := tx.Exec(ctx, `
			UPDATE financial_transactions SET status = 'VOIDED', version = $2, updated_at = NOW()
			WHERE id = $1 AND ((scope = 'PERSONAL' AND created_by = $3) OR (scope = 'BUSINESS' AND business_id = $4))
		`, id, version, userID, businessID)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return fmt.Errorf("%w: transaction not found or not owned", ErrInvalidPayload)
		}
		return nil
	}
	amount := intField(m, "amount")
	if amount <= 0 {
		return fmt.Errorf("%w: transaction amount must be positive", ErrInvalidPayload)
	}
	scopePrefix := userID
	if businessID != nil && *businessID != "" {
		scopePrefix = *businessID
	}
	walletRaw := strField(m, "walletId", "wallet_id")
	if walletRaw == "" {
		return fmt.Errorf("%w: walletId is required", ErrInvalidPayload)
	}
	walletID := resolveUUID(scopePrefix+":WALLET", walletRaw)
	if scope == "PERSONAL" {
		walletID = resolveUUID(userID+":PERSONAL_WALLET", walletRaw)
	}
	if err := verifyWalletOwnership(ctx, tx, scope, userID, businessID, walletID); err != nil {
		return err
	}

	txType := strings.ToUpper(strDefault(strField(m, "type", "txType", "tx_type"), "EXPENSE"))
	switch txType {
	case "INCOME", "EXPENSE", "TRANSFER", "ADJUSTMENT", "REFUND", "OPENING_BALANCE":
	default:
		return fmt.Errorf("%w: invalid txType %s", ErrInvalidPayload, txType)
	}

	var targetWalletID *string
	tw := strField(m, "targetWalletId", "target_wallet_id")
	if txType == "TRANSFER" {
		if tw == "" {
			return fmt.Errorf("%w: targetWalletId is required for TRANSFER", ErrInvalidPayload)
		}
		rtw := resolveUUID(scopePrefix+":WALLET", tw)
		if scope == "PERSONAL" {
			rtw = resolveUUID(userID+":PERSONAL_WALLET", tw)
		}
		if rtw == walletID {
			return fmt.Errorf("%w: cannot transfer to the same wallet", ErrInvalidPayload)
		}
		if err := verifyWalletOwnership(ctx, tx, scope, userID, businessID, rtw); err != nil {
			return err
		}
		targetWalletID = &rtw
	} else if tw != "" {
		return fmt.Errorf("%w: targetWalletId is only valid for TRANSFER", ErrInvalidPayload)
	}

	var branchID *string
	if b := strField(m, "branchId", "branch_id"); b != "" && businessID != nil {
		rb := resolveUUID(*businessID+":BRANCH", b)
		if err := requireBusinessBranch(ctx, tx, *businessID, rb); err != nil {
			return err
		}
		branchID = &rb
	}
	category := strDefault(strField(m, "category"), "Umumiy")
	currency := strDefault(strField(m, "currency"), "UZS")
	desc := strField(m, "description")
	party := strField(m, "partyName", "party_name")
	idem := strDefault(strField(m, "idempotencyKey", "idempotency_key"), "sync:"+id)
	status := strings.ToUpper(strDefault(strField(m, "status"), "COMPLETED"))
	if status != "COMPLETED" && status != "PENDING" && status != "VOIDED" {
		return fmt.Errorf("%w: invalid transaction status %s", ErrInvalidPayload, status)
	}
	occurredAt := timeField(m, "occurredAt", "occurred_at")

	if op == "CREATE" {
		_, err := tx.Exec(ctx, `
			INSERT INTO financial_transactions (id, idempotency_key, scope, business_id, branch_id, wallet_id, target_wallet_id, tx_type, category, amount, currency, description, party_name, status, created_by, occurred_at, version, updated_at)
			VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12, $13, $14, $15, $16, $17, NOW())
		`, id, idem, scope, businessID, branchID, walletID, targetWalletID, txType, category, amount, currency, desc, party, status, userID, occurredAt, version)
		return err
	}
	// Never allow UPDATE to silently drop amount changes or resurrect a VOIDED transaction.
	tag, err := tx.Exec(ctx, `
		UPDATE financial_transactions SET
			category = $4,
			amount = $5,
			description = $6,
			party_name = $7,
			status = $8,
			version = GREATEST(version, $9),
			updated_at = NOW()
		WHERE id = $1
		  AND status <> 'VOIDED'
		  AND ((scope = 'PERSONAL' AND created_by = $2) OR (scope = 'BUSINESS' AND business_id = $3))
	`, id, userID, businessID, category, amount, desc, party, status, version)
	if err != nil {
		return err
	}
	if tag.RowsAffected() == 0 {
		return fmt.Errorf("%w: transaction not found, not owned, or already voided", ErrInvalidPayload)
	}
	return nil
}

func applyProduct(ctx context.Context, tx pgx.Tx, businessID, id, op string, version int64, m map[string]any) error {
	if op == "DELETE" || op == "VOID" {
		tag, err := tx.Exec(ctx, `UPDATE products SET is_active = FALSE, version = $2, updated_at = NOW() WHERE id = $1 AND business_id = $3`, id, version, businessID)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return fmt.Errorf("%w: product not found in business", ErrInvalidPayload)
		}
		return nil
	}
	name := strField(m, "name")
	if name == "" {
		return fmt.Errorf("%w: product name is required", ErrInvalidPayload)
	}
	pPrice := intField(m, "purchasePrice", "purchase_price")
	sPrice := intField(m, "sellingPrice", "selling_price")
	if pPrice < 0 || sPrice < 0 {
		return fmt.Errorf("%w: product prices cannot be negative", ErrInvalidPayload)
	}
	if op == "CREATE" {
		_, err := tx.Exec(ctx, `
			INSERT INTO products (id, business_id, name, sku, barcode, category, description, purchase_price, selling_price, unit, min_stock, track_expiry, is_active, version, updated_at)
			VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12, $13, $14, NOW())
		`, id, businessID, name, strField(m, "sku"), strField(m, "barcode"),
			strDefault(strField(m, "category"), "Umumiy"), strField(m, "description"),
			pPrice, sPrice, strDefault(strField(m, "unit"), "dona"),
			floatFieldDefault(m, 5, "minStock", "min_stock"),
			boolField(m, "trackExpiry", "track_expiry"),
			boolFieldDefault(m, true, "isActive", "is_active"), version)
		return err
	}
	tag, err := tx.Exec(ctx, `
		UPDATE products SET
			name = $3, sku = $4, barcode = $5, category = $6, description = $7,
			purchase_price = $8, selling_price = $9, unit = $10, min_stock = $11,
			track_expiry = $12, is_active = $13, version = GREATEST(version, $14), updated_at = NOW()
		WHERE id = $1 AND business_id = $2
	`, id, businessID, name, strField(m, "sku"), strField(m, "barcode"),
		strDefault(strField(m, "category"), "Umumiy"), strField(m, "description"),
		pPrice, sPrice, strDefault(strField(m, "unit"), "dona"),
		floatFieldDefault(m, 5, "minStock", "min_stock"),
		boolField(m, "trackExpiry", "track_expiry"),
		boolFieldDefault(m, true, "isActive", "is_active"), version)
	if err != nil {
		return err
	}
	if tag.RowsAffected() == 0 {
		return fmt.Errorf("%w: product not found in business", ErrInvalidPayload)
	}
	return nil
}

func applyStockBatch(ctx context.Context, tx pgx.Tx, businessID, id, op string, version int64, m map[string]any) error {
	productRaw := strField(m, "productId", "product_id")
	branchRaw := strField(m, "branchId", "branch_id")
	if productRaw == "" || branchRaw == "" {
		return fmt.Errorf("%w: productId and branchId required", ErrInvalidPayload)
	}
	branchID := resolveUUID(businessID+":BRANCH", branchRaw)
	productID := resolveUUID(businessID+":PRODUCT", productRaw)
	if err := requireBusinessBranch(ctx, tx, businessID, branchID); err != nil {
		return err
	}
	if err := requireBusinessEntity(ctx, tx, "products", productID, businessID); err != nil {
		return err
	}
	qtyInit := floatFieldDefault(m, 0, "qtyInitial", "qty_initial", "quantity")
	qtyRem := floatFieldDefault(m, qtyInit, "qtyRemaining", "qty_remaining")
	if qtyInit <= 0 || qtyRem < 0 {
		return fmt.Errorf("%w: invalid batch quantities", ErrInvalidPayload)
	}
	var expiry *string
	if e := strField(m, "expiryDate", "expiry_date"); e != "" {
		expiry = &e
	}
	var mfg *string
	if mg := strField(m, "manufactureDate", "manufacture_date"); mg != "" {
		mfg = &mg
	}
	_, err := tx.Exec(ctx, `
		INSERT INTO stock_batches (id, business_id, branch_id, product_id, batch_code, qty_initial, qty_remaining, purchase_cost, supplier_name, manufacture_date, expiry_date, version, updated_at)
		VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, NULLIF($10,'')::date, NULLIF($11,'')::date, $12, NOW())
		ON CONFLICT (id) DO UPDATE SET
			qty_remaining = EXCLUDED.qty_remaining,
			purchase_cost = EXCLUDED.purchase_cost,
			expiry_date = EXCLUDED.expiry_date,
			version = GREATEST(stock_batches.version, EXCLUDED.version),
			updated_at = NOW()
		WHERE stock_batches.business_id = $2
	`, id, businessID, branchID, productID,
		strDefault(strField(m, "batchCode", "batch_code"), "BATCH-"+id[:8]),
		qtyInit, qtyRem, intField(m, "purchaseCost", "purchase_cost"),
		strField(m, "supplierName", "supplier_name"), deref(mfg), deref(expiry), version)
	return err
}

func applyStockMovement(ctx context.Context, tx pgx.Tx, userID, businessID, id string, m map[string]any) error {
	productRaw := strField(m, "productId", "product_id")
	branchRaw := strField(m, "branchId", "branch_id")
	qty := floatFieldDefault(m, 0, "quantity")
	if productRaw == "" || branchRaw == "" || qty <= 0 {
		return fmt.Errorf("%w: productId, branchId and positive quantity required", ErrInvalidPayload)
	}
	branchID := resolveUUID(businessID+":BRANCH", branchRaw)
	productID := resolveUUID(businessID+":PRODUCT", productRaw)
	if err := requireBusinessBranch(ctx, tx, businessID, branchID); err != nil {
		return err
	}
	if err := requireBusinessEntity(ctx, tx, "products", productID, businessID); err != nil {
		return err
	}
	var batchID *string
	if b := strField(m, "batchId", "batch_id"); b != "" {
		rb := resolveUUID(businessID+":STOCK_BATCH", b)
		if err := requireBusinessEntity(ctx, tx, "stock_batches", rb, businessID); err != nil {
			return err
		}
		batchID = &rb
	}
	idem := strDefault(strField(m, "idempotencyKey", "idempotency_key"), "sync:"+id)
	_, err := tx.Exec(ctx, `
		INSERT INTO stock_movements (id, idempotency_key, business_id, branch_id, product_id, batch_id, movement_type, quantity, unit_cost, ref_type, note, created_by)
		VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12)
		ON CONFLICT (idempotency_key) DO NOTHING
	`, id, idem, businessID, branchID, productID,
		batchID, strings.ToUpper(strDefault(strField(m, "movementType", "movement_type"), "ADJUSTMENT")),
		qty, intField(m, "unitCost", "unit_cost"), strField(m, "refType", "ref_type"), strField(m, "note"), userID)
	return err
}

func applySale(ctx context.Context, tx pgx.Tx, userID, businessID, id, op string, version int64, m map[string]any) error {
	if op == "VOID" || op == "DELETE" {
		status := "REFUNDED"
		if op == "DELETE" {
			status = "CANCELLED"
		}
		tag, err := tx.Exec(ctx, `UPDATE sales SET status = $2, version = $3, updated_at = NOW() WHERE id = $1 AND business_id = $4`, id, status, version, businessID)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return fmt.Errorf("%w: sale not found in business", ErrInvalidPayload)
		}
		return nil
	}
	branchRaw := strField(m, "branchId", "branch_id")
	total := intField(m, "totalAmount", "total_amount")
	if branchRaw == "" || total < 0 {
		return fmt.Errorf("%w: branchId and non-negative totalAmount required", ErrInvalidPayload)
	}
	branchID := resolveUUID(businessID+":BRANCH", branchRaw)
	if err := requireBusinessBranch(ctx, tx, businessID, branchID); err != nil {
		return err
	}
	var custID *string
	if c := strField(m, "customerId", "customer_id"); c != "" {
		rc := resolveUUID(businessID+":CONTACT", c)
		if err := requireBusinessEntity(ctx, tx, "contacts", rc, businessID); err != nil {
			return err
		}
		custID = &rc
	}
	idem := strDefault(strField(m, "idempotencyKey", "idempotency_key"), "sync:"+id)
	if op == "CREATE" {
		_, err := tx.Exec(ctx, `
			INSERT INTO sales (id, idempotency_key, receipt_no, business_id, branch_id, cashier_id, customer_id, customer_name, subtotal, discount_amount, tax_amount, total_amount, paid_amount, remaining_debt, payment_method, status, notes, version, updated_at)
			VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12, $13, $14, $15, $16, $17, $18, NOW())
		`, id, idem, strDefault(strField(m, "receiptNo", "receipt_no"), "REC-"+id[:8]),
			businessID, branchID, userID, custID,
			strField(m, "customerName", "customer_name"),
			intFieldDefault(m, total, "subtotal"), intField(m, "discountAmount", "discount_amount"),
			intField(m, "taxAmount", "tax_amount"), total, intField(m, "paidAmount", "paid_amount"),
			intField(m, "remainingDebt", "remaining_debt"),
			strDefault(strField(m, "paymentMethod", "payment_method"), "CASH"),
			strings.ToUpper(strDefault(strField(m, "status"), "COMPLETED")),
			strField(m, "notes"), version)
		return err
	}
	tag, err := tx.Exec(ctx, `
		UPDATE sales SET
			status = $3, paid_amount = $4, remaining_debt = $5, notes = $6,
			version = GREATEST(version, $7), updated_at = NOW()
		WHERE id = $1 AND business_id = $2
	`, id, businessID, strings.ToUpper(strDefault(strField(m, "status"), "COMPLETED")),
		intField(m, "paidAmount", "paid_amount"), intField(m, "remainingDebt", "remaining_debt"),
		strField(m, "notes"), version)
	if err != nil {
		return err
	}
	if tag.RowsAffected() == 0 {
		return fmt.Errorf("%w: sale not found in business", ErrInvalidPayload)
	}
	return nil
}

func applySaleItem(ctx context.Context, tx pgx.Tx, businessID, id string, m map[string]any) error {
	saleRaw := strField(m, "saleId", "sale_id")
	productRaw := strField(m, "productId", "product_id")
	qty := floatFieldDefault(m, 0, "quantity")
	if saleRaw == "" || productRaw == "" || qty <= 0 {
		return fmt.Errorf("%w: saleId, productId, and positive quantity required", ErrInvalidPayload)
	}
	saleID := resolveUUID(businessID+":SALE", saleRaw)
	productID := resolveUUID(businessID+":PRODUCT", productRaw)
	if err := requireBusinessEntity(ctx, tx, "sales", saleID, businessID); err != nil {
		return err
	}
	if err := requireBusinessEntity(ctx, tx, "products", productID, businessID); err != nil {
		return err
	}
	_, err := tx.Exec(ctx, `
		INSERT INTO sale_items (id, sale_id, product_id, quantity, unit_price, purchase_cost, line_total)
		VALUES ($1, $2, $3, $4, $5, $6, $7)
		ON CONFLICT (id) DO NOTHING
	`, id, saleID, productID,
		qty, intField(m, "unitPrice", "unit_price"), intField(m, "purchaseCost", "purchase_cost"), intField(m, "lineTotal", "line_total"))
	return err
}

func applyPurchase(ctx context.Context, tx pgx.Tx, userID, businessID, id, op string, version int64, m map[string]any) error {
	if op == "VOID" || op == "DELETE" {
		tag, err := tx.Exec(ctx, `UPDATE purchases SET status = 'VOIDED', version = $2, updated_at = NOW() WHERE id = $1 AND business_id = $3`, id, version, businessID)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return fmt.Errorf("%w: purchase not found in business", ErrInvalidPayload)
		}
		return nil
	}
	branchRaw := strField(m, "branchId", "branch_id")
	if branchRaw == "" {
		return fmt.Errorf("%w: branchId required for purchase", ErrInvalidPayload)
	}
	branchID := resolveUUID(businessID+":BRANCH", branchRaw)
	if err := requireBusinessBranch(ctx, tx, businessID, branchID); err != nil {
		return err
	}
	var supID *string
	if s := strField(m, "supplierId", "supplier_id"); s != "" {
		rs := resolveUUID(businessID+":CONTACT", s)
		if err := requireBusinessEntity(ctx, tx, "contacts", rs, businessID); err != nil {
			return err
		}
		supID = &rs
	}
	idem := strDefault(strField(m, "idempotencyKey", "idempotency_key"), "sync:"+id)
	total := intField(m, "totalAmount", "total_amount")
	if op == "CREATE" {
		_, err := tx.Exec(ctx, `
			INSERT INTO purchases (id, idempotency_key, business_id, branch_id, supplier_id, supplier_name, subtotal, discount_amount, total_amount, paid_amount, payable_amount, status, notes, created_by, version, updated_at)
			VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12, $13, $14, $15, NOW())
		`, id, idem, businessID, branchID, supID,
			strDefault(strField(m, "supplierName", "supplier_name"), "Yetkazib beruvchi"),
			intFieldDefault(m, total, "subtotal"), intField(m, "discountAmount", "discount_amount"),
			total, intField(m, "paidAmount", "paid_amount"), intField(m, "payableAmount", "payable_amount"),
			strings.ToUpper(strDefault(strField(m, "status"), "PAID")), strField(m, "notes"), userID, version)
		return err
	}
	tag, err := tx.Exec(ctx, `
		UPDATE purchases SET
			paid_amount = $3, payable_amount = $4, status = $5, notes = $6,
			version = GREATEST(version, $7), updated_at = NOW()
		WHERE id = $1 AND business_id = $2
	`, id, businessID, intField(m, "paidAmount", "paid_amount"), intField(m, "payableAmount", "payable_amount"),
		strings.ToUpper(strDefault(strField(m, "status"), "PAID")), strField(m, "notes"), version)
	if err != nil {
		return err
	}
	if tag.RowsAffected() == 0 {
		return fmt.Errorf("%w: purchase not found in business", ErrInvalidPayload)
	}
	return nil
}

func applyPurchaseItem(ctx context.Context, tx pgx.Tx, businessID, id string, m map[string]any) error {
	purRaw := strField(m, "purchaseId", "purchase_id")
	prodRaw := strField(m, "productId", "product_id")
	qty := floatFieldDefault(m, 0, "quantity")
	if purRaw == "" || prodRaw == "" || qty <= 0 {
		return fmt.Errorf("%w: purchaseId, productId, and positive quantity required", ErrInvalidPayload)
	}
	purchaseID := resolveUUID(businessID+":PURCHASE", purRaw)
	productID := resolveUUID(businessID+":PRODUCT", prodRaw)
	if err := requireBusinessEntity(ctx, tx, "purchases", purchaseID, businessID); err != nil {
		return err
	}
	if err := requireBusinessEntity(ctx, tx, "products", productID, businessID); err != nil {
		return err
	}
	_, err := tx.Exec(ctx, `
		INSERT INTO purchase_items (id, purchase_id, product_id, product_name, quantity, unit_cost, expiry_date, line_total)
		VALUES ($1, $2, $3, $4, $5, $6, NULLIF($7,'')::date, $8)
		ON CONFLICT (id) DO NOTHING
	`, id, purchaseID, productID,
		strDefault(strField(m, "productName", "product_name"), "Mahsulot"), qty,
		intField(m, "unitCost", "unit_cost"), strField(m, "expiryDate", "expiry_date"), intField(m, "lineTotal", "line_total"))
	return err
}

func applyContact(ctx context.Context, tx pgx.Tx, businessID, entityType, id, op string, version int64, m map[string]any) error {
	if op == "DELETE" || op == "VOID" {
		tag, err := tx.Exec(ctx, `DELETE FROM contacts WHERE id = $1 AND business_id = $2`, id, businessID)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return fmt.Errorf("%w: contact not found in business", ErrInvalidPayload)
		}
		return nil
	}
	name := strField(m, "name")
	if name == "" {
		return fmt.Errorf("%w: contact name is required", ErrInvalidPayload)
	}
	defaultType := "CUSTOMER"
	if entityType == "SUPPLIER" {
		defaultType = "SUPPLIER"
	}
	cType := strings.ToUpper(strDefault(strField(m, "contactType", "contact_type", "type"), defaultType))
	if cType != "CUSTOMER" && cType != "SUPPLIER" {
		cType = defaultType
	}
	_, err := tx.Exec(ctx, `
		INSERT INTO contacts (id, business_id, contact_type, name, phone, email, address, notes, version, updated_at)
		VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, NOW())
		ON CONFLICT (id) DO UPDATE SET
			contact_type = EXCLUDED.contact_type,
			name = EXCLUDED.name,
			phone = EXCLUDED.phone,
			email = EXCLUDED.email,
			address = EXCLUDED.address,
			notes = EXCLUDED.notes,
			version = GREATEST(contacts.version, EXCLUDED.version),
			updated_at = NOW()
		WHERE contacts.business_id = $2
	`, id, businessID, cType, name, strField(m, "phone"), strField(m, "email"), strField(m, "address"), strField(m, "notes"), version)
	return err
}

func applyDebt(ctx context.Context, tx pgx.Tx, businessID, id, op string, version int64, m map[string]any) error {
	if op == "VOID" || op == "DELETE" {
		tag, err := tx.Exec(ctx, `UPDATE debts SET status = 'CANCELLED', version = $2, updated_at = NOW() WHERE id = $1 AND business_id = $3`, id, version, businessID)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return fmt.Errorf("%w: debt not found in business", ErrInvalidPayload)
		}
		return nil
	}
	branchRaw := strField(m, "branchId", "branch_id")
	orig := intField(m, "originalAmount", "original_amount", "amount")
	if branchRaw == "" || orig <= 0 {
		return fmt.Errorf("%w: branchId and positive originalAmount required", ErrInvalidPayload)
	}
	branchID := resolveUUID(businessID+":BRANCH", branchRaw)
	if err := requireBusinessBranch(ctx, tx, businessID, branchID); err != nil {
		return err
	}
	debtType := strings.ToUpper(strDefault(strField(m, "debtType", "debt_type", "type"), "RECEIVABLE"))
	if debtType != "RECEIVABLE" && debtType != "PAYABLE" {
		return fmt.Errorf("%w: invalid debtType", ErrInvalidPayload)
	}
	due := strDefault(strField(m, "dueDate", "due_date"), time.Now().UTC().AddDate(0, 1, 0).Format("2006-01-02"))
	var partyID *string
	if p := strField(m, "partyId", "party_id"); p != "" {
		rp := resolveUUID(businessID+":CONTACT", p)
		if err := requireBusinessEntity(ctx, tx, "contacts", rp, businessID); err != nil {
			return err
		}
		partyID = &rp
	}
	if op == "CREATE" {
		_, err := tx.Exec(ctx, `
			INSERT INTO debts (id, business_id, branch_id, party_id, party_name, party_type, debt_type, original_amount, due_date, status, ref_type, description, currency, version, updated_at)
			VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9::date, $10, $11, $12, $13, $14, NOW())
		`, id, businessID, branchID, partyID,
			strDefault(strField(m, "partyName", "party_name"), "Mijoz"),
			strDefault(strField(m, "partyType", "party_type"), "CUSTOMER"),
			debtType, orig, due, strings.ToUpper(strDefault(strField(m, "status"), "OPEN")),
			strField(m, "refType", "ref_type"), strField(m, "description"),
			strDefault(strField(m, "currency"), "UZS"), version)
		return err
	}
	tag, err := tx.Exec(ctx, `
		UPDATE debts SET
			status = $3, due_date = $4::date, description = $5,
			version = GREATEST(version, $6), updated_at = NOW()
		WHERE id = $1 AND business_id = $2
	`, id, businessID, strings.ToUpper(strDefault(strField(m, "status"), "OPEN")), due, strField(m, "description"), version)
	if err != nil {
		return err
	}
	if tag.RowsAffected() == 0 {
		return fmt.Errorf("%w: debt not found in business", ErrInvalidPayload)
	}
	return nil
}

func applyDebtRepayment(ctx context.Context, tx pgx.Tx, userID, businessID, id string, m map[string]any) error {
	debtRaw := strField(m, "debtId", "debt_id")
	amount := intField(m, "amount")
	if debtRaw == "" || amount <= 0 {
		return fmt.Errorf("%w: debtId and positive amount required", ErrInvalidPayload)
	}
	debtID := resolveUUID(businessID+":DEBT", debtRaw)
	var exists bool
	if err := tx.QueryRow(ctx, `SELECT EXISTS(SELECT 1 FROM debts WHERE id = $1 AND business_id = $2)`, debtID, businessID).Scan(&exists); err != nil {
		return err
	}
	if !exists {
		return fmt.Errorf("%w: debt not found in business", ErrInvalidPayload)
	}
	idem := strDefault(strField(m, "idempotencyKey", "idempotency_key"), "sync:"+id)
	_, err := tx.Exec(ctx, `
		INSERT INTO debt_repayments (id, idempotency_key, debt_id, amount, payment_method, paid_at, created_by)
		VALUES ($1, $2, $3, $4, $5, $6, $7)
		ON CONFLICT (idempotency_key) DO NOTHING
	`, id, idem, debtID, amount, strDefault(strField(m, "paymentMethod", "payment_method"), "CASH"), timeField(m, "paidAt", "paid_at"), userID)
	return err
}

func applyServiceItem(ctx context.Context, tx pgx.Tx, businessID, id, op string, version int64, m map[string]any) error {
	if op == "DELETE" || op == "VOID" {
		tag, err := tx.Exec(ctx, `UPDATE service_items SET is_active = FALSE, version = $2, updated_at = NOW() WHERE id = $1 AND business_id = $3`, id, version, businessID)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return fmt.Errorf("%w: service item not found in business", ErrInvalidPayload)
		}
		return nil
	}
	name := strField(m, "name")
	if name == "" {
		return fmt.Errorf("%w: service name required", ErrInvalidPayload)
	}
	price := intField(m, "price")
	if price < 0 {
		return fmt.Errorf("%w: service price cannot be negative", ErrInvalidPayload)
	}
	dur := int(intFieldDefault(m, 30, "durationMinutes", "duration_minutes"))
	if dur <= 0 {
		dur = 30
	}
	_, err := tx.Exec(ctx, `
		INSERT INTO service_items (id, business_id, name, category, price, duration_minutes, description, is_active, version, updated_at)
		VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, NOW())
		ON CONFLICT (id) DO UPDATE SET
			name = EXCLUDED.name,
			category = EXCLUDED.category,
			price = EXCLUDED.price,
			duration_minutes = EXCLUDED.duration_minutes,
			description = EXCLUDED.description,
			is_active = EXCLUDED.is_active,
			version = GREATEST(service_items.version, EXCLUDED.version),
			updated_at = NOW()
		WHERE service_items.business_id = $2
	`, id, businessID, name, strDefault(strField(m, "category"), "Umumiy"), price, dur, strField(m, "description"), boolFieldDefault(m, true, "isActive", "is_active"), version)
	return err
}

func applyServiceOrder(ctx context.Context, tx pgx.Tx, userID, businessID, id, op string, version int64, m map[string]any) error {
	if op == "VOID" || op == "DELETE" {
		tag, err := tx.Exec(ctx, `UPDATE service_orders SET status = 'CANCELLED', version = $2, updated_at = NOW() WHERE id = $1 AND business_id = $3`, id, version, businessID)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return fmt.Errorf("%w: service order not found in business", ErrInvalidPayload)
		}
		return nil
	}
	branchRaw := strField(m, "branchId", "branch_id")
	if branchRaw == "" {
		return fmt.Errorf("%w: branchId required for service order", ErrInvalidPayload)
	}
	branchID := resolveUUID(businessID+":BRANCH", branchRaw)
	if err := requireBusinessBranch(ctx, tx, businessID, branchID); err != nil {
		return err
	}
	var svcID *string
	if s := strField(m, "serviceId", "service_id"); s != "" {
		rs := resolveUUID(businessID+":SERVICE_ITEM", s)
		if err := requireBusinessEntity(ctx, tx, "service_items", rs, businessID); err != nil {
			return err
		}
		svcID = &rs
	}
	var custID *string
	if c := strField(m, "customerId", "customer_id"); c != "" {
		rc := resolveUUID(businessID+":CONTACT", c)
		if err := requireBusinessEntity(ctx, tx, "contacts", rc, businessID); err != nil {
			return err
		}
		custID = &rc
	}
	status := strings.ToUpper(strDefault(strField(m, "status"), "OPEN"))
	idem := strDefault(strField(m, "idempotencyKey", "idempotency_key"), "sync:"+id)
	if op == "CREATE" {
		_, err := tx.Exec(ctx, `
			INSERT INTO service_orders (id, idempotency_key, business_id, branch_id, service_id, service_name, customer_id, customer_name, total_amount, paid_amount, status, notes, created_by, completed_at, version, updated_at)
			VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12, $13, CASE WHEN $11 = 'COMPLETED' THEN NOW() ELSE NULL END, $14, NOW())
		`, id, idem, businessID, branchID, svcID,
			strDefault(strField(m, "serviceName", "service_name"), "Xizmat"), custID,
			strDefault(strField(m, "customerName", "customer_name"), "Mijoz"),
			intField(m, "totalAmount", "total_amount"), intField(m, "paidAmount", "paid_amount"),
			status, strField(m, "notes"), userID, version)
		return err
	}
	tag, err := tx.Exec(ctx, `
		UPDATE service_orders SET
			status = $3, paid_amount = $4, notes = $5,
			completed_at = CASE WHEN $3 = 'COMPLETED' THEN COALESCE(completed_at, NOW()) ELSE completed_at END,
			version = GREATEST(version, $6), updated_at = NOW()
		WHERE id = $1 AND business_id = $2
	`, id, businessID, status, intField(m, "paidAmount", "paid_amount"), strField(m, "notes"), version)
	if err != nil {
		return err
	}
	if tag.RowsAffected() == 0 {
		return fmt.Errorf("%w: service order not found in business", ErrInvalidPayload)
	}
	return nil
}

func applyBranch(ctx context.Context, tx pgx.Tx, businessID, id, op string, version int64, m map[string]any) error {
	if op == "DELETE" || op == "VOID" {
		tag, err := tx.Exec(ctx, `UPDATE branches SET is_active = FALSE, version = $2, updated_at = NOW() WHERE id = $1 AND business_id = $3`, id, version, businessID)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return fmt.Errorf("%w: branch not found in business", ErrInvalidPayload)
		}
		return nil
	}
	name := strField(m, "name")
	if name == "" {
		return fmt.Errorf("%w: branch name required", ErrInvalidPayload)
	}
	_, err := tx.Exec(ctx, `
		INSERT INTO branches (id, business_id, name, address, phone, is_main, is_active, version, updated_at)
		VALUES ($1, $2, $3, $4, $5, $6, $7, $8, NOW())
		ON CONFLICT (id) DO UPDATE SET
			name = EXCLUDED.name,
			address = EXCLUDED.address,
			phone = EXCLUDED.phone,
			is_active = EXCLUDED.is_active,
			version = GREATEST(branches.version, EXCLUDED.version),
			updated_at = NOW()
		WHERE branches.business_id = $2
	`, id, businessID, name, strField(m, "address"), strField(m, "phone"),
		boolField(m, "isMain", "is_main"), boolFieldDefault(m, true, "isActive", "is_active"), version)
	return err
}

func applyBusiness(ctx context.Context, tx pgx.Tx, businessID, op string, version int64, m map[string]any) error {
	if op == "DELETE" {
		return ErrUnsupportedOperation
	}
	_, err := tx.Exec(ctx, `
		UPDATE businesses SET
			name = COALESCE(NULLIF($2, ''), name),
			operating_mode = COALESCE(NULLIF($3, ''), operating_mode),
			pos_enabled = COALESCE($4, pos_enabled),
			inventory_enabled = COALESCE($5, inventory_enabled),
			services_enabled = COALESCE($6, services_enabled),
			debts_enabled = COALESCE($7, debts_enabled),
			employees_enabled = COALESCE($8, employees_enabled),
			version = GREATEST(version, $9),
			updated_at = NOW()
		WHERE id = $1
	`, businessID, strField(m, "name"), strField(m, "operatingMode", "operating_mode"),
		boolPtr(m, "posEnabled", "pos_enabled"), boolPtr(m, "inventoryEnabled", "inventory_enabled"),
		boolPtr(m, "servicesEnabled", "services_enabled"), boolPtr(m, "debtsEnabled", "debts_enabled"),
		boolPtr(m, "employeesEnabled", "employees_enabled"), version)
	return err
}

func applyMembership(ctx context.Context, tx pgx.Tx, businessID, id, op string, version int64, m map[string]any) error {
	if op == "DELETE" || op == "VOID" {
		tag, err := tx.Exec(ctx, `UPDATE business_memberships SET status = 'INACTIVE', version = $2, updated_at = NOW() WHERE id = $1 AND business_id = $3`, id, version, businessID)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return fmt.Errorf("%w: employee membership not found in business", ErrInvalidPayload)
		}
		return nil
	}
	// Update employee metadata safely; never permit client sync to escalate role_id arbitrarily.
	tag, err := tx.Exec(ctx, `
		UPDATE business_memberships SET
			full_name = COALESCE(NULLIF($2, ''), full_name),
			phone = COALESCE(NULLIF($3, ''), phone),
			email = COALESCE(NULLIF($4, ''), email),
			status = COALESCE(NULLIF($5, ''), status),
			version = GREATEST(version, $6),
			updated_at = NOW()
		WHERE id = $1 AND business_id = $7
	`, id, strField(m, "fullName", "full_name"), strField(m, "phone"), strField(m, "email"), strings.ToUpper(strField(m, "status")), version, businessID)
	if err != nil {
		return err
	}
	if tag.RowsAffected() == 0 {
		return fmt.Errorf("%w: employee membership not found; invite employees via dedicated endpoint", ErrInvalidPayload)
	}
	return nil
}

// JSON helpers
func strField(m map[string]any, keys ...string) string {
	for _, k := range keys {
		if v, ok := m[k]; ok && v != nil {
			if s, ok := v.(string); ok {
				return strings.TrimSpace(s)
			}
		}
	}
	return ""
}

func strDefault(s, fallback string) string {
	if strings.TrimSpace(s) == "" {
		return fallback
	}
	return strings.TrimSpace(s)
}

func intField(m map[string]any, keys ...string) int64 {
	for _, k := range keys {
		if v, ok := m[k]; ok && v != nil {
			switch t := v.(type) {
			case float64:
				return int64(t)
			case int64:
				return t
			case json.Number:
				if n, err := t.Int64(); err == nil {
					return n
				}
			}
		}
	}
	return 0
}

func intFieldDefault(m map[string]any, fallback int64, keys ...string) int64 {
	for _, k := range keys {
		if _, ok := m[k]; ok {
			return intField(m, k)
		}
	}
	return fallback
}

func floatFieldDefault(m map[string]any, fallback float64, keys ...string) float64 {
	for _, k := range keys {
		if v, ok := m[k]; ok && v != nil {
			if f, ok := v.(float64); ok {
				return f
			}
		}
	}
	return fallback
}

func boolField(m map[string]any, keys ...string) bool {
	for _, k := range keys {
		if v, ok := m[k]; ok && v != nil {
			if b, ok := v.(bool); ok {
				return b
			}
		}
	}
	return false
}

func boolFieldDefault(m map[string]any, fallback bool, keys ...string) bool {
	for _, k := range keys {
		if v, ok := m[k]; ok && v != nil {
			if b, ok := v.(bool); ok {
				return b
			}
		}
	}
	return fallback
}

func boolPtr(m map[string]any, keys ...string) *bool {
	for _, k := range keys {
		if v, ok := m[k]; ok && v != nil {
			if b, ok := v.(bool); ok {
				val := b
				return &val
			}
		}
	}
	return nil
}

func timeField(m map[string]any, keys ...string) time.Time {
	for _, k := range keys {
		if v, ok := m[k]; ok && v != nil {
			switch t := v.(type) {
			case float64:
				if t > 1e12 {
					return time.UnixMilli(int64(t)).UTC()
				}
				return time.Unix(int64(t), 0).UTC()
			case string:
				if parsed, err := time.Parse(time.RFC3339, t); err == nil {
					return parsed.UTC()
				}
			}
		}
	}
	return time.Now().UTC()
}

func deref(s *string) string {
	if s == nil {
		return ""
	}
	return *s
}

func applyBudget(ctx context.Context, tx pgx.Tx, userID, id, op string, version int64, m map[string]any) error {
	if op == "DELETE" || op == "VOID" {
		tag, err := tx.Exec(ctx, `
			UPDATE personal_budgets SET is_active = FALSE, version = $2, updated_at = NOW()
			WHERE id = $1 AND owner_id = $3
		`, id, version, userID)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return fmt.Errorf("%w: budget not found or not owned", ErrInvalidPayload)
		}
		return nil
	}
	name := strings.TrimSpace(strField(m, "name"))
	limitAmount := intField(m, "limitAmount", "limit_amount")
	periodMonth := strings.TrimSpace(strField(m, "periodMonth", "period_month"))
	if name == "" || limitAmount <= 0 || len(periodMonth) != 7 {
		return fmt.Errorf("%w: budget requires name, positive limitAmount, and YYYY-MM periodMonth", ErrInvalidPayload)
	}
	var catName *string
	if c := strings.TrimSpace(strField(m, "categoryName", "category_name")); c != "" {
		catName = &c
	}
	currency := strings.ToUpper(strDefault(strField(m, "currency"), "UZS"))
	isActive := boolFieldDefault(m, true, "isActive", "is_active")
	if op == "UPDATE" {
		tag, err := tx.Exec(ctx, `
			UPDATE personal_budgets
			SET name = $2, category_name = $3, limit_amount = $4, period_month = $5, currency = $6, is_active = $7, version = $8, updated_at = NOW()
			WHERE id = $1 AND owner_id = $9
		`, id, name, catName, limitAmount, periodMonth, currency, isActive, version, userID)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return fmt.Errorf("%w: budget not found or not owned", ErrInvalidPayload)
		}
		return nil
	}
	_, err := tx.Exec(ctx, `
		INSERT INTO personal_budgets (id, owner_id, name, category_name, limit_amount, period_month, currency, is_active, version)
		VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9)
		ON CONFLICT (id) DO NOTHING
	`, id, userID, name, catName, limitAmount, periodMonth, currency, isActive, version)
	return err
}

func applySavingsGoal(ctx context.Context, tx pgx.Tx, userID, id, op string, version int64, m map[string]any) error {
	if op == "DELETE" || op == "VOID" {
		tag, err := tx.Exec(ctx, `
			UPDATE savings_goals SET status = 'ARCHIVED', version = $2, updated_at = NOW()
			WHERE id = $1 AND owner_id = $3
		`, id, version, userID)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return fmt.Errorf("%w: savings goal not found or not owned", ErrInvalidPayload)
		}
		return nil
	}
	name := strings.TrimSpace(strField(m, "name"))
	targetAmount := intField(m, "targetAmount", "target_amount")
	if name == "" || targetAmount <= 0 {
		return fmt.Errorf("%w: savings goal requires name and positive targetAmount", ErrInvalidPayload)
	}
	status := strings.ToUpper(strDefault(strField(m, "status"), "ACTIVE"))
	switch status {
	case "ACTIVE", "COMPLETED", "ARCHIVED":
	default:
		return fmt.Errorf("%w: invalid savings goal status %s", ErrInvalidPayload, status)
	}
	var targetDate *time.Time
	if rawDate := strField(m, "targetDate", "target_date"); rawDate != "" {
		td := timeField(m, "targetDate", "target_date")
		targetDate = &td
	}
	currency := strings.ToUpper(strDefault(strField(m, "currency"), "UZS"))
	notes := strField(m, "notes")
	if op == "UPDATE" {
		tag, err := tx.Exec(ctx, `
			UPDATE savings_goals
			SET name = $2, target_amount = $3, target_date = $4, currency = $5, status = $6, notes = $7, version = $8, updated_at = NOW()
			WHERE id = $1 AND owner_id = $9
		`, id, name, targetAmount, targetDate, currency, status, notes, version, userID)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return fmt.Errorf("%w: savings goal not found or not owned", ErrInvalidPayload)
		}
		return nil
	}
	_, err := tx.Exec(ctx, `
		INSERT INTO savings_goals (id, owner_id, name, target_amount, target_date, currency, status, notes, version)
		VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9)
		ON CONFLICT (id) DO NOTHING
	`, id, userID, name, targetAmount, targetDate, currency, status, notes, version)
	return err
}

func applySavingsContribution(ctx context.Context, tx pgx.Tx, userID, id string, m map[string]any) error {
	rawGoal := strField(m, "goalId", "goal_id")
	rawWallet := strField(m, "walletId", "wallet_id")
	amount := intField(m, "amount")
	idem := strings.TrimSpace(strField(m, "idempotencyKey", "idempotency_key"))
	if idem == "" {
		idem = id
	}
	if rawGoal == "" || rawWallet == "" || amount <= 0 {
		return fmt.Errorf("%w: savings contribution requires goalId, walletId, and positive amount", ErrInvalidPayload)
	}
	cType := strings.ToUpper(strDefault(strField(m, "contributionType", "type"), "DEPOSIT"))
	if cType != "DEPOSIT" && cType != "WITHDRAW" {
		return fmt.Errorf("%w: invalid contributionType %s", ErrInvalidPayload, cType)
	}
	goalID := resolveUUID(userID+":SAVINGS_GOAL", rawGoal)
	walletID := resolveUUID(userID+":PERSONAL_WALLET", rawWallet)
	var ownsGoal bool
	if err := tx.QueryRow(ctx, `SELECT EXISTS(SELECT 1 FROM savings_goals WHERE id = $1 AND owner_id = $2)`, goalID, userID).Scan(&ownsGoal); err != nil {
		return err
	}
	if !ownsGoal {
		return fmt.Errorf("%w: savings goal not found or not owned", ErrInvalidPayload)
	}
	if err := verifyWalletOwnership(ctx, tx, "PERSONAL", userID, nil, walletID); err != nil {
		return err
	}
	_, err := tx.Exec(ctx, `
		INSERT INTO savings_contributions (id, idempotency_key, goal_id, owner_id, wallet_id, contribution_type, amount, note)
		VALUES ($1, $2, $3, $4, $5, $6, $7, $8)
		ON CONFLICT (idempotency_key) DO NOTHING
	`, id, idem, goalID, userID, walletID, cType, amount, strField(m, "note"))
	return err
}

func applyRecurringTransaction(ctx context.Context, tx pgx.Tx, userID, scope string, businessID *string, id, op string, version int64, m map[string]any) error {
	if op == "DELETE" || op == "VOID" {
		tag, err := tx.Exec(ctx, `
			UPDATE recurring_transactions SET is_active = FALSE, version = $2, updated_at = NOW()
			WHERE id = $1 AND owner_id = $3
		`, id, version, userID)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return fmt.Errorf("%w: recurring transaction not found or not owned", ErrInvalidPayload)
		}
		return nil
	}
	rawWallet := strField(m, "walletId", "wallet_id")
	amount := intField(m, "amount")
	category := strings.TrimSpace(strField(m, "category"))
	if rawWallet == "" || amount <= 0 || category == "" {
		return fmt.Errorf("%w: recurring transaction requires walletId, category, and positive amount", ErrInvalidPayload)
	}
	txType := strings.ToUpper(strDefault(strField(m, "txType", "type"), "EXPENSE"))
	if txType != "INCOME" && txType != "EXPENSE" {
		return fmt.Errorf("%w: invalid recurring txType %s", ErrInvalidPayload, txType)
	}
	freq := strings.ToUpper(strDefault(strField(m, "frequency"), "MONTHLY"))
	switch freq {
	case "DAILY", "WEEKLY", "MONTHLY", "YEARLY", "CUSTOM":
	default:
		return fmt.Errorf("%w: invalid recurring frequency %s", ErrInvalidPayload, freq)
	}
	intervalDays := intFieldDefault(m, 30, "intervalDays", "interval_days")
	if intervalDays <= 0 {
		intervalDays = 30
	}
	walletID := resolveUUID(userID+":PERSONAL_WALLET", rawWallet)
	if scope == "BUSINESS" && businessID != nil {
		walletID = resolveUUID(*businessID+":WALLET", rawWallet)
	}
	if err := verifyWalletOwnership(ctx, tx, scope, userID, businessID, walletID); err != nil {
		return err
	}
	nextRun := timeField(m, "nextRunAt", "next_run_at")
	var lastKey *string
	if lk := strings.TrimSpace(strField(m, "lastRunPeriodKey", "last_run_period_key")); lk != "" {
		lastKey = &lk
	}
	isPaused := boolField(m, "isPaused", "is_paused")
	isActive := boolFieldDefault(m, true, "isActive", "is_active")
	if op == "UPDATE" {
		tag, err := tx.Exec(ctx, `
			UPDATE recurring_transactions
			SET wallet_id = $2, tx_type = $3, category = $4, amount = $5, description = $6,
			    frequency = $7, interval_days = $8, next_run_at = $9, last_run_period_key = $10,
			    is_paused = $11, is_active = $12, version = $13, updated_at = NOW()
			WHERE id = $1 AND owner_id = $14
		`, id, walletID, txType, category, amount, strField(m, "description"), freq, intervalDays, nextRun, lastKey, isPaused, isActive, version, userID)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return fmt.Errorf("%w: recurring transaction not found or not owned", ErrInvalidPayload)
		}
		return nil
	}
	_, err := tx.Exec(ctx, `
		INSERT INTO recurring_transactions (id, owner_id, scope, business_id, wallet_id, tx_type, category, amount, description, frequency, interval_days, next_run_at, last_run_period_key, is_paused, is_active, version)
		VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12, $13, $14, $15, $16)
		ON CONFLICT (id) DO NOTHING
	`, id, userID, scope, businessID, walletID, txType, category, amount, strField(m, "description"), freq, intervalDays, nextRun, lastKey, isPaused, isActive, version)
	return err
}

func applyCustomCategory(ctx context.Context, tx pgx.Tx, userID, scope string, businessID *string, id, op string, version int64, m map[string]any) error {
	if op == "DELETE" || op == "VOID" {
		tag, err := tx.Exec(ctx, `
			UPDATE custom_categories SET is_active = FALSE, version = $2, updated_at = NOW()
			WHERE id = $1 AND owner_id = $3
		`, id, version, userID)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return fmt.Errorf("%w: custom category not found or not owned", ErrInvalidPayload)
		}
		return nil
	}
	name := strings.TrimSpace(strField(m, "name"))
	if name == "" {
		return fmt.Errorf("%w: custom category name is required", ErrInvalidPayload)
	}
	catType := strings.ToUpper(strDefault(strField(m, "categoryType", "type"), "EXPENSE"))
	if catType != "INCOME" && catType != "EXPENSE" {
		return fmt.Errorf("%w: invalid categoryType %s", ErrInvalidPayload, catType)
	}
	iconKey := strDefault(strField(m, "iconKey", "icon_key"), "category")
	isActive := boolFieldDefault(m, true, "isActive", "is_active")
	if op == "UPDATE" {
		tag, err := tx.Exec(ctx, `
			UPDATE custom_categories
			SET category_type = $2, name = $3, icon_key = $4, is_active = $5, version = $6, updated_at = NOW()
			WHERE id = $1 AND owner_id = $7
		`, id, catType, name, iconKey, isActive, version, userID)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return fmt.Errorf("%w: custom category not found or not owned", ErrInvalidPayload)
		}
		return nil
	}
	_, err := tx.Exec(ctx, `
		INSERT INTO custom_categories (id, owner_id, scope, business_id, category_type, name, icon_key, is_active, version)
		VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9)
		ON CONFLICT (id) DO NOTHING
	`, id, userID, scope, businessID, catType, name, iconKey, isActive, version)
	return err
}
