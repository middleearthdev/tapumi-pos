package httpapi

import (
	"context"
	"errors"
	"net/http"
	"time"

	"github.com/google/uuid"
	openapi_types "github.com/oapi-codegen/runtime/types"

	"github.com/middleearthdev/tapumi-pos/internal/apigen"
	"github.com/middleearthdev/tapumi-pos/internal/auth"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
	"github.com/middleearthdev/tapumi-pos/internal/core/problem"
	"github.com/middleearthdev/tapumi-pos/internal/core/validate"
	"github.com/middleearthdev/tapumi-pos/internal/platform"
)

func adminID(ctx context.Context) uuid.UUID {
	a, _ := auth.AdminFrom(ctx)
	return a.ID
}

func platformProblem(err error) error {
	var ve *validate.Error
	switch {
	case errors.As(err, &ve):
		return problem.New(http.StatusBadRequest, problem.CodeValidation, ve.Detail())
	case errors.Is(err, platform.ErrNotFound):
		return problem.NotFound()
	case errors.Is(err, platform.ErrOwnerEmailTaken):
		return problem.Conflict("owner_email_taken", "Email ini sudah menjadi owner merchant lain.")
	case errors.Is(err, platform.ErrAdminExists):
		return problem.Conflict("admin_exists", "Email ini sudah terdaftar sebagai admin.")
	case errors.Is(err, platform.ErrOwnAccount):
		return problem.Conflict("own_account", "Kamu tidak bisa menonaktifkan akunmu sendiri.")
	}
	return err
}

// GetAdminSession returns the signed-in platform admin.
func (s *Server) GetAdminSession(ctx context.Context, _ apigen.GetAdminSessionRequestObject) (apigen.GetAdminSessionResponseObject, error) {
	a, ok := auth.AdminFrom(ctx)
	if !ok {
		return nil, problem.Unauthorized()
	}
	return apigen.GetAdminSession200JSONResponse{Id: a.ID, Name: a.Name, Email: a.Email, BackofficeUrl: s.d.BackofficeURL}, nil
}

// LogoutAdmin revokes the session and clears the cookie.
func (s *Server) LogoutAdmin(ctx context.Context, _ apigen.LogoutAdminRequestObject) (apigen.LogoutAdminResponseObject, error) {
	a, ok := auth.AdminFrom(ctx)
	if !ok {
		return nil, problem.Unauthorized()
	}
	if err := s.d.AdminAuth.Logout(ctx, a.SessionID); err != nil {
		return nil, err
	}
	cookie := auth.AdminSessionCookie("", -1, s.d.CookieSecure).String()
	return apigen.LogoutAdmin204Response{Headers: apigen.LogoutAdmin204ResponseHeaders{SetCookie: &cookie}}, nil
}

// AdminListMerchants lists every merchant.
func (s *Server) AdminListMerchants(ctx context.Context, _ apigen.AdminListMerchantsRequestObject) (apigen.AdminListMerchantsResponseObject, error) {
	rows, err := s.d.Platform.Merchants(ctx)
	if err != nil {
		return nil, err
	}
	items := make([]apigen.AdminMerchantSummary, len(rows))
	for i, r := range rows {
		items[i] = apigen.AdminMerchantSummary{
			Id: r.ID, Name: r.Name, Active: r.DisabledAt == nil, OwnerName: r.OwnerName, OwnerEmail: r.OwnerEmail,
			Outlets: int(r.Outlets), Devices: int(r.Devices), DeviceIssues: int(r.DeviceIssues), CreatedAt: r.CreatedAt,
		}
	}
	return apigen.AdminListMerchants200JSONResponse{Items: items}, nil
}

// AdminCreateMerchant onboards a merchant.
func (s *Server) AdminCreateMerchant(ctx context.Context, req apigen.AdminCreateMerchantRequestObject) (apigen.AdminCreateMerchantResponseObject, error) {
	b := req.Body
	m, err := s.d.Platform.CreateMerchant(ctx, adminID(ctx), platform.NewMerchant{
		Name: b.Name, OwnerName: b.OwnerName, OwnerEmail: b.OwnerEmail, OwnerPhone: b.OwnerPhone, OutletName: b.OutletName, Timezone: string(b.Timezone),
	})
	if err != nil {
		return nil, platformProblem(err)
	}
	return apigen.AdminCreateMerchant201JSONResponse(s.adminMerchant(m)), nil
}

// AdminGetMerchant returns one merchant.
func (s *Server) AdminGetMerchant(ctx context.Context, req apigen.AdminGetMerchantRequestObject) (apigen.AdminGetMerchantResponseObject, error) {
	m, err := s.d.Platform.Merchant(ctx, req.MerchantId)
	if err != nil {
		return nil, platformProblem(err)
	}
	return apigen.AdminGetMerchant200JSONResponse(s.adminMerchant(m)), nil
}

// AdminUpdateMerchant renames, deactivates or reactivates a merchant.
func (s *Server) AdminUpdateMerchant(ctx context.Context, req apigen.AdminUpdateMerchantRequestObject) (apigen.AdminUpdateMerchantResponseObject, error) {
	m, err := s.d.Platform.UpdateMerchant(ctx, adminID(ctx), req.MerchantId, req.Body.Name, req.Body.Active, deref(req.Body.Reason))
	if err != nil {
		return nil, platformProblem(err)
	}
	return apigen.AdminUpdateMerchant200JSONResponse(s.adminMerchant(m)), nil
}

// AdminUpdateOwner changes the owner's name or email.
func (s *Server) AdminUpdateOwner(ctx context.Context, req apigen.AdminUpdateOwnerRequestObject) (apigen.AdminUpdateOwnerResponseObject, error) {
	m, err := s.d.Platform.UpdateOwner(ctx, adminID(ctx), req.MerchantId, req.Body.Name, req.Body.Email, req.Body.Phone, deref(req.Body.Reason))
	if err != nil {
		return nil, platformProblem(err)
	}
	return apigen.AdminUpdateOwner200JSONResponse(s.adminMerchant(m)), nil
}

// AdminCreateOutlet adds an outlet.
func (s *Server) AdminCreateOutlet(ctx context.Context, req apigen.AdminCreateOutletRequestObject) (apigen.AdminCreateOutletResponseObject, error) {
	m, err := s.d.Platform.CreateOutlet(ctx, adminID(ctx), req.MerchantId, req.Body.Name, string(req.Body.Timezone))
	if err != nil {
		return nil, platformProblem(err)
	}
	return apigen.AdminCreateOutlet201JSONResponse(s.adminMerchant(m)), nil
}

// AdminListDevices lists every device.
func (s *Server) AdminListDevices(ctx context.Context, _ apigen.AdminListDevicesRequestObject) (apigen.AdminListDevicesResponseObject, error) {
	rows, err := s.d.Platform.Devices(ctx)
	if err != nil {
		return nil, err
	}
	return apigen.AdminListDevices200JSONResponse{Items: adminDevices(rows)}, nil
}

// AdminListAudit returns one page of admin changes.
func (s *Server) AdminListAudit(ctx context.Context, req apigen.AdminListAuditRequestObject) (apigen.AdminListAuditResponseObject, error) {
	f := dbq.ListAdminAuditParams{Before: optID(req.Params.Cursor), MerchantID: optID(req.Params.MerchantId), AdminID: optID(req.Params.AdminId)}
	if k := req.Params.Kind; k != nil {
		kind := string(*k)
		f.Kind = &kind
	}
	rows, more, err := s.d.Platform.Audit(ctx, f)
	if err != nil {
		return nil, err
	}
	out := apigen.AdminAuditList{Items: auditEntries(rows)}
	if more {
		out.NextCursor = &rows[len(rows)-1].ID
	}
	return apigen.AdminListAudit200JSONResponse(out), nil
}

// AdminListAdmins lists the platform admins.
func (s *Server) AdminListAdmins(ctx context.Context, _ apigen.AdminListAdminsRequestObject) (apigen.AdminListAdminsResponseObject, error) {
	l, err := s.adminUsers(ctx)
	return apigen.AdminListAdmins200JSONResponse(l), err
}

// AdminCreateAdmin adds a platform admin.
func (s *Server) AdminCreateAdmin(ctx context.Context, req apigen.AdminCreateAdminRequestObject) (apigen.AdminCreateAdminResponseObject, error) {
	if err := s.d.Platform.AddAdmin(ctx, adminID(ctx), req.Body.Name, req.Body.Email); err != nil {
		return nil, platformProblem(err)
	}
	l, err := s.adminUsers(ctx)
	return apigen.AdminCreateAdmin201JSONResponse(l), err
}

// AdminSetAdminActive deactivates or reactivates a platform admin.
func (s *Server) AdminSetAdminActive(ctx context.Context, req apigen.AdminSetAdminActiveRequestObject) (apigen.AdminSetAdminActiveResponseObject, error) {
	if err := s.d.Platform.SetAdminActive(ctx, adminID(ctx), req.AdminId, req.Body.Active); err != nil {
		return nil, platformProblem(err)
	}
	l, err := s.adminUsers(ctx)
	return apigen.AdminSetAdminActive200JSONResponse(l), err
}

func (s *Server) adminUsers(ctx context.Context) (apigen.AdminUserList, error) {
	rows, err := s.d.Platform.Admins(ctx)
	if err != nil {
		return apigen.AdminUserList{}, err
	}
	out := apigen.AdminUserList{Items: make([]apigen.AdminUser, len(rows))}
	for i, r := range rows {
		out.Items[i] = apigen.AdminUser{Id: r.ID, Name: r.Name, Email: r.Email, Active: r.Active}
	}
	return out, nil
}

func (s *Server) adminMerchant(m platform.Merchant) apigen.AdminMerchant {
	out := apigen.AdminMerchant{
		Id: m.Row.ID, Name: m.Row.Name, Active: m.Row.DisabledAt == nil, CreatedAt: m.Row.CreatedAt,
		Outlets: make([]apigen.AdminOutlet, len(m.Outlets)), Devices: adminDevices(m.Devices),
	}
	out.Owner.Name, out.Owner.Phone, out.Owner.SignedIn = m.Owner.Name, m.Row.OwnerPhone, m.Owner.GoogleSub != nil
	if m.Owner.Email != nil {
		out.Owner.Email = *m.Owner.Email
	}
	for i, o := range m.Outlets {
		out.Outlets[i] = s.adminOutlet(o)
	}
	return out
}

func adminDevices(rows []dbq.AdminListDevicesRow) []apigen.AdminDevice {
	out := make([]apigen.AdminDevice, len(rows))
	for i, r := range rows {
		out[i] = apigen.AdminDevice{
			Id: r.ID, Name: r.Name, DeviceCode: r.DeviceCode, MerchantId: r.MerchantID, MerchantName: r.MerchantName,
			OutletId: r.OutletID, OutletName: r.OutletName, AppVersion: r.AppVersion, LastSyncAt: r.LastSyncAt,
			Revoked: r.RevokedAt != nil, Stale: r.Stale, Rejected: int(r.Rejected),
		}
	}
	return out
}

func (s *Server) adminOutlet(o dbq.AdminListOutletsRow) apigen.AdminOutlet {
	complete, stuck := s.d.Platform.Onboarding(o)
	return apigen.AdminOutlet{
		Id: o.ID, Name: o.Name, Edition: apigen.Edition(o.Edition), Timezone: apigen.OutletTimezone(o.Timezone), CreatedAt: o.CreatedAt,
		Onboarding: apigen.AdminOnboarding{
			OwnerSignedIn: o.OwnerSignedIn, MenuFilled: o.MenuFilled, DevicePaired: o.DevicePaired, PinReady: o.PinReady,
			FirstSale: o.LastSaleDate.Valid, Complete: complete, Stuck: stuck,
		},
	}
}

// AdminListOnboarding returns the setup checklist per outlet.
func (s *Server) AdminListOnboarding(ctx context.Context, _ apigen.AdminListOnboardingRequestObject) (apigen.AdminListOnboardingResponseObject, error) {
	rows, err := s.d.Platform.ActiveOutlets(ctx)
	if err != nil {
		return nil, err
	}
	items := make([]apigen.AdminOnboardingEntry, len(rows))
	for i, o := range rows {
		items[i] = apigen.AdminOnboardingEntry{MerchantId: o.MerchantID, MerchantName: o.MerchantName, Outlet: s.adminOutlet(o)}
	}
	return apigen.AdminListOnboarding200JSONResponse{Items: items}, nil
}

// AdminDashboard returns what needs attention.
func (s *Server) AdminDashboard(ctx context.Context, _ apigen.AdminDashboardRequestObject) (apigen.AdminDashboardResponseObject, error) {
	d, err := s.d.Platform.Dashboard(ctx)
	if err != nil {
		return nil, err
	}
	redisCtx, cancel := context.WithTimeout(ctx, 2*time.Second)
	defer cancel()
	out := apigen.AdminDashboard{
		Merchants: d.Merchants, Outlets: d.Outlets, Devices: d.Devices, Onboarding: d.Onboarding,
		Attention: make([]apigen.AdminAttention, len(d.Attention)),
		// the counts above already came from Postgres
		Health:   []apigen.AdminHealth{{Name: "database", Ok: true}, {Name: "redis", Ok: s.d.Redis.Ping(redisCtx) == nil}, {Name: "worker", Ok: d.WorkerOK}},
		Activity: auditEntries(d.Activity),
	}
	for i, a := range d.Attention {
		e := apigen.AdminAttention{Kind: apigen.AdminAttentionKind(a.Kind), MerchantId: a.MerchantID, MerchantName: a.MerchantName, OutletName: a.OutletName, LastSyncAt: a.LastSyncAt}
		if a.DeviceName != "" {
			e.DeviceName = &a.DeviceName
		}
		if a.Count > 0 {
			e.Count = &a.Count
		}
		if a.LastSaleDate != nil {
			e.LastSaleDate = &openapi_types.Date{Time: *a.LastSaleDate}
		}
		out.Attention[i] = e
	}
	return apigen.AdminDashboard200JSONResponse(out), nil
}

func auditEntries(rows []dbq.ListAdminAuditRow) []apigen.AdminAuditEntry {
	out := make([]apigen.AdminAuditEntry, len(rows))
	for i, r := range rows {
		e := apigen.AdminAuditEntry{
			Id: r.ID, Action: r.Action, AdminName: deref(r.AdminName), TargetAdminName: r.TargetAdminName,
			Detail: r.Detail, Reason: r.Reason, CreatedAt: r.CreatedAt, MerchantName: r.MerchantName,
		}
		if r.MerchantID.Valid {
			e.MerchantId = &r.MerchantID.UUID
		}
		out[i] = e
	}
	return out
}

func deref(v *string) string {
	if v == nil {
		return ""
	}
	return *v
}

func optID(id *uuid.UUID) uuid.NullUUID {
	if id == nil {
		return uuid.NullUUID{}
	}
	return uuid.NullUUID{UUID: *id, Valid: true}
}
