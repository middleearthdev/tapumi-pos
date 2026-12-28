package sync

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"log/slog"
	"strings"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgconn"
	"github.com/jackc/pgx/v5/pgtype"
	"github.com/jackc/pgx/v5/pgxpool"
	"github.com/riverqueue/river"

	"github.com/middleearthdev/tapumi-pos/internal/apigen"
	"github.com/middleearthdev/tapumi-pos/internal/core/bizday"
	"github.com/middleearthdev/tapumi-pos/internal/core/clock"
	"github.com/middleearthdev/tapumi-pos/internal/core/db"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
	"github.com/middleearthdev/tapumi-pos/internal/core/jobs"
	"github.com/middleearthdev/tapumi-pos/internal/core/money"
	"github.com/middleearthdev/tapumi-pos/internal/device"
	"github.com/middleearthdev/tapumi-pos/internal/report"
)

// Rejection codes; a rejected item is never retried by the device (docs/OFFLINE_SYNC.md → Push).
const (
	CodeValidation      = "validation_failed"
	CodeReceiptConflict = "receipt_conflict"
	CodeDeviceRevoked   = "device_revoked"
)

// Flags kept on stored rows for the owner to check; they never refuse a sale.
const (
	FlagPriceMismatch   = "price_mismatch"
	FlagClockSkew       = "clock_skew"
	FlagBusinessDateFix = "business_date_mismatch"
	FlagOrderMissing    = "order_missing"
	FlagRefundExceeds   = "refund_exceeds_paid"
)

// MaxSkew is how far ahead of the server a device clock may run before the row is flagged.
const MaxSkew = 5 * time.Minute

// Pusher stores device outbox items; each item commits on its own so one bad item never blocks the rest.
type Pusher struct {
	Pool  *pgxpool.Pool
	Jobs  *jobs.Client
	Clock clock.Clock
	Log   *slog.Logger
}

type rejection struct{ code, detail string }

func (r rejection) Error() string { return r.code + ": " + r.detail }

func reject(code, format string, args ...any) error {
	return rejection{code, fmt.Sprintf(format, args...)}
}

var errDuplicate = errors.New("duplicate")

type outletRule struct {
	merchantID uuid.UUID
	rule       bizday.Rule
}

// Push answers every item in request order.
func (p *Pusher) Push(ctx context.Context, d device.Device, items []apigen.SyncPushItem) ([]apigen.SyncPushItemResult, error) {
	rule, err := p.outletRule(ctx, d)
	if err != nil {
		return nil, err
	}
	out := make([]apigen.SyncPushItemResult, len(items))
	for i, it := range items {
		out[i] = apigen.SyncPushItemResult{Id: it.Id, Status: apigen.Accepted}
		err := db.InMerchantTxWithTx(ctx, p.Pool, func(tx pgx.Tx, q *dbq.Queries) error {
			return p.store(ctx, tx, q, d, rule, it)
		})
		var rej rejection
		switch {
		case err == nil:
		case errors.Is(err, errDuplicate):
			out[i].Status = apigen.Duplicate
		case errors.As(err, &rej):
			code := rej.code
			out[i].Status, out[i].Code = apigen.Rejected, &code
			p.Log.WarnContext(ctx, "push rejected", "device_id", d.ID, "entity", it.Entity, "code", rej.code, "detail", rej.detail)
		default:
			return nil, fmt.Errorf("sync: push %s %s: %w", it.Entity, it.Id, err)
		}
	}
	err = db.InMerchantTx(ctx, p.Pool, func(q *dbq.Queries) error {
		if err := p.trackRejections(ctx, q, d, items, out); err != nil {
			return err
		}
		return q.MarkDeviceSynced(ctx, dbq.MarkDeviceSyncedParams{SyncedAt: p.Clock.Now(), ID: d.ID})
	})
	return out, err
}

// trackRejections keeps what the device still holds as refused, so the owner sees it in the reports.
func (p *Pusher) trackRejections(ctx context.Context, q *dbq.Queries, d device.Device, items []apigen.SyncPushItem, results []apigen.SyncPushItemResult) error {
	var stored []uuid.UUID
	for i, r := range results {
		if r.Status != apigen.Rejected {
			stored = append(stored, r.Id)
			continue
		}
		if err := q.UpsertPushRejection(ctx, dbq.UpsertPushRejectionParams{
			OutboxID: r.Id, OutletID: d.OutletID, DeviceID: d.ID, Entity: string(items[i].Entity), Code: *r.Code, ReceivedAt: p.Clock.Now(),
		}); err != nil {
			return fmt.Errorf("sync: track rejection: %w", err)
		}
	}
	if len(stored) == 0 {
		return nil
	}
	return q.DeletePushRejections(ctx, dbq.DeletePushRejectionsParams{DeviceID: d.ID, OutboxIds: stored})
}

func (p *Pusher) outletRule(ctx context.Context, d device.Device) (outletRule, error) {
	var o dbq.Outlet
	err := db.InMerchantTx(ctx, p.Pool, func(q *dbq.Queries) error {
		var err error
		o, err = q.GetOutlet(ctx, d.OutletID)
		return err
	})
	if err != nil {
		return outletRule{}, fmt.Errorf("sync: outlet: %w", err)
	}
	loc, err := time.LoadLocation(o.Timezone)
	if err != nil {
		return outletRule{}, fmt.Errorf("sync: outlet timezone: %w", err)
	}
	starts := time.Duration(o.BusinessDayStartsAt.Microseconds) * time.Microsecond
	return outletRule{merchantID: o.MerchantID, rule: bizday.Rule{Loc: loc, StartsAt: starts}}, nil
}

// lastOccurred is the latest device time in an item; nil when the payload is missing.
func lastOccurred(it apigen.SyncPushItem) *int64 {
	latest := func(ts ...*int64) *int64 {
		var m *int64
		for _, t := range ts {
			if t != nil && (m == nil || *t > *m) {
				m = t
			}
		}
		return m
	}
	switch {
	case it.Order != nil:
		ts := []*int64{&it.Order.CreatedAtMillis, it.Order.ClosedAtMillis}
		for i := range it.Order.Payments {
			ts = append(ts, &it.Order.Payments[i].OccurredAtMillis)
		}
		return latest(ts...)
	case it.Shift != nil:
		return latest(&it.Shift.OpenedAtMillis, it.Shift.ClosedAtMillis)
	case it.CashMovement != nil:
		return &it.CashMovement.OccurredAtMillis
	case it.Override != nil:
		return &it.Override.OccurredAtMillis
	case it.Refund != nil:
		return &it.Refund.OccurredAtMillis
	case it.ShiftAdjustment != nil:
		return &it.ShiftAdjustment.OccurredAtMillis
	case it.PinLockout != nil:
		return &it.PinLockout.OccurredAtMillis
	}
	return nil
}

func (p *Pusher) store(ctx context.Context, tx pgx.Tx, q *dbq.Queries, d device.Device, r outletRule, it apigen.SyncPushItem) error {
	if d.RevokedAt != nil {
		// anything the device did after it was removed is refused; earlier sales still count (docs/OFFLINE_SYNC.md)
		if t := lastOccurred(it); t == nil || millis(*t).After(*d.RevokedAt) {
			return reject(CodeDeviceRevoked, "event after revoke")
		}
	}
	var err error
	switch it.Entity {
	case apigen.PushEntityOrder:
		if it.Order == nil {
			return reject(CodeValidation, "order missing")
		}
		err = p.storeOrder(ctx, tx, q, d, r, *it.Order)
	case apigen.PushEntityShift:
		if it.Shift == nil {
			return reject(CodeValidation, "shift missing")
		}
		err = p.storeShift(ctx, q, d, r, *it.Shift)
	case apigen.PushEntityCashMovement:
		if it.CashMovement == nil {
			return reject(CodeValidation, "cashMovement missing")
		}
		err = p.storeCash(ctx, q, d, *it.CashMovement)
	case apigen.PushEntityOverride:
		if it.Override == nil {
			return reject(CodeValidation, "override missing")
		}
		err = p.storeOverride(ctx, q, d, *it.Override)
	case apigen.PushEntityRefund:
		if it.Refund == nil {
			return reject(CodeValidation, "refund missing")
		}
		err = p.storeRefund(ctx, tx, q, d, r, *it.Refund)
	case apigen.PushEntityShiftAdjustment:
		if it.ShiftAdjustment == nil {
			return reject(CodeValidation, "shiftAdjustment missing")
		}
		err = p.storeAdjustment(ctx, q, d, *it.ShiftAdjustment)
	case apigen.PushEntityPinLockout:
		if it.PinLockout == nil {
			return reject(CodeValidation, "pinLockout missing")
		}
		err = p.storeLockout(ctx, q, d, *it.PinLockout)
	default:
		return reject(CodeValidation, "unknown entity %q", it.Entity)
	}
	var pgErr *pgconn.PgError
	if errors.As(err, &pgErr) {
		switch pgErr.Code {
		case "23505":
			if strings.HasSuffix(pgErr.ConstraintName, "_pkey") {
				return reject(CodeValidation, "id already used: %s", pgErr.ConstraintName)
			}
			return reject(CodeReceiptConflict, "%s", pgErr.ConstraintName)
		case "23514", "23502", "22P02":
			return reject(CodeValidation, "%s", pgErr.Message)
		}
	}
	return err
}

func millis(ms int64) time.Time { return time.UnixMilli(ms).UTC() }

func optMillis(ms *int64) *time.Time {
	if ms == nil {
		return nil
	}
	t := millis(*ms)
	return &t
}

func text(s *string) string {
	if s == nil {
		return ""
	}
	return *s
}

func nullID(id *uuid.UUID) uuid.NullUUID {
	if id == nil {
		return uuid.NullUUID{}
	}
	return uuid.NullUUID{UUID: *id, Valid: true}
}

func pgDate(t time.Time) pgtype.Date { return pgtype.Date{Time: t, Valid: true} }

func (p *Pusher) skewed(t time.Time, now time.Time) bool { return t.After(now.Add(MaxSkew)) }

func (p *Pusher) storeShift(ctx context.Context, q *dbq.Queries, d device.Device, r outletRule, s apigen.PushShift) error {
	if s.OutletId != d.OutletID || s.DeviceId != d.ID {
		return reject(CodeValidation, "shift of another device")
	}
	now := p.Clock.Now()
	openedAt := millis(s.OpenedAtMillis)
	flags := []string{}
	date := bizday.Date(openedAt, r.rule.Loc, r.rule.StartsAt)
	if !date.Equal(s.BusinessDate.Time) {
		flags = append(flags, FlagBusinessDateFix)
	}
	if p.skewed(openedAt, now) || (s.ClosedAtMillis != nil && p.skewed(millis(*s.ClosedAtMillis), now)) {
		flags = append(flags, FlagClockSkew)
	}
	cur, err := q.GetShiftForPush(ctx, s.Id)
	switch {
	case errors.Is(err, pgx.ErrNoRows):
		return q.InsertShift(ctx, dbq.InsertShiftParams{
			ID: s.Id, OutletID: d.OutletID, DeviceID: d.ID, OpenedBy: s.OpenedByStaffId, OpenedAt: openedAt,
			OpeningCash: s.OpeningCash, BusinessDate: pgDate(date), ClosedBy: nullID(s.ClosedByStaffId),
			ClosedAt: optMillis(s.ClosedAtMillis), CountedCash: s.CountedCash, ExpectedCash: s.ExpectedCash,
			Difference: s.Difference, CloseNote: s.CloseNote, Flags: flags, ReceivedAt: now,
		})
	case err != nil:
		return err
	case cur.DeviceID != d.ID:
		return reject(CodeValidation, "shift id used by another device")
	case cur.ClosedAt != nil:
		return errDuplicate
	}
	return q.UpdateOpenShift(ctx, dbq.UpdateOpenShiftParams{
		ID: s.Id, OpenedBy: s.OpenedByStaffId, OpenedAt: openedAt, OpeningCash: s.OpeningCash,
		BusinessDate: pgDate(date), ClosedBy: nullID(s.ClosedByStaffId), ClosedAt: optMillis(s.ClosedAtMillis),
		CountedCash: s.CountedCash, ExpectedCash: s.ExpectedCash, Difference: s.Difference, CloseNote: s.CloseNote,
		Flags: flags,
	})
}

func discountOf(kind *apigen.PushDiscountKind, value int64) *money.Discount {
	if kind == nil || value <= 0 {
		return nil
	}
	return &money.Discount{Kind: money.DiscountKind(*kind), Value: value}
}

// priceMatches reprices the order with the same rules as the device and compares every total.
func priceMatches(o apigen.PushOrder) bool {
	in := money.Order{
		Settings: money.Settings{
			TaxRateBP: int64(o.TaxRateBp), TaxInclusive: o.TaxInclusive,
			ServiceRateBP: int64(o.ServiceRateBp), ServiceTaxable: o.ServiceTaxable,
		},
		OrderDiscount: discountOf(o.OrderDiscountKind, o.OrderDiscountValue),
	}
	for _, l := range o.Lines {
		in.Lines = append(in.Lines, money.Line{
			UnitPrice: l.UnitPrice, Qty: l.Qty, Taxable: l.Taxable, ServiceApplies: l.ServiceApplies,
			Discount: discountOf(l.DiscountKind, l.DiscountValue),
		})
	}
	got := money.Price(in)
	if got.Gross != o.Gross || got.DiscountTotal != o.DiscountTotal || got.Subtotal != o.Subtotal ||
		got.Service != o.Service || got.Tax != o.Tax || got.Total != o.Total {
		return false
	}
	for i, l := range o.Lines {
		g := got.Lines[i]
		if g.Gross != l.Gross || g.Discount != l.LineDiscount || g.OrderDiscount != l.OrderDiscount || g.Net != l.Net {
			return false
		}
	}
	return true
}

// orderFlags checks money, the device clock and the business date; a wrong date is replaced by the server's.
func (p *Pusher) orderFlags(o apigen.PushOrder, r outletRule, now time.Time) ([]string, time.Time) {
	flags := []string{}
	if !priceMatches(o) {
		flags = append(flags, FlagPriceMismatch)
	}
	opened := millis(o.CreatedAtMillis)
	last := opened
	if o.ClosedAtMillis != nil {
		last = millis(*o.ClosedAtMillis)
	}
	if p.skewed(opened, now) || p.skewed(last, now) {
		flags = append(flags, FlagClockSkew)
	}
	// an Open bill is numbered when saved or paid, so its date lies between opening and closing
	lo := bizday.Date(opened, r.rule.Loc, r.rule.StartsAt)
	hi := bizday.Date(last, r.rule.Loc, r.rule.StartsAt)
	date := o.BusinessDate.Time
	if date.Before(lo) || date.After(hi) {
		flags = append(flags, FlagBusinessDateFix)
		date = hi
	}
	return flags, date
}

func (p *Pusher) storeOrder(ctx context.Context, tx pgx.Tx, q *dbq.Queries, d device.Device, r outletRule, o apigen.PushOrder) error {
	if o.OutletId != d.OutletID || o.DeviceId != d.ID {
		return reject(CodeValidation, "order of another device")
	}
	if o.ReceiptNo == "" {
		return reject(CodeValidation, "receiptNo missing")
	}
	if o.TaxRateBp > 10000 || o.ServiceRateBp > 10000 || (o.QueueNo != nil && (*o.QueueNo < 0 || *o.QueueNo > 99999)) {
		return reject(CodeValidation, "rate or queue number out of range")
	}
	for _, l := range o.Lines {
		if l.Position < 0 || l.Position > 9999 {
			return reject(CodeValidation, "line position out of range")
		}
	}
	now := p.Clock.Now()
	flags, date := p.orderFlags(o, r, now)
	var queueNo *int32
	if o.QueueNo != nil {
		v := int32(*o.QueueNo) //nolint:gosec // bounded above
		queueNo = &v
	}
	var discountKind *string
	if o.OrderDiscountKind != nil {
		k := string(*o.OrderDiscountKind)
		discountKind = &k
	}
	cur, err := q.GetOrderForPush(ctx, o.Id)
	switch {
	case errors.Is(err, pgx.ErrNoRows):
		err = q.InsertOpenOrder(ctx, dbq.InsertOpenOrderParams{
			ID: o.Id, OutletID: d.OutletID, DeviceID: d.ID, ShiftID: o.ShiftId, StaffID: o.StaffId,
			OrderType: string(o.OrderType), CustomerName: o.CustomerName, ReceiptNo: o.ReceiptNo, QueueNo: queueNo,
			BusinessDate: pgDate(date), OpenedAt: millis(o.CreatedAtMillis), ClosedAt: optMillis(o.ClosedAtMillis),
			OrderDiscountKind: discountKind, OrderDiscountValue: o.OrderDiscountValue,
			OrderDiscountApprovedBy: nullID(o.OrderDiscountApprovedBy), TaxRateBp: int32(o.TaxRateBp), //nolint:gosec // bounded above
			TaxLabel: o.TaxLabel, TaxInclusive: o.TaxInclusive, ServiceRateBp: int32(o.ServiceRateBp), //nolint:gosec // bounded above
			ServiceTaxable: o.ServiceTaxable, Gross: o.Gross, DiscountTotal: o.DiscountTotal, Subtotal: o.Subtotal,
			Service: o.Service, Tax: o.Tax, Total: o.Total, RoundingAmount: o.RoundingAmount, VoidReason: o.VoidReason,
			VoidedBy: nullID(o.VoidedByStaffId), VoidApprovedBy: nullID(o.VoidApprovedBy), Flags: flags, ReceivedAt: now,
			OrderDiscountName: text(o.OrderDiscountName),
		})
	case err != nil:
		return err
	case cur.DeviceID != d.ID:
		return reject(CodeValidation, "order id used by another device")
	case cur.Status != string(apigen.Open):
		return errDuplicate
	default:
		err = q.UpdateOpenOrder(ctx, dbq.UpdateOpenOrderParams{
			ID: o.Id, ShiftID: o.ShiftId, StaffID: o.StaffId,
			OrderType: string(o.OrderType), CustomerName: o.CustomerName, ReceiptNo: o.ReceiptNo, QueueNo: queueNo,
			BusinessDate: pgDate(date), OpenedAt: millis(o.CreatedAtMillis), ClosedAt: optMillis(o.ClosedAtMillis),
			OrderDiscountKind: discountKind, OrderDiscountValue: o.OrderDiscountValue,
			OrderDiscountApprovedBy: nullID(o.OrderDiscountApprovedBy), TaxRateBp: int32(o.TaxRateBp), //nolint:gosec // bounded above
			TaxLabel: o.TaxLabel, TaxInclusive: o.TaxInclusive, ServiceRateBp: int32(o.ServiceRateBp), //nolint:gosec // bounded above
			ServiceTaxable: o.ServiceTaxable, Gross: o.Gross, DiscountTotal: o.DiscountTotal, Subtotal: o.Subtotal,
			Service: o.Service, Tax: o.Tax, Total: o.Total, RoundingAmount: o.RoundingAmount, VoidReason: o.VoidReason,
			VoidedBy: nullID(o.VoidedByStaffId), VoidApprovedBy: nullID(o.VoidApprovedBy), Flags: flags, ReceivedAt: now,
			OrderDiscountName: text(o.OrderDiscountName),
		})
	}
	if err != nil {
		return err
	}
	if err := p.storeChildren(ctx, q, o); err != nil {
		return err
	}
	if o.Status == apigen.Open {
		return nil
	}
	if err := q.SetOrderStatus(ctx, dbq.SetOrderStatusParams{ID: o.Id, Status: string(o.Status)}); err != nil {
		return err
	}
	return p.enqueueRollup(ctx, tx, r.merchantID, d.OutletID, date)
}

func (p *Pusher) storeChildren(ctx context.Context, q *dbq.Queries, o apigen.PushOrder) error {
	if err := q.DeleteOrderLines(ctx, o.Id); err != nil {
		return err
	}
	for _, l := range o.Lines {
		mods, err := json.Marshal(l.Modifiers)
		if err != nil {
			return err
		}
		var kind *string
		if l.DiscountKind != nil {
			k := string(*l.DiscountKind)
			kind = &k
		}
		if err := q.InsertOrderLine(ctx, dbq.InsertOrderLineParams{
			ID: l.Id, OrderID: o.Id, Position: int32(l.Position), ItemID: l.ItemId, VariantID: l.VariantId, //nolint:gosec // bounded in storeOrder
			ItemName: l.ItemName, VariantName: l.VariantName, CategoryName: l.CategoryName, UnitPrice: l.UnitPrice,
			Quantity: l.Qty, Note: l.Note, Taxable: l.Taxable, ServiceApplies: l.ServiceApplies, DiscountKind: kind,
			DiscountValue: l.DiscountValue, DiscountApprovedBy: nullID(l.DiscountApprovedBy), Gross: l.Gross,
			LineDiscount: l.LineDiscount, OrderDiscount: l.OrderDiscount, LineNet: l.Net, Modifiers: mods,
			DiscountName: text(l.DiscountName),
		}); err != nil {
			return err
		}
	}
	for _, pay := range o.Payments {
		if err := q.InsertPayment(ctx, dbq.InsertPaymentParams{
			ID: pay.Id, OrderID: o.Id, ShiftID: pay.ShiftId, MethodCode: string(pay.Method), Amount: pay.Amount,
			Tendered: pay.Tendered, Change: pay.Change, Reference: pay.Reference, StaffID: pay.StaffId,
			OccurredAt: millis(pay.OccurredAtMillis),
		}); err != nil {
			return err
		}
	}
	return nil
}

// enqueueRollup inserts the report job in the same transaction; River tables are outside RLS, so the owner role inserts it.
func (p *Pusher) enqueueRollup(ctx context.Context, tx pgx.Tx, merchantID, outletID uuid.UUID, date time.Time) error {
	if p.Jobs == nil {
		return nil
	}
	if _, err := tx.Exec(ctx, "RESET ROLE"); err != nil {
		return err
	}
	_, err := p.Jobs.InsertTx(ctx, tx, report.RollupArgs{
		MerchantID: merchantID, OutletID: outletID, BusinessDate: date.Format(time.DateOnly),
	}, &river.InsertOpts{MaxAttempts: 10})
	return err
}

func (p *Pusher) storeCash(ctx context.Context, q *dbq.Queries, d device.Device, c apigen.PushCashMovement) error {
	n, err := q.InsertCashMovement(ctx, dbq.InsertCashMovementParams{
		ID: c.Id, OutletID: d.OutletID, DeviceID: d.ID, ShiftID: c.ShiftId, Kind: string(c.Kind), Amount: c.Amount,
		Reason: c.Reason, StaffID: c.StaffId, ApprovedBy: nullID(c.ApprovedByStaffId),
		OccurredAt: millis(c.OccurredAtMillis), ReceivedAt: p.Clock.Now(),
	})
	if err == nil && n == 0 {
		return errDuplicate
	}
	return err
}

// storeLockout keeps a tablet's report of five wrong PINs for the owner; it never locks anything on the server.
func (p *Pusher) storeLockout(ctx context.Context, q *dbq.Queries, d device.Device, l apigen.PushPinLockout) error {
	if l.OutletId != d.OutletID || l.DeviceId != d.ID {
		return reject(CodeValidation, "lockout of another device")
	}
	n, err := q.InsertPinLockout(ctx, dbq.InsertPinLockoutParams{
		ID: l.Id, OutletID: d.OutletID, DeviceID: d.ID, StaffID: l.StaffId,
		OccurredAt: millis(l.OccurredAtMillis), LockedUntil: millis(l.LockedUntilMillis), ReceivedAt: p.Clock.Now(),
	})
	if err == nil && n == 0 {
		return errDuplicate
	}
	return err
}

// storeAdjustment adds a correction next to a closed shift; the shift row itself is never touched.
func (p *Pusher) storeAdjustment(ctx context.Context, q *dbq.Queries, d device.Device, a apigen.PushShiftAdjustment) error {
	if a.OutletId != d.OutletID || a.DeviceId != d.ID {
		return reject(CodeValidation, "adjustment of another device")
	}
	// a shift that has not arrived yet does not refuse its correction, like every other missing reference
	sh, err := q.GetShiftForPush(ctx, a.ShiftId)
	switch {
	case errors.Is(err, pgx.ErrNoRows):
	case err != nil:
		return err
	case sh.DeviceID != d.ID:
		return reject(CodeValidation, "shift of another device")
	case sh.ClosedAt == nil:
		return reject(CodeValidation, "shift is still open")
	}
	n, err := q.InsertShiftAdjustment(ctx, dbq.InsertShiftAdjustmentParams{
		ID: a.Id, OutletID: d.OutletID, DeviceID: d.ID, ShiftID: a.ShiftId, Amount: a.Amount, Reason: a.Reason,
		StaffID: a.StaffId, ApprovedBy: a.ApprovedByStaffId, OccurredAt: millis(a.OccurredAtMillis), ReceivedAt: p.Clock.Now(),
	})
	if err == nil && n == 0 {
		return errDuplicate
	}
	return err
}

func (p *Pusher) storeOverride(ctx context.Context, q *dbq.Queries, d device.Device, o apigen.PushOverride) error {
	n, err := q.InsertOverride(ctx, dbq.InsertOverrideParams{
		ID: o.Id, OutletID: d.OutletID, DeviceID: d.ID, Action: o.Action, EntityID: o.EntityId,
		RequestedBy: o.RequestedByStaffId, ApproverStaffID: o.ApprovedByStaffId, Reason: o.Reason,
		OccurredAt: millis(o.OccurredAtMillis), ReceivedAt: p.Clock.Now(),
	})
	if err == nil && n == 0 {
		return errDuplicate
	}
	return err
}

// storeRefund keeps every refund the device recorded: the money is already back with the customer, so doubts become flags.
func (p *Pusher) storeRefund(ctx context.Context, tx pgx.Tx, q *dbq.Queries, d device.Device, r outletRule, f apigen.PushRefund) error {
	if f.OutletId != d.OutletID || f.DeviceId != d.ID {
		return reject(CodeValidation, "refund of another device")
	}
	if f.Amount <= 0 || strings.TrimSpace(f.Reason) == "" {
		return reject(CodeValidation, "amount or reason missing")
	}
	now := p.Clock.Now()
	at := millis(f.OccurredAtMillis)
	flags := []string{}
	date := bizday.Date(at, r.rule.Loc, r.rule.StartsAt)
	if !date.Equal(f.BusinessDate.Time) {
		flags = append(flags, FlagBusinessDateFix)
	}
	if p.skewed(at, now) {
		flags = append(flags, FlagClockSkew)
	}
	sale, err := q.GetOrderForRefund(ctx, dbq.GetOrderForRefundParams{ID: f.OrderId, OutletID: d.OutletID})
	switch {
	case errors.Is(err, pgx.ErrNoRows):
		flags = append(flags, FlagOrderMissing)
	case err != nil:
		return err
	case sale.Status != string(apigen.Paid) || sale.Refunded+f.Amount > sale.Paid:
		flags = append(flags, FlagRefundExceeds)
	}
	n, err := q.InsertRefund(ctx, dbq.InsertRefundParams{
		ID: f.Id, OutletID: d.OutletID, DeviceID: d.ID, OrderID: f.OrderId, ShiftID: f.ShiftId, BusinessDate: pgDate(date),
		MethodCode: string(f.Method), Amount: f.Amount, Reference: f.Reference, Reason: f.Reason, StaffID: f.StaffId,
		ApprovedBy: f.ApprovedByStaffId, Flags: flags, OccurredAt: at, ReceivedAt: now,
	})
	if err != nil {
		return err
	}
	if n == 0 {
		return errDuplicate
	}
	for _, l := range f.Lines {
		if err := q.InsertRefundLine(ctx, dbq.InsertRefundLineParams{
			RefundID: f.Id, OrderLineID: l.OrderLineId, Quantity: l.Qty, Amount: l.Amount,
		}); err != nil {
			return err
		}
	}
	return p.enqueueRollup(ctx, tx, r.merchantID, d.OutletID, date)
}
