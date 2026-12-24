package report

import (
	"context"
	"slices"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5/pgtype"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/middleearthdev/tapumi-pos/internal/core/clock"
	"github.com/middleearthdev/tapumi-pos/internal/core/db"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
	"github.com/middleearthdev/tapumi-pos/internal/core/validate"
)

// MaxDays bounds a report range.
const MaxDays = 366

// StaleAfter is how long a device may go without a sync before the reports say its sales may be missing.
const StaleAfter = 24 * time.Hour

// Period is an inclusive range of business dates; OutletID nil means every outlet of the merchant.
type Period struct {
	From, To time.Time
	OutletID *uuid.UUID
}

// Validate refuses reversed and very long ranges.
func (p Period) Validate() error {
	var ve validate.Collector
	switch {
	case p.To.Before(p.From):
		ve.Add("to", "Tanggal akhir tidak boleh sebelum tanggal awal.")
	case p.days() > MaxDays:
		ve.Add("to", "Rentang laporan maksimal 366 hari.")
	}
	return ve.Err()
}

func (p Period) days() int { return int(p.To.Sub(p.From).Hours()/24) + 1 }

// Previous is the same number of days right before the period.
func (p Period) Previous() Period {
	return Period{From: p.From.AddDate(0, 0, -p.days()), To: p.From.AddDate(0, 0, -1), OutletID: p.OutletID}
}

func (p Period) args() (from, to pgtype.Date, outlet uuid.NullUUID) {
	if p.OutletID != nil {
		outlet = uuid.NullUUID{UUID: *p.OutletID, Valid: true}
	}
	return pgtype.Date{Time: p.From, Valid: true}, pgtype.Date{Time: p.To, Valid: true}, outlet
}

// Totals are the money figures of a day or a period.
type Totals struct {
	Orders, Voids, Refunds                   int
	Gross, Discounts, Subtotal, Service, Tax int64
	Total, Rounding, RefundAmount            int64
}

func (t *Totals) add(d Totals) {
	t.Orders += d.Orders
	t.Voids += d.Voids
	t.Refunds += d.Refunds
	t.Gross += d.Gross
	t.Discounts += d.Discounts
	t.Subtotal += d.Subtotal
	t.Service += d.Service
	t.Tax += d.Tax
	t.Total += d.Total
	t.Rounding += d.Rounding
	t.RefundAmount += d.RefundAmount
}

// Received is what customers paid minus what was given back.
func (t Totals) Received() int64 { return t.Total + t.Rounding - t.RefundAmount }

// Average is the paid amount per order, half up; 0 without orders.
func (t Totals) Average() int64 {
	if t.Orders == 0 {
		return 0
	}
	n := int64(t.Orders)
	return (2*(t.Total+t.Rounding) + n) / (2 * n)
}

// Day is one business date.
type Day struct {
	Date   time.Time
	Totals Totals
}

// Summary compares a period with the one before it.
type Summary struct {
	Current, Previous Totals
	PreviousPeriod    Period
	Days              []Day
	Issues            []dbq.ReportSyncIssuesRow
}

// Event is one void or refund.
type Event struct {
	ID                                uuid.UUID
	Kind                              string
	Date, OccurredAt                  time.Time
	Outlet, ReceiptNo, Method, Reason string
	Staff, ApprovedBy                 string
	Amount                            *int64
}

// Event kinds of the voids and refunds report.
const (
	KindVoidOrder = "void_order"
	KindVoidItem  = "void_item"
	KindRefund    = "refund"
)

// Service reads reports inside the caller's merchant scope.
type Service struct {
	Pool  *pgxpool.Pool
	Clock clock.Clock
}

func days(ctx context.Context, q *dbq.Queries, p Period) ([]Day, Totals, error) {
	from, to, outlet := p.args()
	rows, err := q.ReportDays(ctx, dbq.ReportDaysParams{FromDate: from, ToDate: to, OutletID: outlet})
	if err != nil {
		return nil, Totals{}, err
	}
	var sum Totals
	out := make([]Day, len(rows))
	for i, r := range rows {
		out[i] = Day{Date: r.BusinessDate.Time, Totals: Totals{
			Orders: int(r.Orders), Voids: int(r.Voids), Refunds: int(r.Refunds), Gross: r.Gross, Discounts: r.Discounts,
			Subtotal: r.Subtotal, Service: r.Service, Tax: r.Tax, Total: r.Total, Rounding: r.Rounding, RefundAmount: r.RefundAmount,
		}}
		sum.add(out[i].Totals)
	}
	return out, sum, nil
}

// Summary returns the period, the period before it, and devices whose sales may be missing.
func (s *Service) Summary(ctx context.Context, p Period) (Summary, error) {
	out := Summary{PreviousPeriod: p.Previous()}
	err := db.InMerchantTx(ctx, s.Pool, func(q *dbq.Queries) error {
		var err error
		if out.Days, out.Current, err = days(ctx, q, p); err != nil {
			return err
		}
		if _, out.Previous, err = days(ctx, q, out.PreviousPeriod); err != nil {
			return err
		}
		_, _, outlet := p.args()
		out.Issues, err = q.ReportSyncIssues(ctx, dbq.ReportSyncIssuesParams{StaleBefore: s.Clock.Now().Add(-StaleAfter), OutletID: outlet})
		return err
	})
	return out, err
}

// Items returns sales per item and Varian, best selling first.
func (s *Service) Items(ctx context.Context, p Period) (rows []dbq.ReportItemsRow, err error) {
	from, to, outlet := p.args()
	err = db.InMerchantTx(ctx, s.Pool, func(q *dbq.Queries) error {
		rows, err = q.ReportItems(ctx, dbq.ReportItemsParams{FromDate: from, ToDate: to, OutletID: outlet})
		return err
	})
	return rows, err
}

// Payments returns totals per method.
func (s *Service) Payments(ctx context.Context, p Period) (rows []dbq.ReportPaymentsRow, err error) {
	from, to, outlet := p.args()
	err = db.InMerchantTx(ctx, s.Pool, func(q *dbq.Queries) error {
		rows, err = q.ReportPayments(ctx, dbq.ReportPaymentsParams{FromDate: from, ToDate: to, OutletID: outlet})
		return err
	})
	return rows, err
}

// Shifts returns shifts opened in the period, newest first.
func (s *Service) Shifts(ctx context.Context, p Period) (rows []dbq.ReportShiftsRow, err error) {
	from, to, outlet := p.args()
	err = db.InMerchantTx(ctx, s.Pool, func(q *dbq.Queries) error {
		rows, err = q.ReportShifts(ctx, dbq.ReportShiftsParams{FromDate: from, ToDate: to, OutletID: outlet})
		return err
	})
	return rows, err
}

// Hours returns paid orders per local hour.
func (s *Service) Hours(ctx context.Context, p Period) (rows []dbq.ReportHoursRow, err error) {
	from, to, outlet := p.args()
	err = db.InMerchantTx(ctx, s.Pool, func(q *dbq.Queries) error {
		rows, err = q.ReportHours(ctx, dbq.ReportHoursParams{FromDate: from, ToDate: to, OutletID: outlet})
		return err
	})
	return rows, err
}

// Tax returns the tax base and tax per month and outlet.
func (s *Service) Tax(ctx context.Context, p Period) (rows []dbq.ReportTaxRow, err error) {
	from, to, outlet := p.args()
	err = db.InMerchantTx(ctx, s.Pool, func(q *dbq.Queries) error {
		rows, err = q.ReportTax(ctx, dbq.ReportTaxParams{FromDate: from, ToDate: to, OutletID: outlet})
		return err
	})
	return rows, err
}

// Events returns voided orders, voided kitchen items and refunds together, newest first.
func (s *Service) Events(ctx context.Context, p Period) ([]Event, error) {
	from, to, outlet := p.args()
	out := []Event{}
	err := db.InMerchantTx(ctx, s.Pool, func(q *dbq.Queries) error {
		orders, err := q.ReportVoidedOrders(ctx, dbq.ReportVoidedOrdersParams{FromDate: from, ToDate: to, OutletID: outlet})
		if err != nil {
			return err
		}
		for _, r := range orders {
			out = append(out, Event{
				ID: r.ID, Kind: KindVoidOrder, Date: r.BusinessDate.Time, OccurredAt: r.OccurredAt, Outlet: r.OutletName,
				ReceiptNo: r.ReceiptNo, Amount: &r.Total, Reason: r.VoidReason, Staff: r.StaffName, ApprovedBy: r.ApprovedByName,
			})
		}
		items, err := q.ReportVoidedItems(ctx, dbq.ReportVoidedItemsParams{FromDate: from, ToDate: to, OutletID: outlet})
		if err != nil {
			return err
		}
		for _, r := range items {
			out = append(out, Event{
				ID: r.ID, Kind: KindVoidItem, Date: r.BusinessDate.Time, OccurredAt: r.OccurredAt, Outlet: r.OutletName,
				Reason: r.Reason, Staff: r.StaffName, ApprovedBy: r.ApprovedByName,
			})
		}
		refunds, err := q.ReportRefunds(ctx, dbq.ReportRefundsParams{FromDate: from, ToDate: to, OutletID: outlet})
		if err != nil {
			return err
		}
		for _, r := range refunds {
			out = append(out, Event{
				ID: r.ID, Kind: KindRefund, Date: r.BusinessDate.Time, OccurredAt: r.OccurredAt, Outlet: r.OutletName,
				ReceiptNo: r.ReceiptNo, Amount: &r.Amount, Method: r.MethodCode, Reason: r.Reason, Staff: r.StaffName,
				ApprovedBy: r.ApprovedByName,
			})
		}
		return nil
	})
	slices.SortStableFunc(out, func(a, b Event) int { return b.OccurredAt.Compare(a.OccurredAt) })
	return out, err
}
