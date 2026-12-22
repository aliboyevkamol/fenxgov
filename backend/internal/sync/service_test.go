package sync

import (
	"encoding/json"
	"testing"
)

func TestRequiredPermissionStrictMapping(t *testing.T) {
	cases := []struct {
		name     string
		scope    string
		entity   string
		op       string
		wantPerm string
		wantKnow bool
		wantOp   bool
	}{
		{"personal wallet create", "PERSONAL", "PERSONAL_WALLET", "CREATE", "personal.own", true, true},
		{"personal blocks product", "PERSONAL", "PRODUCT", "CREATE", "", false, true},
		{"business product create", "BUSINESS", "PRODUCT", "CREATE", "products.create", true, true},
		{"business product update", "BUSINESS", "PRODUCT", "UPDATE", "products.edit", true, true},
		{"business product delete", "BUSINESS", "PRODUCT", "DELETE", "products.archive", true, true},
		{"business sale create", "BUSINESS", "SALE", "CREATE", "sales.create", true, true},
		{"business sale void", "BUSINESS", "SALE", "VOID", "sales.refund", true, true},
		{"business debt repay", "BUSINESS", "DEBT_REPAYMENT", "CREATE", "debts.repay", true, true},
		{"business service order complete", "BUSINESS", "SERVICE_ORDER", "UPDATE", "services.orders_complete", true, true},
		{"business unknown entity rejected", "BUSINESS", "EVIL_ENTITY", "CREATE", "", false, true},
		{"unsupported op rejected", "BUSINESS", "PRODUCT", "DROP_TABLE", "", true, false},
	}

	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			perm, known, opValid := RequiredPermission(tc.scope, tc.entity, tc.op)
			if perm != tc.wantPerm || known != tc.wantKnow || opValid != tc.wantOp {
				t.Fatalf("got (%q, %v, %v), want (%q, %v, %v)", perm, known, opValid, tc.wantPerm, tc.wantKnow, tc.wantOp)
			}
			// Security invariant: never allow a known valid BUSINESS op with an empty permission string.
			if tc.scope == "BUSINESS" && known && opValid && perm == "" {
				t.Fatalf("RBAC bypass: empty permission for BUSINESS %s %s", tc.entity, tc.op)
			}
		})
	}
}

func TestResolveTxPermission(t *testing.T) {
	if got := resolveTxPermission("CREATE", json.RawMessage(`{"type":"EXPENSE"}`)); got != "expenses.create" {
		t.Fatalf("expected expenses.create, got %s", got)
	}
	if got := resolveTxPermission("CREATE", json.RawMessage(`{"type":"TRANSFER"}`)); got != "finance.transfer" {
		t.Fatalf("expected finance.transfer, got %s", got)
	}
	if got := resolveTxPermission("CREATE", json.RawMessage(`{"type":"INCOME"}`)); got != "finance.income_create" {
		t.Fatalf("expected finance.income_create, got %s", got)
	}
	if got := resolveTxPermission("VOID", json.RawMessage(`{"type":"INCOME"}`)); got != "finance.wallets_manage" {
		t.Fatalf("expected finance.wallets_manage, got %s", got)
	}
}

func TestResolveUUIDDeterministic(t *testing.T) {
	canonical := "11111111-2222-3333-4444-555555555555"
	if got := resolveUUID("biz1:PRODUCT", canonical); got != canonical {
		t.Fatalf("expected canonical UUID preserved, got %s", got)
	}
	a := resolveUUID("biz1:WALLET", "wallet_cash")
	b := resolveUUID("biz1:WALLET", "wallet_cash")
	c := resolveUUID("biz2:WALLET", "wallet_cash")
	if a != b {
		t.Fatalf("expected deterministic UUID for same scope+id: %s != %s", a, b)
	}
	if a == c {
		t.Fatalf("expected tenant isolation across businesses: %s == %s", a, c)
	}
}

func TestExtractBranchAndAmount(t *testing.T) {
	br, amt, err := extractBranchAndAmount("SALE", json.RawMessage(`{"branchId":"br_1","totalAmount":125000}`))
	if err != nil {
		t.Fatalf("unexpected err: %v", err)
	}
	if br == nil || *br != "br_1" || amt != 125000 {
		t.Fatalf("unexpected parsed values: br=%v amt=%d", br, amt)
	}
	if _, _, err := extractBranchAndAmount("SALE", json.RawMessage(`not-json`)); err == nil {
		t.Fatal("expected invalid JSON error")
	}
}
