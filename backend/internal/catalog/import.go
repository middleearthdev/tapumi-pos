package catalog

import (
	"bytes"
	"context"
	"errors"
	"fmt"
	"image/jpeg"
	"log/slog"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"
	"github.com/riverqueue/river"

	"github.com/middleearthdev/tapumi-pos/internal/core/db"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
	"github.com/middleearthdev/tapumi-pos/internal/core/ids"
	"github.com/middleearthdev/tapumi-pos/internal/core/jobs"
	"github.com/middleearthdev/tapumi-pos/internal/core/tenantctx"
	"github.com/middleearthdev/tapumi-pos/internal/core/validate"
)

// Photo limits; the backoffice scales photos down to them before sending.
const (
	MaxPhotos     = 5
	MaxPhotoBytes = 2 << 20
	maxPhotoSide  = 2048
)

// Import statuses, as in the menu_imports check constraint.
const (
	importSucceeded = "succeeded"
	importFailed    = "failed"
)

// Why an import failed, shown to the owner.
const (
	msgNothing = "Tidak ada menu yang terbaca dari foto. Coba foto yang lebih jelas."
	msgRetry   = "Foto belum bisa dibaca. Coba lagi sebentar lagi."
)

// Importer reads menu photos into the draft: the API queues them, the worker extracts.
type Importer struct {
	Pool *pgxpool.Pool
	Log  *slog.Logger
	// Jobs is set in the API.
	Jobs *jobs.Client
	// Extractor is set in the worker.
	Extractor Extractor
}

// ImportArgs names the import; the photos stay in Postgres.
type ImportArgs struct {
	ImportID uuid.UUID `json:"importId"`
}

// Kind implements river.JobArgs.
func (ImportArgs) Kind() string { return "catalog.menu_import" }

// InsertOpts keeps retries few, because every attempt may be billed.
func (ImportArgs) InsertOpts() river.InsertOpts { return river.InsertOpts{MaxAttempts: 3} }

func checkPhotos(photos [][]byte) error {
	var c validate.Collector
	if len(photos) == 0 || len(photos) > MaxPhotos {
		c.Add("photos", fmt.Sprintf("Pilih 1 sampai %d foto.", MaxPhotos))
	}
	for i, p := range photos {
		f := fmt.Sprintf("photos[%d]", i)
		if len(p) > MaxPhotoBytes {
			c.Add(f, "Ukuran foto maksimal 2 MB.")
			continue
		}
		cfg, err := jpeg.DecodeConfig(bytes.NewReader(p))
		if err != nil || cfg.Width > maxPhotoSide || cfg.Height > maxPhotoSide {
			c.Add(f, "Foto harus JPG, paling besar 2048 piksel per sisi.")
		}
	}
	return c.Err()
}

// Start stores the photos and queues the job in one transaction.
func (i *Importer) Start(ctx context.Context, outletID uuid.UUID, photos [][]byte) (dbq.MenuImport, error) {
	if err := checkPhotos(photos); err != nil {
		return dbq.MenuImport{}, err
	}
	merchantID, ok := tenantctx.MerchantID(ctx)
	if !ok {
		return dbq.MenuImport{}, db.ErrNoTenant
	}
	// RLS answers whether the outlet belongs to this merchant; river_job is not granted to the merchant role
	err := db.InMerchantTx(ctx, i.Pool, func(q *dbq.Queries) error { return outletExists(ctx, q, outletID) })
	if errors.Is(err, pgx.ErrNoRows) {
		return dbq.MenuImport{}, ErrNotFound
	}
	if err != nil {
		return dbq.MenuImport{}, err
	}
	id := ids.New()
	var out dbq.MenuImport
	err = db.InTxWithTx(ctx, i.Pool, func(tx pgx.Tx, q *dbq.Queries) error {
		if err := q.InsertMenuImport(ctx, dbq.InsertMenuImportParams{ID: id, MerchantID: merchantID, OutletID: outletID}); err != nil {
			return err
		}
		for n, p := range photos {
			if err := q.InsertMenuImportPhoto(ctx, dbq.InsertMenuImportPhotoParams{ImportID: id, Position: int32(n), MerchantID: merchantID, Data: p}); err != nil { //nolint:gosec // at most 5
				return err
			}
		}
		if _, err := i.Jobs.InsertTx(ctx, tx, ImportArgs{ImportID: id}, nil); err != nil {
			return err
		}
		var err error
		out, err = q.GetMenuImport(ctx, dbq.GetMenuImportParams{ID: id, OutletID: outletID})
		return err
	})
	return out, err
}

// Get returns an import of this merchant's outlet.
func (i *Importer) Get(ctx context.Context, outletID, id uuid.UUID) (dbq.MenuImport, error) {
	var out dbq.MenuImport
	err := db.InMerchantTx(ctx, i.Pool, func(q *dbq.Queries) error {
		var err error
		out, err = q.GetMenuImport(ctx, dbq.GetMenuImportParams{ID: id, OutletID: outletID})
		return err
	})
	if errors.Is(err, pgx.ErrNoRows) {
		return out, ErrNotFound
	}
	return out, err
}

// Run reads the photos and adds the result to the draft; final marks the last attempt.
func (i *Importer) Run(ctx context.Context, id uuid.UUID, final bool) error {
	var imp dbq.MenuImport
	var photos [][]byte
	err := db.InTx(ctx, i.Pool, func(q *dbq.Queries) error {
		var err error
		if imp, err = q.ClaimMenuImport(ctx, id); err != nil {
			return err
		}
		photos, err = q.ListMenuImportPhotos(ctx, id)
		return err
	})
	if errors.Is(err, pgx.ErrNoRows) {
		// finished earlier; only the photos may still be there
		return i.deletePhotos(ctx, id)
	}
	if err != nil {
		return err
	}
	raw, usage, err := i.Extractor.Extract(ctx, photos)
	if usage.Model != "" {
		if uerr := db.InTx(ctx, i.Pool, func(q *dbq.Queries) error {
			return q.AddMenuImportUsage(ctx, dbq.AddMenuImportUsageParams{ID: id, Model: usage.Model, InputTokens: usage.InputTokens, OutputTokens: usage.OutputTokens})
		}); uerr != nil {
			i.Log.WarnContext(ctx, "menu import: usage not recorded", "import_id", id, "err", uerr)
		}
	}
	if err != nil {
		return i.retryOrFail(ctx, id, final, err)
	}
	menu, dropped := sanitizePhotoMenu(raw)
	if len(menu.Categories) == 0 {
		return i.fail(ctx, id, msgNothing)
	}
	err = db.InMerchantTx(tenantctx.WithMerchant(ctx, imp.MerchantID), i.Pool, func(q *dbq.Queries) error {
		var added, skipped int
		return editDraft(ctx, q, imp.OutletID, func(m *Content) error {
			added, skipped = m.merge(menu)
			return nil
		}, func(ctx context.Context, q *dbq.Queries) error {
			return q.FinishMenuImport(ctx, dbq.FinishMenuImportParams{
				ID: id, Status: importSucceeded, ItemCount: int32(added), DroppedCount: int32(dropped), SkippedCount: int32(skipped), //nolint:gosec // bounded by the response size
			})
		})
	})
	if err != nil {
		return i.retryOrFail(ctx, id, final, err)
	}
	return i.deletePhotos(ctx, id)
}

func (i *Importer) retryOrFail(ctx context.Context, id uuid.UUID, final bool, cause error) error {
	if !final {
		return cause
	}
	i.Log.ErrorContext(ctx, "menu import failed", "import_id", id, "err", cause)
	return i.fail(ctx, id, msgRetry)
}

func (i *Importer) fail(ctx context.Context, id uuid.UUID, msg string) error {
	return db.InTx(ctx, i.Pool, func(q *dbq.Queries) error {
		if err := q.FinishMenuImport(ctx, dbq.FinishMenuImportParams{ID: id, Status: importFailed, Error: msg}); err != nil {
			return err
		}
		return q.DeleteMenuImportPhotos(ctx, id)
	})
}

func (i *Importer) deletePhotos(ctx context.Context, id uuid.UUID) error {
	return db.InTx(ctx, i.Pool, func(q *dbq.Queries) error { return q.DeleteMenuImportPhotos(ctx, id) })
}

// ImportWorker runs queued imports.
type ImportWorker struct {
	river.WorkerDefaults[ImportArgs]
	Importer *Importer
}

// Timeout leaves room for a long menu; River's default is one minute.
func (*ImportWorker) Timeout(*river.Job[ImportArgs]) time.Duration { return 4 * time.Minute }

// Work implements river.Worker.
func (w *ImportWorker) Work(ctx context.Context, job *river.Job[ImportArgs]) error {
	return w.Importer.Run(ctx, job.Args.ImportID, job.Attempt >= job.MaxAttempts)
}

// RegisterImport adds the menu import worker.
func RegisterImport(workers *river.Workers, i *Importer) {
	river.AddWorker(workers, &ImportWorker{Importer: i})
}
