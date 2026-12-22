package main

import (
	"context"
	"encoding/json"
	"log/slog"
	"net/http"
	"os"
	"strings"
	"time"
)

type APIResponse struct {
	Success bool        `json:"success"`
	Data    interface{} `json:"data,omitempty"`
	Error   *APIError   `json:"error,omitempty"`
}

type APIError struct {
	Code    string `json:"code"`
	Message string `json:"message"`
}

func writeJSON(w http.ResponseWriter, status int, payload APIResponse) {
	w.Header().Set("Content-Type", "application/json")
	w.Header().Set("X-Content-Type-Options", "nosniff")
	w.Header().Set("X-Frame-Options", "DENY")
	w.Header().Set("Referrer-Policy", "no-referrer")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(payload)
}

func extractBearerToken(r *http.Request) (string, bool) {
	auth := strings.TrimSpace(r.Header.Get("Authorization"))
	if !strings.HasPrefix(strings.ToLower(auth), "bearer ") {
		return "", false
	}
	token := strings.TrimSpace(auth[7:])
	// Reject empty or obviously malformed tokens
	if len(token) < 24 {
		return "", false
	}
	return token, true
}

func main() {
	logger := slog.New(slog.NewJSONHandler(os.Stdout, nil))
	addr := os.Getenv("PORT")
	if addr == "" {
		addr = "8080"
	}
	dbURL := strings.TrimSpace(os.Getenv("DATABASE_URL"))
	authSecret := strings.TrimSpace(os.Getenv("JWT_SECRET"))

	mux := http.NewServeMux()

	// Honest health endpoint: reports whether DATABASE_URL and JWT_SECRET are actually configured.
	mux.HandleFunc("GET /api/v1/health", func(w http.ResponseWriter, r *http.Request) {
		dbStatus := "unconfigured"
		if dbURL != "" {
			dbStatus = "configured_driver_pending"
		}
		authStatus := "unconfigured"
		if len(authSecret) >= 32 {
			authStatus = "configured"
		}
		writeJSON(w, http.StatusOK, APIResponse{
			Success: true,
			Data: map[string]interface{}{
				"status":      "ok",
				"service":     "puldaftar-api",
				"version":     "2.0.0",
				"database":    dbStatus,
				"authSigning": authStatus,
				"smsProvider": "unconfigured",
				"privacyMode": "personal_finance_excluded_from_admin",
			},
		})
	})

	// Honest sync batch endpoint: validates auth and payload; NEVER claims persistence without a real DB write.
	mux.HandleFunc("POST /api/v1/sync/batch", func(w http.ResponseWriter, r *http.Request) {
		if _, ok := extractBearerToken(r); !ok {
			writeJSON(w, http.StatusUnauthorized, APIResponse{
				Success: false,
				Error:   &APIError{Code: "UNAUTHORIZED", Message: "Valid Bearer token required"},
			})
			return
		}
		var req struct {
			BusinessID string `json:"businessId"`
			Operations []struct {
				IdempotencyKey string `json:"idempotencyKey"`
				EntityType     string `json:"entityType"`
				EntityID       string `json:"entityId"`
				Operation      string `json:"operation"`
				PayloadJSON    string `json:"payloadJson"`
			} `json:"operations"`
		}
		if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 2<<20)).Decode(&req); err != nil {
			writeJSON(w, http.StatusBadRequest, APIResponse{
				Success: false,
				Error:   &APIError{Code: "VALIDATION_ERROR", Message: "Invalid JSON payload"},
			})
			return
		}
		if len(req.Operations) == 0 {
			writeJSON(w, http.StatusBadRequest, APIResponse{
				Success: false,
				Error:   &APIError{Code: "VALIDATION_ERROR", Message: "At least one sync operation is required"},
			})
			return
		}
		for _, op := range req.Operations {
			if strings.TrimSpace(op.IdempotencyKey) == "" || strings.TrimSpace(op.EntityType) == "" {
				writeJSON(w, http.StatusBadRequest, APIResponse{
					Success: false,
					Error:   &APIError{Code: "VALIDATION_ERROR", Message: "Each operation requires idempotencyKey and entityType"},
				})
				return
			}
		}

		// Explicit fail-closed behavior until pgx pool + JWT verification middleware are connected.
		writeJSON(w, http.StatusNotImplemented, APIResponse{
			Success: false,
			Error: &APIError{
				Code:    "PERSISTENCE_UNCONFIGURED",
				Message: "PostgreSQL persistence and JWT verification are not yet attached in this container. Client records must remain PENDING.",
			},
		})
	})

	// Admin overview endpoint: strictly auth-gated and never exposes personal finance data.
	mux.HandleFunc("GET /api/v1/admin/overview", func(w http.ResponseWriter, r *http.Request) {
		if _, ok := extractBearerToken(r); !ok {
			writeJSON(w, http.StatusUnauthorized, APIResponse{
				Success: false,
				Error:   &APIError{Code: "UNAUTHORIZED", Message: "Admin Bearer token required"},
			})
			return
		}
		writeJSON(w, http.StatusNotImplemented, APIResponse{
			Success: false,
			Error: &APIError{
				Code:    "ADMIN_RBAC_PENDING",
				Message: "Admin overview requires connected PostgreSQL database and verified PLATFORM_ADMIN JWT role. Personal finance records are permanently excluded.",
			},
		})
	})

	srv := &http.Server{
		Addr:         ":" + addr,
		Handler:      mux,
		ReadTimeout:  10 * time.Second,
		WriteTimeout: 15 * time.Second,
		IdleTimeout:  60 * time.Second,
	}

	logger.Info("PulDaftar 2.0 Go API starting (fail-closed mode)", "addr", srv.Addr, "dbConfigured", dbURL != "")
	if err := srv.ListenAndServe(); err != nil && err != http.ErrServerClosed {
		logger.Error("server failed", "err", err)
		_ = context.Background()
		os.Exit(1)
	}
}
