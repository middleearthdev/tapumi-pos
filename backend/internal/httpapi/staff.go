package httpapi

import (
	"context"
	"errors"
	"net/http"
	"time"

	"github.com/middleearthdev/tapumi-pos/internal/apigen"
	"github.com/middleearthdev/tapumi-pos/internal/core/pin"
	"github.com/middleearthdev/tapumi-pos/internal/core/problem"
	"github.com/middleearthdev/tapumi-pos/internal/core/ratelimit"
	"github.com/middleearthdev/tapumi-pos/internal/device"
	"github.com/middleearthdev/tapumi-pos/internal/staff"
)

// Activation guesses per device: 8-digit codes stay out of reach at 5 tries per 10 minutes.
var activationRule = ratelimit.Rule{Scope: "staff_activation_device", Limit: 5, Window: 10 * time.Minute}

// CodeActivationInvalid never says whether the code was wrong, used or expired.
const CodeActivationInvalid = "activation_invalid"

func memberOut(m staff.Member) apigen.StaffMember {
	out := apigen.StaffMember{Id: m.ID, Name: m.Name, Role: apigen.StaffRole(m.Role), OutletIds: m.OutletIDs, Active: m.Active, PinStatus: apigen.PinStatus(m.PinStatus)}
	if m.Email != "" {
		out.Email = &m.Email
	}
	if m.Lockout != nil {
		out.LastPinLockout = &apigen.StaffPinLockout{OccurredAt: m.Lockout.At, DeviceName: m.Lockout.DeviceName}
	}
	return out
}

// ListStaff returns the merchant's staff.
func (s *Server) ListStaff(ctx context.Context, _ apigen.ListStaffRequestObject) (apigen.ListStaffResponseObject, error) {
	ms, err := s.d.Staff.List(ctx)
	if err != nil {
		return nil, err
	}
	items := make([]apigen.StaffMember, len(ms))
	for i, m := range ms {
		items[i] = memberOut(m)
	}
	return apigen.ListStaff200JSONResponse{Items: items}, nil
}

// CreateStaff adds a manager or cashier.
func (s *Server) CreateStaff(ctx context.Context, req apigen.CreateStaffRequestObject) (apigen.CreateStaffResponseObject, error) {
	if req.Body == nil {
		return nil, errNoBody
	}
	m, err := s.d.Staff.Create(ctx, staff.Input{Name: req.Body.Name, Role: string(req.Body.Role), OutletIDs: req.Body.OutletIds, Active: true})
	if err != nil {
		return nil, mapErr(err)
	}
	return apigen.CreateStaff201JSONResponse(memberOut(m)), nil
}

// UpdateStaff changes a member.
func (s *Server) UpdateStaff(ctx context.Context, req apigen.UpdateStaffRequestObject) (apigen.UpdateStaffResponseObject, error) {
	if req.Body == nil {
		return nil, errNoBody
	}
	b := req.Body
	m, err := s.d.Staff.Update(ctx, req.StaffId, staff.Input{Name: b.Name, Role: string(b.Role), OutletIDs: b.OutletIds, Active: b.Active})
	if err != nil {
		return nil, mapErr(err)
	}
	return apigen.UpdateStaff200JSONResponse(memberOut(m)), nil
}

// CreateStaffActivation issues a PIN activation code.
func (s *Server) CreateStaffActivation(ctx context.Context, req apigen.CreateStaffActivationRequestObject) (apigen.CreateStaffActivationResponseObject, error) {
	code, expires, err := s.d.Staff.IssueActivation(ctx, req.StaffId)
	if errors.Is(err, staff.ErrInactive) {
		return nil, problem.Conflict("staff_inactive", "Aktifkan staf ini dulu sebelum membuat kode PIN.")
	}
	if err != nil {
		return nil, mapErr(err)
	}
	return apigen.CreateStaffActivation201JSONResponse{Code: code, ExpiresAt: expires}, nil
}

// ActivateStaffPin sets a PIN from the cashier device.
func (s *Server) ActivateStaffPin(ctx context.Context, req apigen.ActivateStaffPinRequestObject) (apigen.ActivateStaffPinResponseObject, error) {
	d, ok := device.From(ctx)
	if !ok {
		return nil, problem.Unauthorized()
	}
	if req.Body == nil {
		return nil, errNoBody
	}
	res, err := s.d.Limiter.Allow(ctx, activationRule, d.ID.String())
	if err != nil {
		return nil, err
	}
	if !res.Allowed {
		return nil, problem.RateLimited(res.RetryAfter)
	}
	err = s.d.Staff.Activate(ctx, d.OutletID, req.StaffId, req.Body.ActivationCode, req.Body.NewPin)
	switch {
	case errors.Is(err, pin.ErrInvalid):
		return nil, problem.New(http.StatusBadRequest, problem.CodeValidation, "newPin: PIN 6 angka dan tidak boleh angka yang sama semua.")
	case errors.Is(err, staff.ErrActivationInvalid):
		return nil, problem.New(http.StatusNotFound, CodeActivationInvalid, "Kode aktivasi salah atau sudah tidak berlaku. Minta kode baru ke owner.")
	case err != nil:
		return nil, err
	}
	return apigen.ActivateStaffPin204Response{}, nil
}
