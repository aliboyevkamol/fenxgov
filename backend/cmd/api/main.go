package main

import (
	"context"
	"flag"
	"log/slog"
	"net/http"
	"os"
	"os/signal"
	"syscall"
	"time"

	"puldaftar/backend/internal/admin"
	"puldaftar/backend/internal/auth"
	"puldaftar/backend/internal/business"
	"puldaftar/backend/internal/config"
	"puldaftar/backend/internal/database"
	"puldaftar/backend/internal/finance"
	httpapi "puldaftar/backend/internal/http"
	"puldaftar/backend/internal/sms"
	"puldaftar/backend/internal/sync"
)

func main() {
	healthcheck := flag.Bool("healthcheck", false, "Run local HTTP healthcheck and exit")
	flag.Parse()

	if *healthcheck {
		port := os.Getenv("PORT")
		if port == "" {
			port = "8080"
		}
		client := &http.Client{Timeout: 3 * time.Second}
		resp, err := client.Get("http://127.0.0.1:" + port + "/api/v1/health")
		if err != nil || resp.StatusCode != http.StatusOK {
			os.Exit(1)
		}
		_ = resp.Body.Close()
		os.Exit(0)
	}

	logger := slog.New(slog.NewJSONHandler(os.Stdout, &slog.HandlerOptions{Level: slog.LevelInfo}))

	cfg, err := config.Load()
	if err != nil {
		logger.Error("invalid configuration (fail-closed)", "err", err)
		os.Exit(1)
	}

	ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
	db, err := database.Connect(ctx, cfg.DatabaseURL)
	cancel()
	if err != nil {
		logger.Error("failed to connect to PostgreSQL", "err", err)
		os.Exit(1)
	}
	defer db.Close()

	devSMSClient, err := sms.NewDevSMSClient(sms.DevSMSConfig{
		BaseURL:     cfg.DevSMSBaseURL,
		APIToken:    cfg.DevSMSAPIToken,
		ServiceName: cfg.DevSMSServiceName,
		Enabled:     cfg.DevSMSEnabled,
		Timeout:     time.Duration(cfg.DevSMSTimeoutSeconds) * time.Second,
		MaxRetries:  1,
	}, logger)
	if err != nil {
		logger.Error("invalid DevSMS configuration", "err", err)
		os.Exit(1)
	}

	authSvc := auth.NewService(db, cfg)
	authSvc.SetSMSProvider(devSMSClient)
	if !authSvc.SMSConfigured() {
		logger.Warn("DevSMS OTP provider is unconfigured; OTP SMS endpoints will return 503 until DEVSMS_API_TOKEN is set")
	}
	bizSvc := business.NewService(db)
	finSvc := finance.NewService(db, bizSvc)
	syncSvc := sync.NewService(db, bizSvc)
	adminSvc := admin.NewService(db)

	bootCtx, bootCancel := context.WithTimeout(context.Background(), 10*time.Second)
	if err := authSvc.BootstrapAdmin(bootCtx); err != nil {
		logger.Error("admin bootstrap failed", "err", err)
		if cfg.IsProduction() {
			bootCancel()
			os.Exit(1)
		}
	}
	bootCancel()

	handler := httpapi.NewRouter(cfg, db, logger, authSvc, bizSvc, finSvc, syncSvc, adminSvc)

	srv := &http.Server{
		Addr:              ":" + cfg.Port,
		Handler:           handler,
		ReadHeaderTimeout: 5 * time.Second,
		ReadTimeout:       15 * time.Second,
		WriteTimeout:      30 * time.Second,
		IdleTimeout:       60 * time.Second,
	}

	go func() {
		logger.Info("PulDaftar 2.0 Go API started", "port", cfg.Port, "env", cfg.AppEnv)
		if err := srv.ListenAndServe(); err != nil && err != http.ErrServerClosed {
			logger.Error("server crashed", "err", err)
			os.Exit(1)
		}
	}()

	stop := make(chan os.Signal, 1)
	signal.Notify(stop, syscall.SIGINT, syscall.SIGTERM)
	<-stop

	logger.Info("shutting down gracefully")
	shutdownCtx, shutdownCancel := context.WithTimeout(context.Background(), 15*time.Second)
	defer shutdownCancel()
	if err := srv.Shutdown(shutdownCtx); err != nil {
		logger.Error("graceful shutdown error", "err", err)
	}
}
