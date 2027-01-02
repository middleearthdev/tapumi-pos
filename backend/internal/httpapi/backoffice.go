package httpapi

import (
	"context"
	"errors"
	"net/http"

	"github.com/middleearthdev/tapumi-pos/internal/apigen"
	"github.com/middleearthdev/tapumi-pos/internal/auth"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
	"github.com/middleearthdev/tapumi-pos/internal/core/problem"
	"github.com/middleearthdev/tapumi-pos/internal/tenant"
)

// GetOwnerSession returns the signed-in owner and merchant.
func (s *Server) GetOwnerSession(ctx context.Context, _ apigen.GetOwnerSessionRequestObject) (apigen.GetOwnerSessionResponseObject, error) {
	o, ok := auth.OwnerFrom(ctx)
	if !ok {
		return nil, problem.Unauthorized()
	}
	var out apigen.OwnerSession
	out.Owner.Id, out.Owner.Name, out.Owner.Email = o.StaffID, o.Name, o.Email
	out.Merchant.Id, out.Merchant.Name = o.MerchantID, o.MerchantName
	return apigen.GetOwnerSession200JSONResponse(out), nil
}

// LogoutOwner revokes the session and clears the cookie.
func (s *Server) LogoutOwner(ctx context.Context, _ apigen.LogoutOwnerRequestObject) (apigen.LogoutOwnerResponseObject, error) {
	o, ok := auth.OwnerFrom(ctx)
	if !ok {
		return nil, problem.Unauthorized()
	}
	if err := s.d.Auth.Logout(ctx, o.SessionID); err != nil {
		return nil, err
	}
	cookie := auth.SessionCookie("", -1, s.d.CookieSecure).String()
	return apigen.LogoutOwner204Response{Headers: apigen.LogoutOwner204ResponseHeaders{SetCookie: &cookie}}, nil
}

// ListOutlets returns every outlet of the session merchant.
func (s *Server) ListOutlets(ctx context.Context, _ apigen.ListOutletsRequestObject) (apigen.ListOutletsResponseObject, error) {
	rows, err := s.d.Tenants.Outlets(ctx)
	if err != nil {
		return nil, err
	}
	items := make([]apigen.OutletSettings, 0, len(rows))
	for _, o := range rows {
		items = append(items, outletSettings(o))
	}
	return apigen.ListOutlets200JSONResponse{Items: items}, nil
}

// GetOutletSettings returns one outlet; another merchant's outlet is 404 through RLS.
func (s *Server) GetOutletSettings(ctx context.Context, req apigen.GetOutletSettingsRequestObject) (apigen.GetOutletSettingsResponseObject, error) {
	o, err := s.d.Tenants.Outlet(ctx, req.OutletId)
	if errors.Is(err, tenant.ErrNotFound) {
		return nil, problem.NotFound()
	}
	if err != nil {
		return nil, err
	}
	return apigen.GetOutletSettings200JSONResponse(outletSettings(o)), nil
}

// UpdateOutletSettings validates and saves the editable settings.
func (s *Server) UpdateOutletSettings(ctx context.Context, req apigen.UpdateOutletSettingsRequestObject) (apigen.UpdateOutletSettingsResponseObject, error) {
	if req.Body == nil {
		return nil, problem.BadRequest("Body wajib diisi.")
	}
	b := req.Body
	o, err := s.d.Tenants.UpdateSettings(ctx, req.OutletId, tenant.Settings{
		Name: b.Name, Address: b.Address, Timezone: string(b.Timezone), BusinessDayStartsAt: b.BusinessDayStartsAt,
		TaxRateBp: b.TaxRateBp, TaxLabel: b.TaxLabel, TaxInclusive: b.TaxInclusive,
		ServiceRateBp: b.ServiceRateBp, ServiceTaxable: b.ServiceTaxable,
		CashRoundingUnit: int(b.CashRoundingUnit), CashRoundingMode: string(b.CashRoundingMode),
		ManualDiscountLimitBp: b.ManualDiscountLimitBp,
		ReceiptHeader:         b.ReceiptHeader, ReceiptFooter: b.ReceiptFooter, TaxNumber: b.TaxNumber,
		CounterPreset: string(b.CounterPreset), OrderTypes: strs(b.OrderTypes), OrderName: string(b.OrderName),
		PaymentMethods: strs(b.PaymentMethods), CashOutLimit: b.CashOutLimit, BlindClose: b.BlindClose,
		IdleLockMinutes: b.IdleLockMinutes, PinPerTransaction: b.PinPerTransaction,
		ReceiptItemLayout: (*string)(b.ReceiptItemLayout),
	})
	var ve *tenant.ValidationError
	switch {
	case errors.As(err, &ve):
		return nil, problem.New(http.StatusBadRequest, problem.CodeValidation, ve.Detail())
	case errors.Is(err, tenant.ErrNotFound):
		return nil, problem.NotFound()
	case err != nil:
		return nil, err
	}
	return apigen.UpdateOutletSettings200JSONResponse(outletSettings(o)), nil
}

func outletSettings(o dbq.Outlet) apigen.OutletSettings {
	itemLayout := apigen.ReceiptItemLayout(o.ReceiptItemLayout)
	return apigen.OutletSettings{
		Id: o.ID, Name: o.Name, Address: o.Address, Edition: apigen.Edition(o.Edition),
		Timezone: apigen.OutletTimezone(o.Timezone), BusinessDayStartsAt: tenant.FormatClock(o.BusinessDayStartsAt),
		TaxRateBp: int(o.TaxRateBp), TaxLabel: o.TaxLabel, TaxInclusive: o.TaxInclusive,
		ServiceRateBp: int(o.ServiceRateBp), ServiceTaxable: o.ServiceTaxable,
		CashRoundingUnit: apigen.CashRoundingUnit(o.CashRoundingUnit), CashRoundingMode: apigen.CashRoundingMode(o.CashRoundingMode),
		ManualDiscountLimitBp: int(o.ManualDiscountLimitBp),
		ReceiptHeader:         o.ReceiptHeader, ReceiptFooter: o.ReceiptFooter, TaxNumber: o.TaxNumber,
		CounterPreset: apigen.CounterPreset(o.CounterPreset), OrderTypes: enums[apigen.OrderType](o.OrderTypes),
		OrderName: apigen.OrderNameMode(o.OrderName), PaymentMethods: enums[apigen.PaymentMethodCode](o.PaymentMethods),
		CashOutLimit: o.CashOutLimit, BlindClose: o.BlindClose, IdleLockMinutes: int(o.IdleLockMinutes),
		PinPerTransaction: &o.PinPerTransaction, QrisImageHash: &o.QrisImageHash, LogoImageHash: &o.LogoImageHash,
		ReceiptItemLayout: &itemLayout,
	}
}

func strs[T ~string](in []T) []string {
	out := make([]string, len(in))
	for i, v := range in {
		out[i] = string(v)
	}
	return out
}

func enums[T ~string](in []string) []T {
	out := make([]T, len(in))
	for i, v := range in {
		out[i] = T(v)
	}
	return out
}
