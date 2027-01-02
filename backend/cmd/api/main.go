// Command api serves the HTTP API for the cashier app and the backoffice.
package main

import (
	"context"
	"errors"
	"log/slog"
	"net/http"
	"os"
	"os/signal"
	"syscall"
	"time"

	"github.com/middleearthdev/tapumi-pos/internal/auth"
	"github.com/middleearthdev/tapumi-pos/internal/catalog"
	"github.com/middleearthdev/tapumi-pos/internal/core/clock"
	"github.com/middleearthdev/tapumi-pos/internal/core/config"
	"github.com/middleearthdev/tapumi-pos/internal/core/db"
	"github.com/middleearthdev/tapumi-pos/internal/core/jobs"
	"github.com/middleearthdev/tapumi-pos/internal/core/logging"
	"github.com/middleearthdev/tapumi-pos/internal/core/pii"
	"github.com/middleearthdev/tapumi-pos/internal/core/ratelimit"
	"github.com/middleearthdev/tapumi-pos/internal/core/redisx"
	"github.com/middleearthdev/tapumi-pos/internal/device"
	"github.com/middleearthdev/tapumi-pos/internal/httpapi"
	"github.com/middleearthdev/tapumi-pos/internal/platform"
	"github.com/middleearthdev/tapumi-pos/internal/report"
	"github.com/middleearthdev/tapumi-pos/internal/staff"
	possync "github.com/middleearthdev/tapumi-pos/internal/sync"
	"github.com/middleearthdev/tapumi-pos/internal/tenant"
)

func main() {
	if err := run(); err != nil {
		slog.Error("api stopped", "err", err)
		os.Exit(1)
	}
}

func run() error {
	cfg, err := config.Load(nil)
	if err != nil {
		return err
	}
	log := logging.New(os.Stdout, cfg.LogLevel).With("service", "api", "env", cfg.Env, "version", cfg.Version)
	slog.SetDefault(log)

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()

	pool, err := db.Open(ctx, cfg.DatabaseURL)
	if err != nil {
		return err
	}
	defer pool.Close()
	rdb, err := redisx.Open(ctx, cfg.RedisURL)
	if err != nil {
		return err
	}
	defer func() { _ = rdb.Close() }()

	keys, err := pii.New(cfg.PIIEncKey, cfg.PIIPepper)
	if err != nil {
		return err
	}
	authSvc := &auth.Service{Pool: pool, Clock: clock.Real{}, Log: log}
	adminAuth := &auth.AdminService{Pool: pool, Clock: clock.Real{}}
	devices := device.NewService(pool, clock.Real{})
	staffSvc := staff.NewService(pool, clock.Real{})
	inserter, err := jobs.NewInserter(pool, log)
	if err != nil {
		return err
	}
	var importer *catalog.Importer
	if cfg.MenuImport() {
		importer = &catalog.Importer{Pool: pool, Log: log, Jobs: inserter}
	}
	secure := !cfg.IsDev()
	webLogin := func(realm auth.Realm, siteURL string) *auth.WebLogin {
		return &auth.WebLogin{Realm: realm, Log: log, Redis: rdb, Cfg: auth.WebConfig{
			GoogleClientID: cfg.GoogleClientID, GoogleClientSecret: cfg.GoogleClientSecret,
			SiteURL: siteURL, CookieSecure: secure, DevLogin: cfg.IsDev(),
		}}
	}
	handler := httpapi.Router(httpapi.Deps{
		Log:           log,
		Version:       cfg.Version,
		DB:            pool,
		Redis:         redisx.Pinger{Client: rdb},
		Devices:       devices,
		DeviceSvc:     devices,
		Pairer:        &device.Pairer{Svc: devices, Redis: rdb},
		Tenants:       tenant.NewService(pool),
		Auth:          authSvc,
		Catalog:       catalog.NewService(pool),
		MenuImporter:  importer,
		Staff:         staffSvc,
		Sync:          &possync.Service{Pool: pool, Staff: staffSvc, Devices: devices},
		Pusher:        &possync.Pusher{Pool: pool, Jobs: inserter, Clock: clock.Real{}, Log: log},
		Reports:       &report.Service{Pool: pool, Clock: clock.Real{}},
		Limiter:       ratelimit.New(rdb),
		TrustProxy:    cfg.TrustProxy,
		AdminAuth:     adminAuth,
		Platform:      &platform.Service{Pool: pool, Clock: clock.Real{}, PII: keys},
		BackofficeURL: cfg.BackofficeURL,
		WebLogins:     []*auth.WebLogin{webLogin(auth.OwnerRealm(authSvc), cfg.BackofficeURL), webLogin(auth.AdminRealm(adminAuth), cfg.AdminURL)},
		CookieSecure:  secure,
	})
	srv := &http.Server{
		Addr:              cfg.HTTPAddr,
		Handler:           handler,
		ReadHeaderTimeout: 10 * time.Second,
		ReadTimeout:       30 * time.Second,
		WriteTimeout:      60 * time.Second,
		IdleTimeout:       120 * time.Second,
	}
	errc := make(chan error, 1)
	go func() { errc <- srv.ListenAndServe() }()
	log.Info("listening", "addr", cfg.HTTPAddr)

	select {
	case err := <-errc:
		if !errors.Is(err, http.ErrServerClosed) {
			return err
		}
	case <-ctx.Done():
	}
	shutdownCtx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
	defer cancel()
	return srv.Shutdown(shutdownCtx)
}
