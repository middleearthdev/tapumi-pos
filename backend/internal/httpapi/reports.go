package httpapi

import (
	"context"

	"github.com/google/uuid"
	openapi_types "github.com/oapi-codegen/runtime/types"

	"github.com/middleearthdev/tapumi-pos/internal/apigen"
	"github.com/middleearthdev/tapumi-pos/internal/report"
)

// period validates the range and, when an outlet is named, that it belongs to the merchant.
func (s *Server) period(ctx context.Context, from, to openapi_types.Date, outlet *uuid.UUID) (report.Period, error) {
	p := report.Period{From: from.Time, To: to.Time, OutletID: outlet}
	if err := p.Validate(); err != nil {
		return p, mapErr(err)
	}
	if outlet != nil {
		if _, err := s.d.Tenants.Outlet(ctx, *outlet); err != nil {
			return p, mapErr(err)
		}
	}
	return p, nil
}

func totalsOut(t report.Totals) apigen.SalesTotals {
	return apigen.SalesTotals{
		Orders: t.Orders, Voids: t.Voids, Gross: t.Gross, Discounts: t.Discounts, Subtotal: t.Subtotal, Service: t.Service,
		Tax: t.Tax, Total: t.Total, Rounding: t.Rounding, Refunds: t.Refunds, RefundAmount: t.RefundAmount,
		Received: t.Received(), Average: t.Average(),
	}
}

func optStr(s string) *string {
	if s == "" {
		return nil
	}
	return &s
}

// GetSalesSummary returns totals of the period and the one before it.
func (s *Server) GetSalesSummary(ctx context.Context, req apigen.GetSalesSummaryRequestObject) (apigen.GetSalesSummaryResponseObject, error) {
	p, err := s.period(ctx, req.Params.From, req.Params.To, req.Params.OutletId)
	if err != nil {
		return nil, err
	}
	r, err := s.d.Reports.Summary(ctx, p)
	if err != nil {
		return nil, err
	}
	out := apigen.GetSalesSummary200JSONResponse{
		Current: totalsOut(r.Current), Previous: totalsOut(r.Previous),
		PreviousFrom: openapi_types.Date{Time: r.PreviousPeriod.From}, PreviousTo: openapi_types.Date{Time: r.PreviousPeriod.To},
		Days: make([]apigen.DaySales, len(r.Days)), SyncIssues: make([]apigen.DeviceSyncIssue, len(r.Issues)),
	}
	for i, d := range r.Days {
		out.Days[i] = apigen.DaySales{BusinessDate: openapi_types.Date{Time: d.Date}, Totals: totalsOut(d.Totals)}
	}
	for i, d := range r.Issues {
		out.SyncIssues[i] = apigen.DeviceSyncIssue{
			DeviceId: d.ID, DeviceName: d.Name, DeviceCode: d.DeviceCode, OutletName: d.OutletName, LastSyncAt: d.LastSyncAt,
			Stale: d.Stale, Rejected: int(d.Rejected),
		}
	}
	return out, nil
}

// GetItemSales returns sales per item and Varian.
func (s *Server) GetItemSales(ctx context.Context, req apigen.GetItemSalesRequestObject) (apigen.GetItemSalesResponseObject, error) {
	p, err := s.period(ctx, req.Params.From, req.Params.To, req.Params.OutletId)
	if err != nil {
		return nil, err
	}
	rows, err := s.d.Reports.Items(ctx, p)
	if err != nil {
		return nil, err
	}
	items := make([]apigen.ItemSales, len(rows))
	for i, r := range rows {
		items[i] = apigen.ItemSales{
			ItemId: r.ItemID, VariantId: r.VariantID, ItemName: r.ItemName, VariantName: r.VariantName,
			CategoryName: r.CategoryName, Quantity: r.Quantity, Gross: r.Gross, Net: r.Net,
		}
	}
	return apigen.GetItemSales200JSONResponse{Items: items}, nil
}

// GetPaymentTotals returns totals per method and the cash difference of the shifts.
func (s *Server) GetPaymentTotals(ctx context.Context, req apigen.GetPaymentTotalsRequestObject) (apigen.GetPaymentTotalsResponseObject, error) {
	p, err := s.period(ctx, req.Params.From, req.Params.To, req.Params.OutletId)
	if err != nil {
		return nil, err
	}
	rows, err := s.d.Reports.Payments(ctx, p)
	if err != nil {
		return nil, err
	}
	shifts, err := s.d.Reports.Shifts(ctx, p)
	if err != nil {
		return nil, err
	}
	out := apigen.GetPaymentTotals200JSONResponse{Items: make([]apigen.PaymentTotal, len(rows))}
	for i, r := range rows {
		out.Items[i] = apigen.PaymentTotal{
			Method: r.MethodCode, Payments: int(r.Payments), Amount: r.Amount, Refunds: int(r.Refunds), RefundAmount: r.RefundAmount,
		}
	}
	for _, sh := range shifts {
		if sh.Difference != nil {
			out.CashDifference += *sh.Difference + sh.Adjustment
		}
	}
	return out, nil
}

// GetShiftReport returns shifts with their cash count.
func (s *Server) GetShiftReport(ctx context.Context, req apigen.GetShiftReportRequestObject) (apigen.GetShiftReportResponseObject, error) {
	p, err := s.period(ctx, req.Params.From, req.Params.To, req.Params.OutletId)
	if err != nil {
		return nil, err
	}
	rows, err := s.d.Reports.Shifts(ctx, p)
	if err != nil {
		return nil, err
	}
	items := make([]apigen.ShiftRow, len(rows))
	for i, r := range rows {
		items[i] = apigen.ShiftRow{
			Id: r.ID, BusinessDate: openapi_types.Date{Time: r.BusinessDate.Time}, OutletName: r.OutletName, DeviceCode: r.DeviceCode,
			OpenedBy: r.OpenedByName, OpenedAt: r.OpenedAt, ClosedBy: optStr(r.ClosedByName), ClosedAt: r.ClosedAt,
			OpeningCash: r.OpeningCash, ExpectedCash: r.ExpectedCash, CountedCash: r.CountedCash, Difference: r.Difference,
			Note: r.CloseNote, Adjustment: r.Adjustment, AdjustmentNote: r.AdjustmentNote,
		}
	}
	return apigen.GetShiftReport200JSONResponse{Items: items}, nil
}

// GetVoidsRefunds returns voids and refunds, newest first.
func (s *Server) GetVoidsRefunds(ctx context.Context, req apigen.GetVoidsRefundsRequestObject) (apigen.GetVoidsRefundsResponseObject, error) {
	p, err := s.period(ctx, req.Params.From, req.Params.To, req.Params.OutletId)
	if err != nil {
		return nil, err
	}
	rows, err := s.d.Reports.Events(ctx, p)
	if err != nil {
		return nil, err
	}
	items := make([]apigen.VoidRefundRow, len(rows))
	for i, r := range rows {
		items[i] = apigen.VoidRefundRow{
			Id: r.ID, Kind: apigen.VoidRefundKind(r.Kind), BusinessDate: openapi_types.Date{Time: r.Date}, OccurredAt: r.OccurredAt,
			OutletName: r.Outlet, ReceiptNo: r.ReceiptNo, Amount: r.Amount, Method: optStr(r.Method), Reason: r.Reason,
			Staff: r.Staff, ApprovedBy: r.ApprovedBy,
		}
	}
	return apigen.GetVoidsRefunds200JSONResponse{Items: items}, nil
}

// GetHourlySales returns paid orders per local hour.
func (s *Server) GetHourlySales(ctx context.Context, req apigen.GetHourlySalesRequestObject) (apigen.GetHourlySalesResponseObject, error) {
	p, err := s.period(ctx, req.Params.From, req.Params.To, req.Params.OutletId)
	if err != nil {
		return nil, err
	}
	rows, err := s.d.Reports.Hours(ctx, p)
	if err != nil {
		return nil, err
	}
	items := make([]apigen.HourSales, len(rows))
	for i, r := range rows {
		items[i] = apigen.HourSales{Hour: int(r.Hour), Orders: int(r.Orders), Total: r.Total}
	}
	return apigen.GetHourlySales200JSONResponse{Items: items}, nil
}

// GetTaxReport returns the tax base and tax per month and outlet.
func (s *Server) GetTaxReport(ctx context.Context, req apigen.GetTaxReportRequestObject) (apigen.GetTaxReportResponseObject, error) {
	p, err := s.period(ctx, req.Params.From, req.Params.To, req.Params.OutletId)
	if err != nil {
		return nil, err
	}
	rows, err := s.d.Reports.Tax(ctx, p)
	if err != nil {
		return nil, err
	}
	items := make([]apigen.TaxMonth, len(rows))
	for i, r := range rows {
		items[i] = apigen.TaxMonth{
			Month: r.Month, OutletId: r.OutletID, OutletName: r.OutletName, TaxBase: r.TaxBase, Tax: r.Tax, RefundAmount: r.RefundAmount,
		}
	}
	return apigen.GetTaxReport200JSONResponse{Items: items}, nil
}
