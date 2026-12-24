//go:build integration

package httpapi_test

import (
	"context"
	"net/http"
	"strconv"
	"testing"
	"time"

	"github.com/google/uuid"

	"github.com/middleearthdev/tapumi-pos/internal/apigen"
	"github.com/middleearthdev/tapumi-pos/internal/core/ids"
)

func adjustmentItem(f fixture, shift, approver uuid.UUID, amount int64, reason string) apigen.SyncPushItem {
	return apigen.SyncPushItem{Id: ids.New(), Entity: apigen.PushEntityShiftAdjustment, ShiftAdjustment: &apigen.PushShiftAdjustment{
		Id: ids.New(), ShiftId: shift, OutletId: f.outlet, DeviceId: f.device, Amount: amount, Reason: reason,
		StaffId: ids.New(), ApprovedByStaffId: approver, OccurredAtMillis: ms(saleTime.Add(12 * time.Hour)),
	}}
}

func TestDiscountPresetsReachTheDeviceAndStayPrivate(t *testing.T) {
	srv, pool := newServer(t)
	f := seed(t, pool, "Kopi Senja", "K1")
	other := seed(t, pool, "Roti Pagi", "R1")
	br := ownerBrowser(t, srv.URL, f)
	path := "/v1/backoffice/outlets/" + f.outlet.String() + "/discount-presets"
	in := apigen.DiscountPresetInput{Name: " Promo Senin ", Kind: "percent", Value: 1000, Scope: "order"}

	made := decode[apigen.DiscountPreset](t, br.do(http.MethodPost, path, in), http.StatusCreated)
	if made.Name != "Promo Senin" || made.Value != 1000 {
		t.Fatalf("preset = %+v", made)
	}
	for name, bad := range map[string]apigen.DiscountPresetInput{
		"over 100%": {Name: "X", Kind: "percent", Value: 10001, Scope: "order"},
		"zero":      {Name: "X", Kind: "amount", Value: 0, Scope: "line"},
		"no name":   {Name: " ", Kind: "amount", Value: 1000, Scope: "line"},
		"bad scope": {Name: "X", Kind: "amount", Value: 1000, Scope: "shop"},
	} {
		if res := br.do(http.MethodPost, path, bad); res.status != http.StatusBadRequest {
			t.Fatalf("%s = %d", name, res.status)
		}
	}
	first := decode[apigen.SyncPull](t, get(t, srv.URL+"/v1/device/sync/pull", f.token), http.StatusOK)
	if len(first.DiscountPresets) != 1 || first.DiscountPresets[0].Id != made.Id || first.DiscountPresets[0].Deleted {
		t.Fatalf("pulled = %+v", first.DiscountPresets)
	}

	in.Value = 1500
	decode[apigen.DiscountPreset](t, br.do(http.MethodPut, path+"/"+made.Id.String(), in), http.StatusOK)
	stranger := ownerBrowser(t, srv.URL, other)
	if res := stranger.do(http.MethodDelete, path+"/"+made.Id.String(), nil); res.status != http.StatusNotFound {
		t.Fatalf("another merchant deletes = %d", res.status)
	}
	if res := br.do(http.MethodDelete, path+"/"+made.Id.String(), nil); res.status != http.StatusNoContent {
		t.Fatalf("delete = %d", res.status)
	}
	cat := decode[apigen.Catalog](t, br.do(http.MethodGet, "/v1/backoffice/outlets/"+f.outlet.String()+"/catalog", nil), http.StatusOK)
	if len(cat.DiscountPresets) != 0 {
		t.Fatalf("live presets = %+v", cat.DiscountPresets)
	}
	next := decode[apigen.SyncPull](t, get(t, srv.URL+"/v1/device/sync/pull?cursor="+strconv.FormatInt(first.NextCursor, 10), f.token), http.StatusOK)
	if len(next.DiscountPresets) != 1 || !next.DiscountPresets[0].Deleted {
		t.Fatalf("tombstone = %+v", next.DiscountPresets)
	}
	theirs := decode[apigen.SyncPull](t, get(t, srv.URL+"/v1/device/sync/pull", other.token), http.StatusOK)
	if len(theirs.DiscountPresets) != 0 {
		t.Fatalf("another merchant pulls %+v", theirs.DiscountPresets)
	}
}

func TestShiftAdjustmentLeavesTheClosedShiftAndCountsInReports(t *testing.T) {
	srv, pool := newServer(t)
	f := seed(t, pool, "Kopi Senja", "K1")
	other := seed(t, pool, "Roti Pagi", "R1")
	staff, shift, openShift := ids.New(), ids.New(), ids.New()
	fix := adjustmentItem(f, shift, ids.New(), 1000, "Salah hitung")

	wantStatus(t, push(t, srv.URL, f, shiftItem(f, shift, staff, true), fix), apigen.Accepted, apigen.Accepted)
	wantStatus(t, push(t, srv.URL, f, fix), apigen.Duplicate)
	wantStatus(t, push(t, srv.URL, f, shiftItem(f, openShift, staff, false),
		adjustmentItem(f, openShift, ids.New(), 1000, "Masih buka"),
		adjustmentItem(f, shift, ids.New(), 0, "Nol"),
		adjustmentItem(f, shift, ids.New(), 500, " ")),
		apigen.Accepted, apigen.Rejected, apigen.Rejected, apigen.Rejected)
	wantStatus(t, push(t, srv.URL, other, adjustmentItem(f, shift, ids.New(), 500, "Bukan miliknya")), apigen.Rejected)

	if n := countRows(t, pool, "SELECT count(*) FROM shifts WHERE id = $1 AND difference = -1000", shift); n != 1 {
		t.Fatal("the closed shift changed")
	}
	for _, sql := range []string{"UPDATE shift_adjustments SET amount = 1", "DELETE FROM shift_adjustments"} {
		if _, err := pool.Exec(context.Background(), sql); err == nil {
			t.Fatalf("%q was allowed", sql)
		}
	}

	br := ownerBrowser(t, srv.URL, f)
	const q = "?from=2026-12-01&to=2026-12-01"
	rows := decode[apigen.ShiftReport](t, br.do(http.MethodGet, "/v1/backoffice/reports/shifts"+q, nil), http.StatusOK).Items
	found := false
	for _, r := range rows {
		if r.Id == shift {
			found = true
			if *r.Difference != -1000 || r.Adjustment != 1000 || r.AdjustmentNote != "Salah hitung" {
				t.Fatalf("shift row = %+v", r)
			}
		}
	}
	if !found {
		t.Fatalf("rows = %+v", rows)
	}
	pays := decode[apigen.PaymentTotalsReport](t, br.do(http.MethodGet, "/v1/backoffice/reports/payments"+q, nil), http.StatusOK)
	if pays.CashDifference != 0 {
		t.Fatalf("cash difference = %d", pays.CashDifference)
	}
}

func TestFindDeviceSaleReturnsTheSaleWithItsRefunds(t *testing.T) {
	srv, pool := newServer(t)
	f := seed(t, pool, "Kopi Senja", "K1")
	other := seed(t, pool, "Roti Pagi", "R1")
	staff, shift := ids.New(), ids.New()
	sale := orderItem(f, ids.New(), shift, staff, "K1-261201-001", apigen.Paid)
	name := "Promo Senin"
	sale.Order.OrderDiscountName = &name
	bill := orderItem(f, ids.New(), shift, staff, "K1-261201-002", apigen.Open)
	refund := refundItem(f, sale.Order, shift, 27500, saleTime.Add(time.Hour), "2026-12-01")
	wantStatus(t, push(t, srv.URL, f, sale, bill, refund), apigen.Accepted, apigen.Accepted, apigen.Accepted)

	url := srv.URL + "/v1/device/sales?receiptNo="
	got := decode[apigen.DeviceSale](t, get(t, url+"k1-261201-001", f.token), http.StatusOK)
	o := got.Order
	if o.Id != sale.Order.Id || o.Total != sale.Order.Total || len(o.Lines) != len(sale.Order.Lines) || len(o.Payments) != 1 ||
		o.CreatedAtMillis != sale.Order.CreatedAtMillis || *o.OrderDiscountName != name || o.BusinessDate.String() != "2026-12-01" {
		t.Fatalf("order = %+v", o)
	}
	if len(got.Refunds) != 1 || got.Refunds[0].Amount != 27500 || len(got.Refunds[0].Lines) != 1 {
		t.Fatalf("refunds = %+v", got.Refunds)
	}
	for what, res := range map[string]reply{
		"open bill":        get(t, url+"K1-261201-002", f.token),
		"unknown":          get(t, url+"K1-261201-999", f.token),
		"another merchant": get(t, url+"K1-261201-001", other.token),
	} {
		if res.status != http.StatusNotFound {
			t.Fatalf("%s = %d", what, res.status)
		}
	}
	if res := get(t, url+"K1-261201-001", "wrong"); res.status != http.StatusUnauthorized {
		t.Fatalf("bad token = %d", res.status)
	}
}
