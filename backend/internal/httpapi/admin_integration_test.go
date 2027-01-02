//go:build integration

package httpapi_test

import (
	"context"
	"net/http"
	"strings"
	"testing"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/middleearthdev/tapumi-pos/internal/apigen"
	"github.com/middleearthdev/tapumi-pos/internal/core/clock"
	"github.com/middleearthdev/tapumi-pos/internal/platform"
)

func login(t *testing.T, base, path, email string) *browser {
	t.Helper()
	b := newBrowser(t, base)
	if res := b.do(http.MethodPost, path, map[string]string{"email": email}); res.status != http.StatusNoContent {
		t.Fatalf("login %s = %d %s", email, res.status, res.body)
	}
	return b
}

func adminBrowser(t *testing.T, base string, pool *pgxpool.Pool, email string) *browser {
	t.Helper()
	svc := &platform.Service{Pool: pool, Clock: clock.Real{}}
	if err := svc.AddAdmin(context.Background(), uuid.Nil, "Admin", email); err != nil {
		t.Fatal(err)
	}
	return login(t, base, "/v1/admin/auth/dev-login", email)
}

func wantCode(t *testing.T, res reply, status int, code string) {
	t.Helper()
	if p := decode[apigen.Problem](t, res, status); p.Code != code {
		t.Fatalf("code = %q, want %q", p.Code, code)
	}
}

func TestAdminAndOwnerSessionsStaySeparate(t *testing.T) {
	srv, pool := newServer(t)
	f := seed(t, pool, "Kopi Senja", "K1")
	admin := adminBrowser(t, srv.URL, pool, "admin@tapumi.test")
	owner := login(t, srv.URL, "/v1/auth/dev-login", f.ownerEmail)

	for _, path := range []string{"/v1/admin/auth/session", "/v1/admin/merchants", "/v1/admin/devices", "/v1/admin/audit", "/v1/admin/admins"} {
		if res := owner.do(http.MethodGet, path, nil); res.status != http.StatusUnauthorized {
			t.Fatalf("owner on %s = %d", path, res.status)
		}
		if res := admin.do(http.MethodGet, path, nil); res.status != http.StatusOK {
			t.Fatalf("admin on %s = %d %s", path, res.status, res.body)
		}
	}
	if res := admin.do(http.MethodGet, "/v1/backoffice/outlets", nil); res.status != http.StatusUnauthorized {
		t.Fatalf("admin on the backoffice = %d", res.status)
	}
	if res := newBrowser(t, srv.URL).do(http.MethodPost, "/v1/admin/auth/dev-login", map[string]string{"email": f.ownerEmail}); res.status != http.StatusUnauthorized {
		t.Fatalf("owner email as admin = %d", res.status)
	}
	admin.header = false
	wantCode(t, admin.do(http.MethodPost, "/v1/admin/admins", map[string]string{"name": "X", "email": "x@tapumi.test"}), http.StatusForbidden, "client_header_required")
	admin.header = true
	if res := admin.do(http.MethodPost, "/v1/admin/auth/logout", nil); res.status != http.StatusNoContent {
		t.Fatalf("logout = %d", res.status)
	}
	if res := admin.do(http.MethodGet, "/v1/admin/merchants", nil); res.status != http.StatusUnauthorized {
		t.Fatalf("after logout = %d", res.status)
	}
}

func TestAdminOnboardsAMerchant(t *testing.T) {
	srv, pool := newServer(t)
	admin := adminBrowser(t, srv.URL, pool, "admin@tapumi.test")
	in := apigen.AdminMerchantInput{Name: " Roti Pagi ", OwnerName: "Dina", OwnerEmail: "Dina@Example.test", OwnerPhone: "0812-3456 7890", OutletName: "Roti Pagi Dago", Timezone: "Asia/Jakarta"}

	wantCode(t, admin.do(http.MethodPost, "/v1/admin/merchants", apigen.AdminMerchantInput{OwnerEmail: "x", Timezone: "UTC"}), http.StatusBadRequest, "validation_failed")
	m := decode[apigen.AdminMerchant](t, admin.do(http.MethodPost, "/v1/admin/merchants", in), http.StatusCreated)
	if m.Name != "Roti Pagi" || !m.Active || m.Owner.Email != "dina@example.test" || m.Owner.Phone != "+6281234567890" || m.Owner.SignedIn || len(m.Outlets) != 1 || m.Outlets[0].Edition != apigen.Counter {
		t.Fatalf("created = %+v", m)
	}
	wantCode(t, admin.do(http.MethodPost, "/v1/admin/merchants", in), http.StatusConflict, "owner_email_taken")
	if n := countRows(t, pool, "SELECT count(*) FROM merchants"); n != 1 {
		t.Fatalf("a refused merchant must leave nothing behind, merchants = %d", n)
	}
	path := "/v1/admin/merchants/" + m.Id.String()
	if n := countRows(t, pool, "SELECT count(*) FROM merchants WHERE length(owner_phone_enc) > 12 AND length(owner_phone_hash) = 32 AND position('81234567890'::bytea in owner_phone_enc) = 0"); n != 1 {
		t.Fatal("the owner phone must be stored encrypted")
	}

	owner := login(t, srv.URL, "/v1/auth/dev-login", "dina@example.test")
	m = decode[apigen.AdminMerchant](t, admin.do(http.MethodPost, path+"/outlets", apigen.AdminOutletInput{Name: "Roti Pagi Buah Batu", Timezone: "Asia/Jakarta"}), http.StatusCreated)
	if len(m.Outlets) != 2 || !m.Owner.SignedIn {
		t.Fatalf("after outlet = %+v", m)
	}
	if l := decode[apigen.OutletList](t, owner.do(http.MethodGet, "/v1/backoffice/outlets", nil), http.StatusOK); len(l.Items) != 2 {
		t.Fatalf("owner sees %d outlets", len(l.Items))
	}
	// the owner is assigned to new outlets, so they can create their own PIN there
	if s := decode[apigen.StaffList](t, owner.do(http.MethodGet, "/v1/backoffice/staff", nil), http.StatusOK); len(s.Items) != 1 || len(s.Items[0].OutletIds) != 2 {
		t.Fatalf("staff = %+v", s)
	}

	change := apigen.AdminOwnerInput{Name: "Dina", Email: "dina.baru@example.test"}
	if p := decode[apigen.Problem](t, admin.do(http.MethodPut, path+"/owner", change), http.StatusBadRequest); p.Detail == nil || !strings.Contains(*p.Detail, "reason") {
		t.Fatalf("a new email needs a reason: %+v", p)
	}
	why := "Salah ketik saat daftar"
	change.Reason = &why
	m = decode[apigen.AdminMerchant](t, admin.do(http.MethodPut, path+"/owner", change), http.StatusOK)
	if m.Owner.Email != "dina.baru@example.test" || m.Owner.Phone != "" || m.Owner.SignedIn {
		t.Fatalf("new owner email = %+v", m.Owner)
	}
	if res := owner.do(http.MethodGet, "/v1/auth/session", nil); res.status != http.StatusUnauthorized {
		t.Fatalf("the previous owner must be signed out, got %d", res.status)
	}
	login(t, srv.URL, "/v1/auth/dev-login", "dina.baru@example.test")
	if n := countRows(t, pool, "SELECT count(*) FROM merchants WHERE owner_phone_enc IS NULL AND owner_phone_hash IS NULL"); n != 1 {
		t.Fatal("removing the phone must clear both columns")
	}
	audit := admin.do(http.MethodGet, "/v1/admin/audit?merchantId="+m.Id.String(), nil)
	l := decode[apigen.AdminAuditList](t, audit, http.StatusOK)
	if len(l.Items) != 3 || l.Items[0].Action != "owner.updated" || l.Items[0].Reason != why || l.Items[0].Detail != "Email, WhatsApp" {
		t.Fatalf("audit = %+v", l.Items)
	}
	for _, private := range []string{"dina", "Dina", "81234567890"} {
		if strings.Contains(string(audit.body), private) {
			t.Fatalf("the audit log holds personal data %q: %s", private, audit.body)
		}
	}
	if res := admin.do(http.MethodGet, "/v1/admin/merchants/"+uuid.NewString(), nil); res.status != http.StatusNotFound {
		t.Fatalf("unknown merchant = %d", res.status)
	}
}

func TestDeactivatedMerchantClosesTheBackofficeButKeepsSales(t *testing.T) {
	srv, pool := newServer(t)
	f := seed(t, pool, "Kopi Senja", "K1")
	admin := adminBrowser(t, srv.URL, pool, "admin@tapumi.test")
	owner := login(t, srv.URL, "/v1/auth/dev-login", f.ownerEmail)
	path := "/v1/admin/merchants/" + f.merchant.String()
	var ownerID uuid.UUID
	if err := pool.QueryRow(context.Background(), "SELECT id FROM staff WHERE merchant_id = $1", f.merchant).Scan(&ownerID); err != nil {
		t.Fatal(err)
	}

	wantCode(t, admin.do(http.MethodPut, path, apigen.AdminMerchantUpdate{Name: "Kopi Senja"}), http.StatusBadRequest, "validation_failed")
	why := "Berhenti berlangganan"
	m := decode[apigen.AdminMerchant](t, admin.do(http.MethodPut, path, apigen.AdminMerchantUpdate{Name: "Kopi Senja", Reason: &why}), http.StatusOK)
	if m.Active {
		t.Fatal("merchant is still active")
	}
	if res := owner.do(http.MethodGet, "/v1/auth/session", nil); res.status != http.StatusUnauthorized {
		t.Fatalf("open owner session = %d", res.status)
	}
	if res := newBrowser(t, srv.URL).do(http.MethodPost, "/v1/auth/dev-login", map[string]string{"email": f.ownerEmail}); res.status != http.StatusUnauthorized {
		t.Fatalf("owner sign-in = %d", res.status)
	}
	wantStatus(t, push(t, srv.URL, f, shiftItem(f, uuid.New(), ownerID, false)), apigen.Accepted)

	decode[apigen.AdminMerchant](t, admin.do(http.MethodPut, path, apigen.AdminMerchantUpdate{Name: "Kopi Senja", Active: true}), http.StatusOK)
	login(t, srv.URL, "/v1/auth/dev-login", f.ownerEmail)
}

func TestAdminDeviceHealth(t *testing.T) {
	srv, pool := newServer(t)
	a, b := seed(t, pool, "Kopi Senja", "K1"), seed(t, pool, "Roti Pagi", "K1")
	admin := adminBrowser(t, srv.URL, pool, "admin@tapumi.test")
	ctx := context.Background()
	if _, err := pool.Exec(ctx, "UPDATE devices SET last_sync_at = now() - interval '2 days' WHERE id = $1", a.device); err != nil {
		t.Fatal(err)
	}
	if _, err := pool.Exec(ctx, `INSERT INTO push_rejections (outbox_id, merchant_id, outlet_id, device_id, entity, code, received_at)
		VALUES (gen_random_uuid(), $1, $2, $3, 'order', 'x', now())`, b.merchant, b.outlet, b.device); err != nil {
		t.Fatal(err)
	}
	l := decode[apigen.AdminDeviceList](t, admin.do(http.MethodGet, "/v1/admin/devices", nil), http.StatusOK)
	if len(l.Items) != 2 || !l.Items[0].Stale || l.Items[0].Rejected != 0 || l.Items[1].Stale || l.Items[1].Rejected != 1 {
		t.Fatalf("devices = %+v", l.Items)
	}
	ms := decode[apigen.AdminMerchantList](t, admin.do(http.MethodGet, "/v1/admin/merchants", nil), http.StatusOK)
	if len(ms.Items) != 2 || ms.Items[0].DeviceIssues != 1 || ms.Items[1].DeviceIssues != 1 {
		t.Fatalf("merchants = %+v", ms.Items)
	}
	one := decode[apigen.AdminMerchant](t, admin.do(http.MethodGet, "/v1/admin/merchants/"+a.merchant.String(), nil), http.StatusOK)
	if len(one.Devices) != 1 || one.Devices[0].Id != a.device {
		t.Fatalf("merchant devices = %+v", one.Devices)
	}
}

func TestAdminsAndAuditLog(t *testing.T) {
	srv, pool := newServer(t)
	admin := adminBrowser(t, srv.URL, pool, "admin@tapumi.test")
	me := decode[apigen.AdminSession](t, admin.do(http.MethodGet, "/v1/admin/auth/session", nil), http.StatusOK)

	l := decode[apigen.AdminUserList](t, admin.do(http.MethodPost, "/v1/admin/admins", apigen.AdminUserInput{Name: "Lia", Email: "lia@tapumi.test"}), http.StatusCreated)
	if len(l.Items) != 2 {
		t.Fatalf("admins = %+v", l.Items)
	}
	wantCode(t, admin.do(http.MethodPost, "/v1/admin/admins", apigen.AdminUserInput{Name: "Lia", Email: "LIA@tapumi.test"}), http.StatusConflict, "admin_exists")
	wantCode(t, admin.do(http.MethodPut, "/v1/admin/admins/"+me.Id.String(), apigen.AdminUserUpdate{}), http.StatusConflict, "own_account")

	lia := login(t, srv.URL, "/v1/admin/auth/dev-login", "lia@tapumi.test")
	liaID := decode[apigen.AdminSession](t, lia.do(http.MethodGet, "/v1/admin/auth/session", nil), http.StatusOK).Id
	decode[apigen.AdminUserList](t, admin.do(http.MethodPut, "/v1/admin/admins/"+liaID.String(), apigen.AdminUserUpdate{}), http.StatusOK)
	if res := lia.do(http.MethodGet, "/v1/admin/merchants", nil); res.status != http.StatusUnauthorized {
		t.Fatalf("deactivated admin = %d", res.status)
	}

	for range platform.AuditPage {
		decode[apigen.AdminUserList](t, admin.do(http.MethodPut, "/v1/admin/admins/"+liaID.String(), apigen.AdminUserUpdate{Active: true}), http.StatusOK)
		decode[apigen.AdminUserList](t, admin.do(http.MethodPut, "/v1/admin/admins/"+liaID.String(), apigen.AdminUserUpdate{}), http.StatusOK)
	}
	total, seen, path := countRows(t, pool, "SELECT count(*) FROM admin_audit_log"), map[uuid.UUID]bool{}, "/v1/admin/audit"
	for {
		page := decode[apigen.AdminAuditList](t, admin.do(http.MethodGet, path, nil), http.StatusOK)
		for _, e := range page.Items {
			seen[e.Id] = true
		}
		if page.NextCursor == nil {
			break
		}
		path = "/v1/admin/audit?cursor=" + page.NextCursor.String()
	}
	if want := 3 + 2*platform.AuditPage; total != want || len(seen) != want {
		t.Fatalf("audit rows = %d, paged = %d, want %d", total, len(seen), want)
	}

	if l := decode[apigen.AdminAuditList](t, admin.do(http.MethodGet, "/v1/admin/audit?kind=merchant", nil), http.StatusOK); len(l.Items) != 0 {
		t.Fatalf("merchant filter = %d", len(l.Items))
	}
	byLia := decode[apigen.AdminAuditList](t, admin.do(http.MethodGet, "/v1/admin/audit?kind=admin&adminId="+liaID.String(), nil), http.StatusOK)
	byMe := decode[apigen.AdminAuditList](t, admin.do(http.MethodGet, "/v1/admin/audit?adminId="+me.Id.String(), nil), http.StatusOK)
	if len(byLia.Items) != 0 || len(byMe.Items) != platform.AuditPage || *byMe.Items[0].TargetAdminName != "Lia" {
		t.Fatalf("admin filter = %d, %d", len(byLia.Items), len(byMe.Items))
	}

	ctx := context.Background()
	if _, err := pool.Exec(ctx, "DELETE FROM admin_audit_log"); err == nil || !strings.Contains(err.Error(), "append-only") {
		t.Fatalf("audit log must be append-only, got %v", err)
	}
	for _, table := range []string{"platform_admins", "admin_sessions", "admin_audit_log"} {
		err := pgx.BeginFunc(ctx, pool, func(tx pgx.Tx) error {
			if _, err := tx.Exec(ctx, "SET LOCAL ROLE tapumipos_merchant"); err != nil {
				return err
			}
			_, err := tx.Exec(ctx, "SELECT 1 FROM "+table)
			return err
		})
		if err == nil || !strings.Contains(err.Error(), "permission denied") {
			t.Fatalf("merchant role on %s = %v", table, err)
		}
	}
}

func TestOnboardingChecklistAndDashboard(t *testing.T) {
	srv, pool := newServer(t)
	f := seed(t, pool, "Kopi Senja", "K1")
	admin := adminBrowser(t, srv.URL, pool, "admin@tapumi.test")
	ctx := context.Background()
	exec := func(sql string, args ...any) {
		t.Helper()
		if _, err := pool.Exec(ctx, sql, args...); err != nil {
			t.Fatal(err)
		}
	}
	state := func() apigen.AdminOnboarding {
		t.Helper()
		l := decode[apigen.AdminOnboardingList](t, admin.do(http.MethodGet, "/v1/admin/onboarding", nil), http.StatusOK)
		if len(l.Items) != 1 || l.Items[0].Outlet.Id != f.outlet {
			t.Fatalf("onboarding = %+v", l.Items)
		}
		return l.Items[0].Outlet.Onboarding
	}
	kinds := func() (out []apigen.AdminAttentionKind) {
		t.Helper()
		d := decode[apigen.AdminDashboard](t, admin.do(http.MethodGet, "/v1/admin/dashboard", nil), http.StatusOK)
		for _, a := range d.Attention {
			out = append(out, a.Kind)
		}
		return out
	}

	if o := state(); o.OwnerSignedIn || o.MenuFilled || !o.DevicePaired || o.PinReady || o.FirstSale || o.Complete || o.Stuck {
		t.Fatalf("new outlet = %+v", o)
	}
	exec("UPDATE outlets SET created_at = now() - interval '8 days' WHERE id = $1", f.outlet)
	if o := state(); !o.Stuck {
		t.Fatal("an unfinished outlet is stuck after 7 days")
	}
	if k := kinds(); len(k) != 1 || k[0] != apigen.OnboardingStuck {
		t.Fatalf("attention = %v", k)
	}

	owner := login(t, srv.URL, "/v1/auth/dev-login", f.ownerEmail)
	decode[apigen.Item](t, owner.do(http.MethodPost, "/v1/backoffice/outlets/"+f.outlet.String()+"/items", apigen.ItemInput{
		Name: "Kopi", Variants: []apigen.VariantInput{{Price: 10000}}, ModifierGroupIds: []uuid.UUID{}, Taxable: true, ServiceApplies: true,
	}), http.StatusCreated)
	if o := state(); o.MenuFilled {
		t.Fatal("a menu that was never published does not count")
	}
	publishMenu(t, owner, f)
	staffID := uuid.New()
	exec("INSERT INTO staff (id, merchant_id, name, role, pin_hash) VALUES ($1, $2, 'Budi', 'cashier', 'x')", staffID, f.merchant)
	exec("INSERT INTO staff_outlets (merchant_id, staff_id, outlet_id) VALUES ($1, $2, $3)", f.merchant, staffID, f.outlet)
	if o := state(); !o.OwnerSignedIn || !o.MenuFilled || !o.PinReady || o.FirstSale || o.Complete {
		t.Fatalf("before the first sale = %+v", o)
	}
	shift := uuid.New()
	wantStatus(t, push(t, srv.URL, f, shiftItem(f, shift, staffID, false), orderItem(f, uuid.New(), shift, staffID, "K1-261201-001", apigen.Paid)), apigen.Accepted, apigen.Accepted)
	rollup(t, pool, f, "2026-12-01")
	if o := state(); !o.Complete || o.Stuck {
		t.Fatalf("after the first sale = %+v", o)
	}

	exec("UPDATE daily_sales SET business_date = current_date - 3")
	if k := kinds(); len(k) != 0 {
		t.Fatalf("a selling outlet needs nothing: %v", k)
	}
	exec("UPDATE daily_sales SET business_date = current_date - 20")
	exec("UPDATE devices SET last_sync_at = now() - interval '2 days'")
	if k := kinds(); len(k) != 2 || k[0] != apigen.DeviceStale || k[1] != apigen.NoSales {
		t.Fatalf("attention = %v", k)
	}
	exec("UPDATE merchants SET disabled_at = now()")
	d := decode[apigen.AdminDashboard](t, admin.do(http.MethodGet, "/v1/admin/dashboard", nil), http.StatusOK)
	if len(d.Attention) != 0 || d.Merchants != 0 || d.Outlets != 0 || d.Devices != 0 {
		t.Fatalf("a deactivated merchant leaves the dashboard: %+v", d)
	}
	// no worker runs in this test, so the dashboard must say so
	if len(d.Health) != 3 || !d.Health[1].Ok || d.Health[2].Ok {
		t.Fatalf("health = %+v", d.Health)
	}
	exec("INSERT INTO river_job (kind, state, args, max_attempts, finalized_at) VALUES ('system.heartbeat', 'completed', '{}', 1, now())")
	exec("DELETE FROM river_job WHERE state = 'available'")
	d = decode[apigen.AdminDashboard](t, admin.do(http.MethodGet, "/v1/admin/dashboard", nil), http.StatusOK)
	if !d.Health[2].Ok {
		t.Fatalf("worker with a recent heartbeat = %+v", d.Health)
	}
}
