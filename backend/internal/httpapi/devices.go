package httpapi

import (
	"context"
	"errors"
	"net/http"
	"strings"
	"time"

	"github.com/middleearthdev/tapumi-pos/internal/apigen"
	"github.com/middleearthdev/tapumi-pos/internal/catalog"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
	"github.com/middleearthdev/tapumi-pos/internal/core/httpx"
	"github.com/middleearthdev/tapumi-pos/internal/core/problem"
	"github.com/middleearthdev/tapumi-pos/internal/core/ratelimit"
	"github.com/middleearthdev/tapumi-pos/internal/device"
	possync "github.com/middleearthdev/tapumi-pos/internal/sync"
)

var pairingRule = ratelimit.Rule{Scope: "device_pairing_ip", Limit: 10, Window: 10 * time.Minute}

// syncRule bounds a runaway tablet; push and pull share it (docs/AUTH.md → Rate limit).
var syncRule = ratelimit.Rule{Scope: "device_sync", Limit: 120, Window: time.Minute}

// limitSync lets the device through when Redis is down: losing the limit is better than holding back sales.
func (s *Server) limitSync(ctx context.Context, d device.Device) error {
	res, err := s.d.Limiter.Allow(ctx, syncRule, d.ID.String())
	if err != nil {
		s.d.Log.WarnContext(ctx, "sync rate limit skipped", "device_id", d.ID, "err", err)
		return nil
	}
	if !res.Allowed {
		return problem.RateLimited(res.RetryAfter)
	}
	return nil
}

// CodePairingNotFound covers wrong, used, cancelled and expired codes alike.
const CodePairingNotFound = "pairing_not_found"

func deviceOut(d dbq.Device) apigen.OutletDevice {
	return apigen.OutletDevice{
		Id: d.ID, Name: d.Name, DeviceCode: d.DeviceCode, AppVersion: d.AppVersion,
		LastSeenAt: d.LastSeenAt, LastSyncAt: d.LastSyncAt, RevokedAt: d.RevokedAt, CreatedAt: d.CreatedAt,
	}
}

// ListOutletDevices returns an outlet's devices.
func (s *Server) ListOutletDevices(ctx context.Context, req apigen.ListOutletDevicesRequestObject) (apigen.ListOutletDevicesResponseObject, error) {
	ds, err := s.d.DeviceSvc.List(ctx, req.OutletId)
	if err != nil {
		return nil, mapErr(err)
	}
	items := make([]apigen.OutletDevice, len(ds))
	for i, d := range ds {
		items[i] = deviceOut(d)
	}
	return apigen.ListOutletDevices200JSONResponse{Items: items}, nil
}

// RevokeDevice revokes a device.
func (s *Server) RevokeDevice(ctx context.Context, req apigen.RevokeDeviceRequestObject) (apigen.RevokeDeviceResponseObject, error) {
	if err := s.d.DeviceSvc.Revoke(ctx, req.OutletId, req.DeviceId); err != nil {
		return nil, mapErr(err)
	}
	return apigen.RevokeDevice204Response{}, nil
}

// CreateDevicePairing starts a pairing.
func (s *Server) CreateDevicePairing(ctx context.Context, req apigen.CreateDevicePairingRequestObject) (apigen.CreateDevicePairingResponseObject, error) {
	if req.Body == nil {
		return nil, errNoBody
	}
	name := trimName(req.Body.Name)
	if name == "" || len([]rune(name)) > 50 {
		return nil, problem.New(http.StatusBadRequest, problem.CodeValidation, "name: Nama perangkat 1–50 karakter.")
	}
	p, err := s.d.Pairer.Start(ctx, req.OutletId, name)
	if err != nil {
		return nil, mapErr(err)
	}
	return apigen.CreateDevicePairing201JSONResponse{PairingId: p.ID, Code: p.Code, QrPayload: device.QRPrefix + p.Code, ExpiresAt: p.ExpiresAt}, nil
}

// GetDevicePairing reports a pairing's status.
func (s *Server) GetDevicePairing(ctx context.Context, req apigen.GetDevicePairingRequestObject) (apigen.GetDevicePairingResponseObject, error) {
	status, d, err := s.d.Pairer.Status(ctx, req.OutletId, req.PairingId)
	if err != nil {
		return nil, mapErr(err)
	}
	out := apigen.GetDevicePairing200JSONResponse{Status: apigen.DevicePairingStatusStatus(status)}
	if d != nil {
		dv := deviceOut(*d)
		out.Device = &dv
	}
	return out, nil
}

// CancelDevicePairing cancels a pending pairing.
func (s *Server) CancelDevicePairing(ctx context.Context, req apigen.CancelDevicePairingRequestObject) (apigen.CancelDevicePairingResponseObject, error) {
	if err := s.d.Pairer.Cancel(ctx, req.OutletId, req.PairingId); err != nil {
		return nil, mapErr(err)
	}
	return apigen.CancelDevicePairing204Response{}, nil
}

// ClaimDevicePairing pairs a device; public and rate limited per IP.
func (s *Server) ClaimDevicePairing(ctx context.Context, req apigen.ClaimDevicePairingRequestObject) (apigen.ClaimDevicePairingResponseObject, error) {
	if req.Body == nil {
		return nil, errNoBody
	}
	res, err := s.d.Limiter.Allow(ctx, pairingRule, httpx.ClientIPFrom(ctx))
	if err != nil {
		return nil, err
	}
	if !res.Allowed {
		return nil, problem.RateLimited(res.RetryAfter)
	}
	c, err := s.d.Pairer.Claim(ctx, req.Body.Code)
	switch {
	case errors.Is(err, device.ErrPairingNotFound):
		return nil, problem.New(http.StatusNotFound, CodePairingNotFound, "Kode tidak ditemukan atau sudah kedaluwarsa. Buat kode baru di backoffice.")
	case errors.Is(err, device.ErrNoDeviceCode):
		return nil, problem.Conflict("device_codes_exhausted", "Outlet ini sudah memakai semua kode perangkat.")
	case err != nil:
		return nil, err
	}
	return apigen.ClaimDevicePairing201JSONResponse{
		DeviceToken: c.Token,
		Device:      apigen.Device{Id: c.Device.ID, Name: c.Device.Name, DeviceCode: c.Device.DeviceCode},
		Outlet:      outletSettings(c.Outlet),
	}, nil
}

// PullChanges returns master data changed after the cursor.
func (s *Server) PullChanges(ctx context.Context, req apigen.PullChangesRequestObject) (apigen.PullChangesResponseObject, error) {
	d, ok := device.From(ctx)
	if !ok {
		return nil, problem.Unauthorized()
	}
	if err := s.limitSync(ctx, d); err != nil {
		return nil, err
	}
	var cursor int64
	if req.Params.Cursor != nil {
		cursor = *req.Params.Cursor
	}
	if cursor < 0 {
		return nil, problem.BadRequest("cursor tidak valid.")
	}
	p, err := s.d.Sync.Pull(ctx, d, cursor)
	if err != nil {
		return nil, err
	}
	out := apigen.PullChanges200JSONResponse{
		NextCursor: p.NextCursor, HasMore: p.HasMore,
		Categories: []apigen.PullCategory{}, Items: []apigen.PullItem{}, ModifierGroups: []apigen.PullModifierGroup{}, Staff: []apigen.PullStaff{},
		DiscountPresets: []apigen.PullDiscountPreset{},
	}
	if p.Outlet != nil {
		o := outletSettings(*p.Outlet)
		out.Outlet = &o
	}
	for _, c := range p.Categories {
		out.Categories = append(out.Categories, apigen.PullCategory{Id: c.ID, Name: c.Name, Position: c.Position, Deleted: c.Deleted})
	}
	for _, it := range p.Items {
		out.Items = append(out.Items, pullItem(it))
	}
	for _, g := range p.Groups {
		x := groupOut(g)
		out.ModifierGroups = append(out.ModifierGroups, apigen.PullModifierGroup{
			Id: x.Id, Name: x.Name, MinSelect: x.MinSelect, MaxSelect: x.MaxSelect, Position: x.Position, Modifiers: x.Modifiers, Deleted: g.Deleted,
		})
	}
	for _, x := range p.Presets {
		out.DiscountPresets = append(out.DiscountPresets, apigen.PullDiscountPreset{
			Id: x.ID, Name: x.Name, Kind: apigen.PushDiscountKind(x.Kind), Value: x.Value, Scope: apigen.DiscountScope(x.Scope),
			Position: x.Position, Deleted: x.Deleted,
		})
	}
	for _, m := range p.Staff {
		out.Staff = append(out.Staff, apigen.PullStaff{
			Id: m.ID, Name: m.Name, Role: apigen.StaffRole(m.Role), PinHash: m.PinHash, ActivationPending: m.ActivationPending, Deleted: m.Deleted,
		})
	}
	return out, nil
}

func pullItem(it catalog.Item) apigen.PullItem {
	x := itemOut(it)
	return apigen.PullItem{
		Id: x.Id, CategoryId: x.CategoryId, Name: x.Name, Description: x.Description, Sku: x.Sku, Barcode: x.Barcode,
		Taxable: x.Taxable, ServiceApplies: x.ServiceApplies, Position: x.Position, Available: x.Available,
		Variants: x.Variants, ModifierGroupIds: x.ModifierGroupIds, Deleted: it.Deleted,
	}
}

// PushChanges stores outbox items from the device; per-item outcomes, never a whole-batch failure for one bad item.
func (s *Server) PushChanges(ctx context.Context, req apigen.PushChangesRequestObject) (apigen.PushChangesResponseObject, error) {
	d, ok := device.From(ctx)
	if !ok {
		return nil, problem.Unauthorized()
	}
	if err := s.limitSync(ctx, d); err != nil {
		return nil, err
	}
	if req.Body == nil || len(req.Body.Items) == 0 || len(req.Body.Items) > maxPushItems {
		return nil, problem.BadRequest("items harus berisi 1 sampai 100 transaksi.")
	}
	results, err := s.d.Pusher.Push(ctx, d, req.Body.Items)
	if err != nil {
		return nil, err
	}
	return apigen.PushChanges200JSONResponse{Results: results, ServerTime: s.d.Pusher.Clock.Now()}, nil
}

const maxPushItems = 100

// FindDeviceSale returns a paid sale of the outlet, so a tablet can refund what another one sold.
func (s *Server) FindDeviceSale(ctx context.Context, req apigen.FindDeviceSaleRequestObject) (apigen.FindDeviceSaleResponseObject, error) {
	d, ok := device.From(ctx)
	if !ok {
		return nil, problem.Unauthorized()
	}
	no := strings.TrimSpace(req.Params.ReceiptNo)
	if no == "" || len(no) > 20 {
		return nil, problem.BadRequest("receiptNo tidak valid.")
	}
	sale, err := s.d.Sync.FindSale(ctx, d, no)
	if errors.Is(err, possync.ErrSaleNotFound) {
		return nil, problem.NotFound()
	}
	if err != nil {
		return nil, err
	}
	return apigen.FindDeviceSale200JSONResponse(sale), nil
}
