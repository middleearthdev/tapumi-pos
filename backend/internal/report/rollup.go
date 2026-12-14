// Package report rebuilds the daily rollups that reports read (docs/REPORTS.md).
package report

import (
	"context"
	"fmt"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5/pgtype"
	"github.com/jackc/pgx/v5/pgxpool"
	"github.com/riverqueue/river"

	"github.com/middleearthdev/tapumi-pos/internal/core/db"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
)

// RollupArgs names one outlet business day to rebuild; running it twice gives the same rows.
type RollupArgs struct {
	MerchantID   uuid.UUID `json:"merchantId"`
	OutletID     uuid.UUID `json:"outletId"`
	BusinessDate string    `json:"businessDate"`
}

// Kind implements river.JobArgs.
func (RollupArgs) Kind() string { return "report.rollup_day" }

// RollupWorker recomputes daily_sales, daily_item_sales and daily_payment_totals from orders.
type RollupWorker struct {
	river.WorkerDefaults[RollupArgs]
	Pool *pgxpool.Pool
}

// Work implements river.Worker.
func (w *RollupWorker) Work(ctx context.Context, job *river.Job[RollupArgs]) error {
	return Rollup(ctx, w.Pool, job.Args)
}

// Rollup rebuilds one outlet day in a single transaction.
func Rollup(ctx context.Context, pool *pgxpool.Pool, a RollupArgs) error {
	day, err := time.Parse(time.DateOnly, a.BusinessDate)
	if err != nil {
		return fmt.Errorf("report: rollup date: %w", err)
	}
	date := pgtype.Date{Time: day, Valid: true}
	return db.InTx(ctx, pool, func(q *dbq.Queries) error {
		if err := q.RollupDailySales(ctx, dbq.RollupDailySalesParams{MerchantID: a.MerchantID, OutletID: a.OutletID, BusinessDate: date}); err != nil {
			return fmt.Errorf("report: daily sales: %w", err)
		}
		if err := q.DeleteDailyItemSales(ctx, dbq.DeleteDailyItemSalesParams{OutletID: a.OutletID, BusinessDate: date}); err != nil {
			return err
		}
		if err := q.RollupDailyItemSales(ctx, dbq.RollupDailyItemSalesParams{MerchantID: a.MerchantID, OutletID: a.OutletID, BusinessDate: date}); err != nil {
			return fmt.Errorf("report: item sales: %w", err)
		}
		if err := q.DeleteDailyPaymentTotals(ctx, dbq.DeleteDailyPaymentTotalsParams{OutletID: a.OutletID, BusinessDate: date}); err != nil {
			return err
		}
		if err := q.RollupDailyPaymentTotals(ctx, dbq.RollupDailyPaymentTotalsParams{MerchantID: a.MerchantID, OutletID: a.OutletID, BusinessDate: date}); err != nil {
			return fmt.Errorf("report: payment totals: %w", err)
		}
		return nil
	})
}

// Register adds the rollup worker.
func Register(workers *river.Workers, pool *pgxpool.Pool) {
	river.AddWorker(workers, &RollupWorker{Pool: pool})
}
