package sync

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"
	openapi_types "github.com/oapi-codegen/runtime/types"

	"github.com/middleearthdev/tapumi-pos/internal/apigen"
	"github.com/middleearthdev/tapumi-pos/internal/core/db"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
	"github.com/middleearthdev/tapumi-pos/internal/device"
)

// ErrSaleNotFound also covers sales of another outlet, unpaid ones and those not pushed yet.
var ErrSaleNotFound = errors.New("sync: sale not found")

// FindSale returns a paid sale of the device's outlet in the shape devices push, with every refund known so far.
func (s *Service) FindSale(ctx context.Context, d device.Device, receiptNo string) (apigen.DeviceSale, error) {
	out := apigen.DeviceSale{Refunds: []apigen.PushRefund{}}
	err := db.InMerchantTx(ctx, s.Pool, func(q *dbq.Queries) error {
		o, err := q.FindPaidOrder(ctx, dbq.FindPaidOrderParams{OutletID: d.OutletID, ReceiptNo: receiptNo})
		if errors.Is(err, pgx.ErrNoRows) {
			return ErrSaleNotFound
		}
		if err != nil {
			return err
		}
		lines, err := q.ListOrderLines(ctx, o.ID)
		if err != nil {
			return err
		}
		pays, err := q.ListOrderPayments(ctx, o.ID)
		if err != nil {
			return err
		}
		if out.Order, err = pushOrder(o, lines, pays); err != nil {
			return err
		}
		refunds, err := q.ListOrderRefunds(ctx, dbq.ListOrderRefundsParams{OrderID: o.ID, OutletID: d.OutletID})
		if err != nil {
			return err
		}
		rows, err := q.ListOrderRefundLines(ctx, dbq.ListOrderRefundLinesParams{OrderID: o.ID, OutletID: d.OutletID})
		if err != nil {
			return err
		}
		byRefund := map[uuid.UUID][]apigen.PushRefundLine{}
		for _, l := range rows {
			byRefund[l.RefundID] = append(byRefund[l.RefundID], apigen.PushRefundLine{OrderLineId: l.OrderLineID, Qty: l.Quantity, Amount: l.Amount})
		}
		for _, r := range refunds {
			ls := byRefund[r.ID]
			if ls == nil {
				ls = []apigen.PushRefundLine{}
			}
			out.Refunds = append(out.Refunds, apigen.PushRefund{
				Id: r.ID, OrderId: r.OrderID, ShiftId: r.ShiftID, OutletId: r.OutletID, DeviceId: r.DeviceID,
				BusinessDate: openapi_types.Date{Time: r.BusinessDate.Time}, Method: apigen.PaymentMethodCode(r.MethodCode),
				Amount: r.Amount, Reference: r.Reference, Reason: r.Reason, StaffId: r.StaffID, ApprovedByStaffId: r.ApprovedBy,
				OccurredAtMillis: r.OccurredAt.UnixMilli(), Lines: ls,
			})
		}
		return nil
	})
	return out, err
}

func pushOrder(o dbq.Order, lines []dbq.OrderLine, pays []dbq.Payment) (apigen.PushOrder, error) {
	out := apigen.PushOrder{
		Id: o.ID, ShiftId: o.ShiftID, OutletId: o.OutletID, DeviceId: o.DeviceID, StaffId: o.StaffID,
		Status: apigen.PushOrderStatus(o.Status), OrderType: apigen.OrderType(o.OrderType), CustomerName: o.CustomerName,
		ReceiptNo: o.ReceiptNo, BusinessDate: openapi_types.Date{Time: o.BusinessDate.Time},
		CreatedAtMillis: o.OpenedAt.UnixMilli(), ClosedAtMillis: unixMillis(o.ClosedAt),
		OrderDiscountKind: discountKind(o.OrderDiscountKind), OrderDiscountValue: o.OrderDiscountValue,
		OrderDiscountApprovedBy: idPtr(o.OrderDiscountApprovedBy), OrderDiscountName: &o.OrderDiscountName,
		TaxRateBp: int(o.TaxRateBp), TaxLabel: o.TaxLabel, TaxInclusive: o.TaxInclusive,
		ServiceRateBp: int(o.ServiceRateBp), ServiceTaxable: o.ServiceTaxable, Gross: o.Gross, DiscountTotal: o.DiscountTotal,
		Subtotal: o.Subtotal, Service: o.Service, Tax: o.Tax, Total: o.Total, RoundingAmount: o.RoundingAmount,
		VoidReason: o.VoidReason, VoidedByStaffId: idPtr(o.VoidedBy), VoidApprovedBy: idPtr(o.VoidApprovedBy),
		Lines: []apigen.PushOrderLine{}, Payments: []apigen.PushPayment{},
	}
	if o.QueueNo != nil {
		n := int(*o.QueueNo)
		out.QueueNo = &n
	}
	for i := range lines {
		l := &lines[i]
		mods := []apigen.PushModifier{}
		if err := json.Unmarshal(l.Modifiers, &mods); err != nil {
			return out, fmt.Errorf("sync: modifiers of line %s: %w", l.ID, err)
		}
		if mods == nil {
			mods = []apigen.PushModifier{}
		}
		out.Lines = append(out.Lines, apigen.PushOrderLine{
			Id: l.ID, Position: int(l.Position), ItemId: l.ItemID, VariantId: l.VariantID, ItemName: l.ItemName,
			VariantName: l.VariantName, CategoryName: l.CategoryName, UnitPrice: l.UnitPrice, Qty: l.Quantity, Note: l.Note,
			Taxable: l.Taxable, ServiceApplies: l.ServiceApplies, DiscountKind: discountKind(l.DiscountKind),
			DiscountValue: l.DiscountValue, DiscountApprovedBy: idPtr(l.DiscountApprovedBy), DiscountName: &l.DiscountName,
			Gross: l.Gross, LineDiscount: l.LineDiscount, OrderDiscount: l.OrderDiscount, Net: l.LineNet, Modifiers: mods,
		})
	}
	for _, p := range pays {
		out.Payments = append(out.Payments, apigen.PushPayment{
			Id: p.ID, ShiftId: p.ShiftID, Method: apigen.PaymentMethodCode(p.MethodCode), Amount: p.Amount, Tendered: p.Tendered,
			Change: p.Change, Reference: p.Reference, StaffId: p.StaffID, OccurredAtMillis: p.OccurredAt.UnixMilli(),
		})
	}
	return out, nil
}

func unixMillis(t *time.Time) *int64 {
	if t == nil {
		return nil
	}
	ms := t.UnixMilli()
	return &ms
}

func discountKind(k *string) *apigen.PushDiscountKind {
	if k == nil {
		return nil
	}
	v := apigen.PushDiscountKind(*k)
	return &v
}

func idPtr(n uuid.NullUUID) *uuid.UUID {
	if !n.Valid {
		return nil
	}
	return &n.UUID
}
