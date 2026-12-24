//go:build integration

package httpapi_test

import (
	"context"
	"net/http"
	"slices"
	"testing"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/middleearthdev/tapumi-pos/internal/apigen"
	"github.com/middleearthdev/tapumi-pos/internal/core/ids"
	"github.com/middleearthdev/tapumi-pos/internal/report"
)

func refundItem(f fixture, sale *apigen.PushOrder, shift uuid.UUID, amount int64, at time.Time, date string) apigen.SyncPushItem {
	return apigen.SyncPushItem{Id: ids.New(), Entity: apigen.PushEntityRefund, Refund: &apigen.PushRefund{
		Id: ids.New(), OrderId: sale.Id, ShiftId: shift, OutletId: f.outlet, DeviceId: f.device, BusinessDate: day(date),
		Method: apigen.PaymentMethodCode("cash"), Amount: amount, Reason: "Salah pesanan", StaffId: ids.New(),
		ApprovedByStaffId: ids.New(), OccurredAtMillis: ms(at),
		Lines: []apigen.PushRefundLine{{OrderLineId: sale.Lines[0].Id, Qty: 1, Amount: amount}},
	}}
}

func rollup(t *testing.T, pool *pgxpool.Pool, f fixture, dates ...string) {
	t.Helper()
	for _, d := range dates {
		if err := report.Rollup(context.Background(), pool, report.RollupArgs{MerchantID: f.merchant, OutletID: f.outlet, BusinessDate: d}); err != nil {
			t.Fatal(err)
		}
	}
}

func refundFlags(t *testing.T, pool *pgxpool.Pool, id uuid.UUID) []string {
	t.Helper()
	var flags []string
	if err := pool.QueryRow(context.Background(), "SELECT flags FROM refunds WHERE id = $1", id).Scan(&flags); err != nil {
		t.Fatal(err)
	}
	return flags
}

func TestRefundIsIdempotentAppendOnlyAndNeverChangesTheSale(t *testing.T) {
	srv, pool := newServer(t)
	f := seed(t, pool, "Kopi Senja", "K1")
	other := seed(t, pool, "Roti Pagi", "R1")
	staff, shift := ids.New(), ids.New()
	sale := orderItem(f, ids.New(), shift, staff, "K1-261201-001", apigen.Paid)
	nextDay := saleTime.Add(24 * time.Hour)
	half := refundItem(f, sale.Order, ids.New(), 27500, nextDay, "2026-12-02")

	wantStatus(t, push(t, srv.URL, f, sale, half), apigen.Accepted, apigen.Accepted)
	wantStatus(t, push(t, srv.URL, f, half), apigen.Duplicate)
	if flags := refundFlags(t, pool, half.Refund.Id); len(flags) != 0 {
		t.Fatalf("flags = %v", flags)
	}
	if n := countRows(t, pool, "SELECT count(*) FROM refund_lines WHERE refund_id = $1 AND amount = 27500", half.Refund.Id); n != 1 {
		t.Fatalf("refund lines = %d", n)
	}
	if n := countRows(t, pool, "SELECT count(*) FROM orders WHERE id = $1 AND status = 'paid' AND total = 55000", sale.Order.Id); n != 1 {
		t.Fatal("the sale changed")
	}
	if n := countRows(t, pool, "SELECT count(*) FROM river_job WHERE kind = 'report.rollup_day' AND args->>'businessDate' = '2026-12-02'"); n != 1 {
		t.Fatalf("rollup jobs for the refund day = %d", n)
	}

	// the money is already gone, so too much, an unknown sale and a wrong date are kept with a flag
	tooMuch := refundItem(f, sale.Order, shift, 27501, nextDay, "2026-12-02")
	unknown := refundItem(f, &apigen.PushOrder{Id: ids.New(), Lines: sale.Order.Lines}, shift, 1000, nextDay, "2026-12-01")
	noReason := refundItem(f, sale.Order, shift, 1000, nextDay, "2026-12-02")
	noReason.Refund.Reason = " "
	wantStatus(t, push(t, srv.URL, f, tooMuch, unknown, noReason), apigen.Accepted, apigen.Accepted, apigen.Rejected)
	if got := refundFlags(t, pool, tooMuch.Refund.Id); !slices.Equal(got, []string{"refund_exceeds_paid"}) {
		t.Fatalf("flags = %v", got)
	}
	if got := refundFlags(t, pool, unknown.Refund.Id); !slices.Equal(got, []string{"business_date_mismatch", "order_missing"}) {
		t.Fatalf("flags = %v", got)
	}

	// another merchant neither sees the sale nor writes into this outlet
	steal := refundItem(f, sale.Order, shift, 1000, nextDay, "2026-12-02")
	wantStatus(t, push(t, srv.URL, other, steal), apigen.Rejected)

	for _, sql := range []string{"UPDATE refunds SET amount = 1", "DELETE FROM refund_lines", "DELETE FROM refunds"} {
		if _, err := pool.Exec(context.Background(), sql); err == nil {
			t.Fatalf("%q was allowed", sql)
		}
	}
}

func TestReports(t *testing.T) {
	srv, pool := newServer(t)
	f := seed(t, pool, "Kopi Senja", "K1")
	other := seed(t, pool, "Roti Pagi", "R1")
	staff, shift := ids.New(), ids.New()
	const receipt = "K1-261201-001"

	sale := orderItem(f, ids.New(), shift, staff, receipt, apigen.Paid)
	sale.Order.Lines[0].CategoryName = "Kopi"
	voided := orderItem(f, ids.New(), shift, staff, "K1-261201-002", apigen.Voided)
	refund := refundItem(f, sale.Order, ids.New(), 27500, saleTime.Add(24*time.Hour), "2026-12-02")
	voidItem := apigen.SyncPushItem{Id: ids.New(), Entity: apigen.PushEntityOverride, Override: &apigen.PushOverride{
		Id: ids.New(), Action: "void_item", EntityId: ids.New(), RequestedByStaffId: staff, ApprovedByStaffId: ids.New(),
		Reason: "Stok habis", OccurredAtMillis: ms(saleTime),
	}}
	refused := orderItem(f, ids.New(), shift, staff, receipt, apigen.Paid)
	wantStatus(t, push(t, srv.URL, f, shiftItem(f, shift, staff, true), sale, voided, refund, voidItem, refused),
		apigen.Accepted, apigen.Accepted, apigen.Accepted, apigen.Accepted, apigen.Accepted, apigen.Rejected)
	rollup(t, pool, f, "2026-12-01", "2026-12-02")
	// a rebuilt day gives the same rows
	rollup(t, pool, f, "2026-12-01", "2026-12-02")

	br := ownerBrowser(t, srv.URL, f)
	const q = "?from=2026-12-01&to=2026-12-02"

	sum := decode[apigen.SalesSummary](t, br.do(http.MethodGet, "/v1/backoffice/reports/summary"+q, nil), http.StatusOK)
	c := sum.Current
	if c.Orders != 1 || c.Voids != 1 || c.Total != 55000 || c.Tax != 5000 || c.Refunds != 1 || c.RefundAmount != 27500 || c.Received != 27500 || c.Average != 55000 {
		t.Fatalf("current = %+v", c)
	}
	if len(sum.Days) != 2 || sum.Days[0].Totals.RefundAmount != 0 || sum.Days[1].Totals.RefundAmount != 27500 {
		t.Fatalf("days = %+v; a refund belongs to the day it was given back", sum.Days)
	}
	if sum.PreviousFrom.String() != "2026-11-29" || sum.PreviousTo.String() != "2026-11-30" || sum.Previous.Orders != 0 {
		t.Fatalf("previous = %s..%s %+v", sum.PreviousFrom, sum.PreviousTo, sum.Previous)
	}
	if len(sum.SyncIssues) != 1 || sum.SyncIssues[0].Rejected != 1 || sum.SyncIssues[0].Stale {
		t.Fatalf("sync issues = %+v", sum.SyncIssues)
	}
	after := decode[apigen.SalesSummary](t, br.do(http.MethodGet, "/v1/backoffice/reports/summary?from=2026-12-03&to=2026-12-04", nil), http.StatusOK)
	if after.Previous.Total != 55000 || len(after.Days) != 0 {
		t.Fatalf("previous period = %+v", after.Previous)
	}

	items := decode[apigen.ItemSalesReport](t, br.do(http.MethodGet, "/v1/backoffice/reports/items"+q, nil), http.StatusOK).Items
	if len(items) != 1 || items[0].Quantity != 2 || items[0].Net != 50000 || items[0].CategoryName != "Kopi" {
		t.Fatalf("items = %+v", items)
	}
	pays := decode[apigen.PaymentTotalsReport](t, br.do(http.MethodGet, "/v1/backoffice/reports/payments"+q, nil), http.StatusOK)
	if len(pays.Items) != 1 || pays.Items[0].Amount != 55000 || pays.Items[0].Payments != 1 || pays.Items[0].RefundAmount != 27500 || pays.CashDifference != -1000 {
		t.Fatalf("payments = %+v", pays)
	}
	shifts := decode[apigen.ShiftReport](t, br.do(http.MethodGet, "/v1/backoffice/reports/shifts"+q, nil), http.StatusOK).Items
	if len(shifts) != 1 || *shifts[0].Difference != -1000 || shifts[0].DeviceCode != "K1" {
		t.Fatalf("shifts = %+v", shifts)
	}
	events := decode[apigen.VoidsRefundsReport](t, br.do(http.MethodGet, "/v1/backoffice/reports/voids-refunds"+q, nil), http.StatusOK).Items
	kinds := []string{}
	for _, e := range events {
		kinds = append(kinds, string(e.Kind))
	}
	if !slices.Equal(kinds, []string{"refund", "void_order", "void_item"}) || events[0].ReceiptNo != receipt || events[2].BusinessDate.String() != "2026-12-01" {
		t.Fatalf("events = %+v", events)
	}
	// paid at 03:02 UTC, 10:02 in Jakarta
	hours := decode[apigen.HourlySalesReport](t, br.do(http.MethodGet, "/v1/backoffice/reports/hourly"+q, nil), http.StatusOK).Items
	if len(hours) != 1 || hours[0].Hour != 10 || hours[0].Total != 55000 {
		t.Fatalf("hours = %+v", hours)
	}
	tax := decode[apigen.TaxReport](t, br.do(http.MethodGet, "/v1/backoffice/reports/tax"+q, nil), http.StatusOK).Items
	if len(tax) != 1 || tax[0].Month != "2026-12" || tax[0].TaxBase != 50000 || tax[0].Tax != 5000 || tax[0].RefundAmount != 27500 {
		t.Fatalf("tax = %+v", tax)
	}

	// resending the refused sale under a free number clears the warning
	refused.Order.ReceiptNo = "K1-261201-003"
	wantStatus(t, push(t, srv.URL, f, refused), apigen.Accepted)
	sum = decode[apigen.SalesSummary](t, br.do(http.MethodGet, "/v1/backoffice/reports/summary"+q, nil), http.StatusOK)
	if len(sum.SyncIssues) != 0 {
		t.Fatalf("sync issues after resend = %+v", sum.SyncIssues)
	}
	// a device silent for more than a day is named
	if _, err := pool.Exec(context.Background(), "UPDATE devices SET last_sync_at = now() - interval '25 hours' WHERE id = $1", f.device); err != nil {
		t.Fatal(err)
	}
	sum = decode[apigen.SalesSummary](t, br.do(http.MethodGet, "/v1/backoffice/reports/summary"+q, nil), http.StatusOK)
	if len(sum.SyncIssues) != 1 || !sum.SyncIssues[0].Stale {
		t.Fatalf("stale device = %+v", sum.SyncIssues)
	}

	// tenant isolation and range checks
	stranger := ownerBrowser(t, srv.URL, other)
	if got := decode[apigen.SalesSummary](t, stranger.do(http.MethodGet, "/v1/backoffice/reports/summary"+q, nil), http.StatusOK); got.Current.Orders != 0 || len(got.Days) != 0 {
		t.Fatalf("another merchant sees %+v", got.Current)
	}
	if res := stranger.do(http.MethodGet, "/v1/backoffice/reports/shifts"+q+"&outletId="+f.outlet.String(), nil); res.status != http.StatusNotFound {
		t.Fatalf("foreign outlet = %d", res.status)
	}
	if res := br.do(http.MethodGet, "/v1/backoffice/reports/items?from=2026-12-02&to=2026-12-01", nil); res.status != http.StatusBadRequest {
		t.Fatalf("reversed range = %d", res.status)
	}
	if res := get(t, srv.URL+"/v1/backoffice/reports/summary"+q, f.token); res.status != http.StatusUnauthorized {
		t.Fatalf("device token on a report = %d", res.status)
	}
}

func TestTaxBaseOfInclusivePricesWithService(t *testing.T) {
	srv, pool := newServer(t)
	f := seed(t, pool, "Kopi Senja", "K1")
	sale := orderItem(f, ids.New(), ids.New(), ids.New(), "K1-261201-001", apigen.Paid)
	// 50.000 + 5% service, tax inside: 52.500 - round(52.500 / 1,1) = 4.773
	o := sale.Order
	o.TaxInclusive, o.ServiceRateBp, o.ServiceTaxable = true, 500, true
	o.Service, o.Tax, o.Total = 2500, 4773, 52500
	o.Payments[0].Amount, o.Payments[0].Change = 52500, 47500
	wantStatus(t, push(t, srv.URL, f, sale), apigen.Accepted)
	if n := countRows(t, pool, "SELECT count(*) FROM orders WHERE flags = '{}'"); n != 1 {
		t.Fatal("the fixture does not match the pricing rules")
	}
	rollup(t, pool, f, "2026-12-01")
	if n := countRows(t, pool, "SELECT tax_base FROM daily_sales WHERE outlet_id = $1", f.outlet); n != 52500-4773 {
		t.Fatalf("tax base = %d", n)
	}
}
