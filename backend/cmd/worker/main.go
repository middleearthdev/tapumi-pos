// Command worker runs River jobs (report rollups, cleanups) outside the request path.
package main

import (
	"context"
	"log/slog"
	"os"
	"os/signal"
	"syscall"
	"time"

	"github.com/riverqueue/river"

	"github.com/middleearthdev/tapumi-pos/internal/catalog"
	"github.com/middleearthdev/tapumi-pos/internal/core/config"
	"github.com/middleearthdev/tapumi-pos/internal/core/db"
	"github.com/middleearthdev/tapumi-pos/internal/core/jobs"
	"github.com/middleearthdev/tapumi-pos/internal/core/logging"
	"github.com/middleearthdev/tapumi-pos/internal/report"
)

func main() {
	if err := run(); err != nil {
		slog.Error("worker stopped", "err", err)
		os.Exit(1)
	}
}

func run() error {
	cfg, err := config.Load(nil)
	if err != nil {
		return err
	}
	log := logging.New(os.Stdout, cfg.LogLevel).With("service", "worker", "env", cfg.Env, "version", cfg.Version)
	slog.SetDefault(log)

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()

	pool, err := db.Open(ctx, cfg.DatabaseURL)
	if err != nil {
		return err
	}
	defer pool.Close()

	workers := river.NewWorkers()
	periodic := jobs.RegisterSystem(workers, log)
	report.Register(workers, pool)
	if cfg.MenuImport() {
		var reader catalog.Extractor = catalog.SampleExtractor{}
		if cfg.OpenAIAPIKey != "" {
			reader = catalog.OpenAIExtractor{APIKey: cfg.OpenAIAPIKey, Model: cfg.MenuImportModel}
		}
		catalog.RegisterImport(workers, &catalog.Importer{Pool: pool, Log: log, Extractor: reader})
	}
	client, err := jobs.NewRunner(pool, log, workers, periodic, 10)
	if err != nil {
		return err
	}
	if err := client.Start(ctx); err != nil {
		return err
	}
	log.Info("worker started")
	<-ctx.Done()
	stopCtx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()
	return client.Stop(stopCtx)
}
