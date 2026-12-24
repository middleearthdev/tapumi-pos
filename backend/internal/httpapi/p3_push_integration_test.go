//go:build integration

package httpapi_test

import (
	"context"
	"log/slog"
	"net/http"
	"testing"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5/pgxpool"
	openapi_types "github.com/oapi-codegen/runtime/types"

	"github.com/middleearthdev/tapumi-pos/internal/apigen"
	"github.com/middleearthdev/tapumi-pos/internal/core/db"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
	"github.com/middleearthdev/tapumi-pos/internal/core/ids"
	"github.com/middleearthdev/tapumi-pos/internal/core/jobs"
	"github.com/middleearthdev/tapumi-pos/internal/core/tenantctx"
	"github.com/middleearthdev/tapumi-pos/internal/report"
)

func newInserter(t *testing.T, pool *pgxpool.Pool, log *slog.Logger) *jobs.Client {
	t.Helper()
	c, err := jobs.NewInserter(pool, log)
	if err != nil {
		t.Fatal(err)
	}
	return c
}

// 10:00 WIB on 1 Dec 2026, business date 2026-12-01 with the default 04:00 start.
var saleTime = time.Date(2026, 12, 1, 3, 0, 0, 0, time.UTC)

func ms(t time.Time) int64 { return t.UnixMilli() }

func day(s string) openapi_types.Date {
	d, _ := time.Parse(time.DateOnly, s)
	return openapi_types.Date{Time: d}
}

func shiftItem(f fixture, id, staff uuid.UUID, closed bool) apigen.SyncPushItem {
	s := apigen.PushShift{
		Id: id, OutletId: f.outlet, DeviceId: f.device, OpenedByStaffId: staff, OpenedAtMillis: ms(saleTime.Add(-time.Hour)),
		OpeningCash: 200000, BusinessDate: day("2026-12-01"),
	}
	if closed {
		at, counted, expected, diff := ms(saleTime.Add(8*time.Hour)), int64(254000), int64(255000), int64(-1000)
		s.ClosedByStaffId, s.ClosedAtMillis, s.CountedCash, s.ExpectedCash, s.Difference = &staff, &at, &counted, &expected, &diff
		s.CloseNote = "kurang seribu"
	}
	return apigen.SyncPushItem{Id: ids.New(), Entity: apigen.PushEntityShift, Shift: &s}
}

// orderItem is two coffees at 25.000 with 10% tax on top: 55.000.
func orderItem(f fixture, id, shift, staff uuid.UUID, receipt string, status apigen.PushOrderStatus) apigen.SyncPushItem {
	o := apigen.PushOrder{
		Id: id, ShiftId: shift, OutletId: f.outlet, DeviceId: f.device, StaffId: staff, Status: status,
		OrderType: apigen.OrderType("take_away"), ReceiptNo: receipt, BusinessDate: day("2026-12-01"),
		CreatedAtMillis: ms(saleTime), TaxRateBp: 1000, TaxLabel: "PBJT",
		Gross: 50000, Subtotal: 50000, Tax: 5000, Total: 55000,
		Lines: []apigen.PushOrderLine{{
			Id: ids.New(), ItemId: ids.New(), VariantId: ids.New(), ItemName: "Kopi Susu", VariantName: "Regular",
			UnitPrice: 25000, Qty: 2, Taxable: true, ServiceApplies: true, Gross: 50000, Net: 50000,
			Modifiers: []apigen.PushModifier{{GroupId: ids.New(), ModifierId: ids.New(), GroupName: "Gula", Name: "Less", Price: 0}},
		}},
		Payments: []apigen.PushPayment{},
	}
	if status == apigen.Paid {
		closed := ms(saleTime.Add(2 * time.Minute))
		o.ClosedAtMillis = &closed
		o.Payments = []apigen.PushPayment{{
			Id: ids.New(), ShiftId: shift, Method: apigen.PaymentMethodCode("cash"), Amount: 55000, Tendered: 100000,
			Change: 45000, StaffId: staff, OccurredAtMillis: closed,
		}}
	}
	if status == apigen.Voided {
		closed := ms(saleTime.Add(2 * time.Minute))
		o.ClosedAtMillis, o.VoidReason, o.VoidedByStaffId = &closed, "Salah input", &staff
	}
	return apigen.SyncPushItem{Id: ids.New(), Entity: apigen.PushEntityOrder, Order: &o}
}

func push(t *testing.T, base string, f fixture, items ...apigen.SyncPushItem) []apigen.SyncPushItemResult {
	t.Helper()
	res := decode[apigen.SyncPushResult](t, deviceDo(t, base, f.token, http.MethodPost, "/v1/device/sync/push", apigen.SyncPushRequest{Items: items}), http.StatusOK)
	if len(res.Results) != len(items) {
		t.Fatalf("results = %d, want %d", len(res.Results), len(items))
	}
	for i, r := range res.Results {
		if r.Id != items[i].Id {
			t.Fatalf("result %d id = %s, want %s", i, r.Id, items[i].Id)
		}
	}
	return res.Results
}

func wantStatus(t *testing.T, got []apigen.SyncPushItemResult, want ...apigen.PushStatus) {
	t.Helper()
	for i, w := range want {
		if got[i].Status != w {
			code := ""
			if got[i].Code != nil {
				code = *got[i].Code
			}
			t.Fatalf("item %d status = %s (%s), want %s", i, got[i].Status, code, w)
		}
	}
}

func countRows(t *testing.T, pool *pgxpool.Pool, sql string, args ...any) int {
	t.Helper()
	var n int
	if err := pool.QueryRow(context.Background(), sql, args...).Scan(&n); err != nil {
		t.Fatal(err)
	}
	return n
}

func TestPushIsIdempotentAndFinalRowsStay(t *testing.T) {
	srv, pool := newServer(t)
	f := seed(t, pool, "Kopi Senja", "K1")
	staff, shift, order := ids.New(), ids.New(), ids.New()

	// shift open then closed; a closed shift answers duplicate
	wantStatus(t, push(t, srv.URL, f, shiftItem(f, shift, staff, false)), apigen.Accepted)
	wantStatus(t, push(t, srv.URL, f, shiftItem(f, shift, staff, false)), apigen.Accepted)
	// Open bill snapshot, then paid, then the same paid event retried after a lost reply
	open := orderItem(f, order, shift, staff, "K1-261201-001", apigen.Open)
	paid := orderItem(f, order, shift, staff, "K1-261201-001", apigen.Paid)
	cash := apigen.SyncPushItem{Id: ids.New(), Entity: apigen.PushEntityCashMovement, CashMovement: &apigen.PushCashMovement{
		Id: ids.New(), ShiftId: shift, Kind: apigen.Out, Amount: 20000, Reason: "Beli es batu", StaffId: staff, OccurredAtMillis: ms(saleTime),
	}}
	override := apigen.SyncPushItem{Id: ids.New(), Entity: apigen.PushEntityOverride, Override: &apigen.PushOverride{
		Id: ids.New(), Action: "discount", EntityId: order, RequestedByStaffId: staff, ApprovedByStaffId: ids.New(), OccurredAtMillis: ms(saleTime),
	}}
	wantStatus(t, push(t, srv.URL, f, open, paid, cash, override), apigen.Accepted, apigen.Accepted, apigen.Accepted, apigen.Accepted)
	wantStatus(t, push(t, srv.URL, f, open, paid, cash, override), apigen.Duplicate, apigen.Duplicate, apigen.Duplicate, apigen.Duplicate)
	wantStatus(t, push(t, srv.URL, f, shiftItem(f, shift, staff, true)), apigen.Accepted)
	wantStatus(t, push(t, srv.URL, f, shiftItem(f, shift, staff, true), shiftItem(f, shift, staff, false)), apigen.Duplicate, apigen.Duplicate)

	if n := countRows(t, pool, "SELECT count(*) FROM orders WHERE id = $1 AND status = 'paid' AND flags = '{}'", order); n != 1 {
		t.Fatalf("paid orders = %d", n)
	}
	if n := countRows(t, pool, "SELECT count(*) FROM order_lines WHERE order_id = $1", order); n != 1 {
		t.Fatalf("lines = %d", n)
	}
	if n := countRows(t, pool, "SELECT count(*) FROM payments WHERE order_id = $1", order); n != 1 {
		t.Fatalf("payments = %d", n)
	}
	if n := countRows(t, pool, "SELECT count(*) FROM shifts WHERE id = $1 AND difference = -1000", shift); n != 1 {
		t.Fatalf("closed shifts = %d", n)
	}
	if n := countRows(t, pool, "SELECT count(*) FROM cash_movements WHERE shift_id = $1", shift); n != 1 {
		t.Fatalf("cash movements = %d", n)
	}
	if n := countRows(t, pool, "SELECT count(*) FROM river_job WHERE kind = 'report.rollup_day'"); n != 1 {
		t.Fatalf("rollup jobs = %d", n)
	}

	// the database itself refuses to change a paid order, even for the merchant role
	ctx := tenantctx.WithMerchant(context.Background(), f.merchant)
	err := db.InMerchantTx(ctx, pool, func(q *dbq.Queries) error {
		return q.SetOrderStatus(ctx, dbq.SetOrderStatusParams{ID: order, Status: "open"})
	})
	if err == nil {
		t.Fatal("paid order was changed")
	}

	if err := report.Rollup(context.Background(), pool, report.RollupArgs{MerchantID: f.merchant, OutletID: f.outlet, BusinessDate: "2026-12-01"}); err != nil {
		t.Fatal(err)
	}
	var orders int
	var total, tax int64
	if err := pool.QueryRow(context.Background(), "SELECT orders, total, tax FROM daily_sales WHERE outlet_id = $1 AND business_date = '2026-12-01'", f.outlet).Scan(&orders, &total, &tax); err != nil {
		t.Fatal(err)
	}
	if orders != 1 || total != 55000 || tax != 5000 {
		t.Fatalf("daily sales = %d orders, %d total, %d tax", orders, total, tax)
	}
	if n := countRows(t, pool, "SELECT count(*) FROM daily_payment_totals WHERE outlet_id = $1 AND method_code = 'cash' AND amount = 55000", f.outlet); n != 1 {
		t.Fatalf("payment totals = %d", n)
	}
}

func TestPushFlagsButNeverRefusesASale(t *testing.T) {
	srv, pool := newServer(t)
	f := seed(t, pool, "Kopi Senja", "K1")
	other := seed(t, pool, "Roti Pagi", "R1")
	staff, shift := ids.New(), ids.New()

	// total that does not match the outlet rules, sold at 01:00 WIB on the next calendar day but claimed for the 2nd
	odd := orderItem(f, ids.New(), shift, staff, "K1-261201-002", apigen.Paid)
	odd.Order.Total, odd.Order.Payments[0].Amount = 54000, 54000
	odd.Order.BusinessDate = day("2026-12-02")
	late := ms(time.Date(2026, 12, 1, 18, 0, 0, 0, time.UTC))
	odd.Order.ClosedAtMillis = &late

	// receipt number already used by another order of the outlet
	dup := orderItem(f, ids.New(), shift, staff, "K1-261201-002", apigen.Paid)
	// order claiming another outlet
	foreign := orderItem(f, ids.New(), shift, staff, "K1-261201-003", apigen.Voided)
	foreign.Order.OutletId = other.outlet

	got := push(t, srv.URL, f, odd, dup, foreign)
	wantStatus(t, got, apigen.Accepted, apigen.Rejected, apigen.Rejected)
	if *got[1].Code != "receipt_conflict" || *got[2].Code != "validation_failed" {
		t.Fatalf("codes = %s, %s", *got[1].Code, *got[2].Code)
	}
	var flags []string
	var date time.Time
	if err := pool.QueryRow(context.Background(), "SELECT flags, business_date FROM orders WHERE id = $1", odd.Order.Id).Scan(&flags, &date); err != nil {
		t.Fatal(err)
	}
	if len(flags) != 2 || flags[0] != "price_mismatch" || flags[1] != "business_date_mismatch" {
		t.Fatalf("flags = %v", flags)
	}
	if date.Format(time.DateOnly) != "2026-12-01" {
		t.Fatalf("business date = %s, want the server's 2026-12-01", date.Format(time.DateOnly))
	}

	// another merchant's device cannot reach the order by its id
	steal := orderItem(other, odd.Order.Id, ids.New(), staff, "R1-261201-001", apigen.Paid)
	wantStatus(t, push(t, srv.URL, other, steal), apigen.Rejected)
	if n := countRows(t, pool, "SELECT count(*) FROM orders WHERE outlet_id = $1", other.outlet); n != 0 {
		t.Fatalf("orders of the other merchant = %d", n)
	}

}

func TestRevokedDeviceStillDeliversEarlierSales(t *testing.T) {
	srv, pool := newServer(t)
	f := seed(t, pool, "Kopi Senja", "K1")
	staff, shift := ids.New(), ids.New()
	revokedAt := saleTime.Add(time.Hour)
	if _, err := pool.Exec(context.Background(), "UPDATE devices SET revoked_at = $1 WHERE id = $2", revokedAt, f.device); err != nil {
		t.Fatal(err)
	}

	before := orderItem(f, ids.New(), shift, staff, "K1-261201-001", apigen.Paid)
	after := orderItem(f, ids.New(), shift, staff, "K1-261201-002", apigen.Paid)
	after.Order.CreatedAtMillis = ms(revokedAt.Add(time.Minute))
	closed := ms(revokedAt.Add(2 * time.Minute))
	after.Order.ClosedAtMillis, after.Order.Payments[0].OccurredAtMillis = &closed, closed
	// opened before the revoke but paid after it: the payment happened on a removed device
	paidLate := orderItem(f, ids.New(), shift, staff, "K1-261201-003", apigen.Paid)
	paidLate.Order.Payments[0].OccurredAtMillis = closed
	cashAfter := apigen.SyncPushItem{Id: ids.New(), Entity: apigen.PushEntityCashMovement, CashMovement: &apigen.PushCashMovement{
		Id: ids.New(), ShiftId: shift, Kind: apigen.NoSale, Reason: "Cek laci", StaffId: staff, OccurredAtMillis: closed,
	}}

	got := push(t, srv.URL, f, before, after, paidLate, cashAfter)
	wantStatus(t, got, apigen.Accepted, apigen.Rejected, apigen.Rejected, apigen.Rejected)
	for _, r := range got[1:] {
		if r.Code == nil || *r.Code != "device_revoked" {
			t.Fatalf("code = %v, want device_revoked", r.Code)
		}
	}
	if n := countRows(t, pool, "SELECT count(*) FROM orders WHERE outlet_id = $1", f.outlet); n != 1 {
		t.Fatalf("orders = %d, want only the one before the revoke", n)
	}
	// a retry of the accepted sale stays a duplicate
	wantStatus(t, push(t, srv.URL, f, before), apigen.Duplicate)

	// every other device route stays closed
	res := deviceDo(t, srv.URL, f.token, http.MethodGet, "/v1/device/sync/pull", nil)
	if res.status != http.StatusForbidden {
		t.Fatalf("pull after revoke = %d", res.status)
	}
}
