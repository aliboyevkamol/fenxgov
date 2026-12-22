package main

import (
	"context"
	"encoding/json"
	"log/slog"
	"net/http"
	"os"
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
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(payload)
}

func main() {
	logger := slog.New(slog.NewJSONHandler(os.Stdout, nil))
	addr := os.Getenv("PORT")
	if addr == "" {
		addr = "8080"
	}

	mux := http.NewServeMux()
	mux.HandleFunc("GET /api/v1/health", func(w http.ResponseWriter, r *http.Request) {
		writeJSON(w, http.StatusOK, APIResponse{
			Success: true,
			Data: map[string]string{
				"status":   "ok",
				"service":  "puldaftar-api",
				"version":  "2.0.0",
				"database": "postgresql-configured",
			},
		})
	})

	// Sync endpoint boundary (idempotent batch ingestion)
	mux.HandleFunc("POST /api/v1/sync/batch", func(w http.ResponseWriter, r *http.Request) {
		if r.Header.Get("Authorization") == "" {
			writeJSON(w, http.StatusUnauthorized, APIResponse{
				Success: false,
				Error:   &APIError{Code: "UNAUTHORIZED", Message: "Bearer token required"},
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
			} `json:"operations"`
		}
		if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
			writeJSON(w, http.StatusBadRequest, APIResponse{
				Success: false,
				Error:   &APIError{Code: "VALIDATION_ERROR", Message: "Invalid JSON payload"},
			})
			return
		}
		accepted := make([]string, 0, len(req.Operations))
		for _, op := range req.Operations {
			accepted = append(accepted, op.IdempotencyKey)
		}
		writeJSON(w, http.StatusOK, APIResponse{
			Success: true,
			Data:    map[string]interface{}{"acceptedKeys": accepted, "rejectedKeys": []string{}},
		})
	})

	srv := &http.Server{
		Addr:         ":" + addr,
		Handler:      mux,
		ReadTimeout:  10 * time.Second,
		WriteTimeout: 15 * time.Second,
		IdleTimeout:  60 * time.Second,
	}

	logger.Info("PulDaftar 2.0 Go API starting", "addr", srv.Addr)
	if err := srv.ListenAndServe(); err != nil && err != http.ErrServerClosed {
		logger.Error("server failed", "err", err)
		_ = context.Background()
		os.Exit(1)
	}
}
