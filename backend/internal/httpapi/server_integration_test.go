//go:build integration

package httpapi_test

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"io"
	"log/slog"
	"net/http"
	"net/http/cookiejar"
	"net/http/httptest"
	"strings"
	"testing"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/middleearthdev/tapumi-pos/internal/apigen"
	"github.com/middleearthdev/tapumi-pos/internal/auth"
	"github.com/middleearthdev/tapumi-pos/internal/catalog"
	"github.com/middleearthdev/tapumi-pos/internal/core/clock"
	"github.com/middleearthdev/tapumi-pos/internal/core/db"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
	"github.com/middleearthdev/tapumi-pos/internal/core/ids"
	"github.com/middleearthdev/tapumi-pos/internal/core/pii"
	"github.com/middleearthdev/tapumi-pos/internal/core/ratelimit"
	"github.com/middleearthdev/tapumi-pos/internal/core/redisx"
	"github.com/middleearthdev/tapumi-pos/internal/core/tenantctx"
	"github.com/middleearthdev/tapumi-pos/internal/core/testenv"
	"github.com/middleearthdev/tapumi-pos/internal/device"
	"github.com/middleearthdev/tapumi-pos/internal/httpapi"
	"github.com/middleearthdev/tapumi-pos/internal/platform"
	"github.com/middleearthdev/tapumi-pos/internal/report"
	"github.com/middleearthdev/tapumi-pos/internal/staff"
	possync "github.com/middleearthdev/tapumi-pos/internal/sync"
	"github.com/middleearthdev/tapumi-pos/internal/tenant"
)

type fixture struct {
	merchant, outlet, device uuid.UUID
	token, ownerEmail        string
}

func seed(t *testing.T, pool *pgxpool.Pool, name, code string) fixture {
	t.Helper()
	ctx := context.Background()
	f := fixture{merchant: ids.New(), outlet: ids.New(), device: ids.New(), ownerEmail: strings.ToLower(code) + "@" + strings.ReplaceAll(strings.ToLower(name), " ", "") + ".test"}
	token, hash := device.NewToken()
	f.token = token
	err := db.InTx(ctx, pool, func(q *dbq.Queries) error {
		if err := q.UpsertMerchant(ctx, dbq.UpsertMerchantParams{ID: f.merchant, Name: name}); err != nil {
			return err
		}
		if err := q.UpsertOutlet(ctx, dbq.UpsertOutletParams{ID: f.outlet, MerchantID: f.merchant, Name: name + " Outlet", Edition: "counter", Timezone: "Asia/Jakarta", TaxRateBp: 1000}); err != nil {
			return err
		}
		if err := q.UpsertOwner(ctx, dbq.UpsertOwnerParams{ID: ids.New(), MerchantID: f.merchant, Name: "Owner " + name, Email: &f.ownerEmail}); err != nil {
			return err
		}
		return q.UpsertDevice(ctx, dbq.UpsertDeviceParams{ID: f.device, MerchantID: f.merchant, OutletID: f.outlet, Name: "Kasir 1", DeviceCode: code, TokenHash: hash})
	})
	if err != nil {
		t.Fatal(err)
	}
	return f
}

func newServer(t *testing.T) (*httptest.Server, *pgxpool.Pool) {
	pool := testenv.Postgres(t)
	rdb := testenv.Redis(t)
	log := slog.New(slog.NewTextHandler(io.Discard, nil))
	keys, err := pii.New(bytes.Repeat([]byte{7}, 32), bytes.Repeat([]byte{9}, 32))
	if err != nil {
		t.Fatal(err)
	}
	authSvc := &auth.Service{Pool: pool, Clock: clock.Real{}, Log: log}
	adminAuth := &auth.AdminService{Pool: pool, Clock: clock.Real{}}
	devices := device.NewService(pool, clock.Real{})
	staffSvc := staff.NewService(pool, clock.Real{})
	h := httpapi.Router(httpapi.Deps{
		Log:           log,
		Version:       "test",
		DB:            pool,
		Redis:         redisx.Pinger{Client: rdb},
		Devices:       devices,
		DeviceSvc:     devices,
		Pairer:        &device.Pairer{Svc: devices, Redis: rdb},
		Tenants:       tenant.NewService(pool),
		Auth:          authSvc,
		Catalog:       catalog.NewService(pool),
		MenuImporter:  &catalog.Importer{Pool: pool, Log: log, Jobs: newInserter(t, pool, log)},
		Staff:         staffSvc,
		Sync:          &possync.Service{Pool: pool, Staff: staffSvc, Devices: devices, Limit: pullLimit},
		Pusher:        &possync.Pusher{Pool: pool, Jobs: newInserter(t, pool, log), Clock: clock.Real{}, Log: log},
		Reports:       &report.Service{Pool: pool, Clock: clock.Real{}},
		Limiter:       ratelimit.New(rdb),
		AdminAuth:     adminAuth,
		Platform:      &platform.Service{Pool: pool, Clock: clock.Real{}, PII: keys},
		BackofficeURL: "http://localhost:3100",
		WebLogins: []*auth.WebLogin{
			{Realm: auth.OwnerRealm(authSvc), Log: log, Redis: rdb, Cfg: auth.WebConfig{SiteURL: "http://localhost:3100", DevLogin: true}},
			{Realm: auth.AdminRealm(adminAuth), Log: log, Redis: rdb, Cfg: auth.WebConfig{SiteURL: "http://localhost:3200", DevLogin: true}},
		},
	})
	srv := httptest.NewServer(h)
	t.Cleanup(srv.Close)
	return srv, pool
}

type reply struct {
	status      int
	contentType string
	body        []byte
}

func get(t *testing.T, url, token string) reply {
	t.Helper()
	req, _ := http.NewRequest(http.MethodGet, url, nil)
	if token != "" {
		req.Header.Set("Authorization", "Bearer "+token)
	}
	res, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	defer res.Body.Close()
	body, err := io.ReadAll(res.Body)
	if err != nil {
		t.Fatal(err)
	}
	return reply{status: res.StatusCode, contentType: res.Header.Get("Content-Type"), body: body}
}

func TestHealthAndDeviceMe(t *testing.T) {
	srv, pool := newServer(t)
	a := seed(t, pool, "Kopi Senja", "K1")

	if res := get(t, srv.URL+"/v1/health", ""); res.status != http.StatusOK {
		t.Fatalf("health = %d %s", res.status, res.body)
	}
	if res := get(t, srv.URL+"/v1/device/me", ""); res.status != http.StatusUnauthorized || res.contentType != "application/problem+json" {
		t.Fatalf("no token = %d %s", res.status, res.contentType)
	}

	res := get(t, srv.URL+"/v1/device/me", a.token)
	if res.status != http.StatusOK {
		t.Fatalf("device me = %d %s", res.status, res.body)
	}
	var me apigen.DeviceMe
	if err := json.Unmarshal(res.body, &me); err != nil {
		t.Fatal(err)
	}
	if me.Device.Id != a.device || me.Device.DeviceCode != "K1" || me.Outlet.Id != a.outlet ||
		me.Outlet.Edition != apigen.Counter || me.Outlet.BusinessDayStartsAt != "04:00" || me.Outlet.TaxRateBp != 1000 {
		t.Fatalf("device me = %+v", me)
	}

	if _, err := pool.Exec(context.Background(), "UPDATE devices SET revoked_at = now() WHERE id = $1", a.device); err != nil {
		t.Fatal(err)
	}
	res = get(t, srv.URL+"/v1/device/me", a.token)
	var p apigen.Problem
	_ = json.Unmarshal(res.body, &p)
	if res.status != http.StatusForbidden || p.Code != "device_revoked" {
		t.Fatalf("revoked = %d %+v", res.status, p)
	}
}

func TestRLSHidesOtherMerchants(t *testing.T) {
	_, pool := newServer(t)
	a := seed(t, pool, "Kopi Senja", "K1")
	b := seed(t, pool, "Roti Pagi", "K1")
	svc := tenant.NewService(pool)

	ctx := tenantctx.WithMerchant(context.Background(), a.merchant)
	if _, err := svc.Outlet(ctx, a.outlet); err != nil {
		t.Fatalf("own outlet: %v", err)
	}
	if _, err := svc.Outlet(ctx, b.outlet); !errors.Is(err, tenant.ErrNotFound) {
		t.Fatalf("other merchant's outlet must be hidden, got %v", err)
	}
	if _, err := svc.Outlet(context.Background(), a.outlet); err == nil {
		t.Fatal("no merchant in context must fail")
	}
}

// browser is a cookie-keeping client that sends the CSRF header like the backoffice.
type browser struct {
	t      *testing.T
	c      *http.Client
	base   string
	header bool
}

func newBrowser(t *testing.T, base string) *browser {
	jar, _ := cookiejar.New(nil)
	return &browser{t: t, c: &http.Client{Jar: jar}, base: base, header: true}
}

func (b *browser) newRequest(method, path string, body any) *http.Request {
	var r io.Reader
	if body != nil {
		raw, _ := json.Marshal(body)
		r = bytes.NewReader(raw)
	}
	req, _ := http.NewRequest(method, b.base+path, r)
	req.Header.Set("Content-Type", "application/json")
	if b.header {
		req.Header.Set("X-Pos-Client", "web")
	}
	return req
}

func (b *browser) send(req *http.Request) reply {
	b.t.Helper()
	res, err := b.c.Do(req)
	if err != nil {
		b.t.Fatal(err)
	}
	defer res.Body.Close()
	raw, err := io.ReadAll(res.Body)
	if err != nil {
		b.t.Fatal(err)
	}
	return reply{status: res.StatusCode, contentType: res.Header.Get("Content-Type"), body: raw}
}

func (b *browser) do(method, path string, body any) reply {
	b.t.Helper()
	return b.send(b.newRequest(method, path, body))
}

func settingsInput(o apigen.OutletSettings) apigen.OutletSettingsInput {
	return apigen.OutletSettingsInput{
		Name: o.Name, Address: o.Address, Timezone: o.Timezone, BusinessDayStartsAt: o.BusinessDayStartsAt,
		TaxRateBp: o.TaxRateBp, TaxLabel: o.TaxLabel, TaxInclusive: o.TaxInclusive,
		ServiceRateBp: o.ServiceRateBp, ServiceTaxable: o.ServiceTaxable,
		CashRoundingUnit: o.CashRoundingUnit, CashRoundingMode: o.CashRoundingMode,
		ManualDiscountLimitBp: o.ManualDiscountLimitBp,
		ReceiptHeader:         o.ReceiptHeader, ReceiptFooter: o.ReceiptFooter, TaxNumber: o.TaxNumber,
		CounterPreset: o.CounterPreset, OrderTypes: o.OrderTypes, OrderName: o.OrderName,
		PaymentMethods: o.PaymentMethods, CashOutLimit: o.CashOutLimit, BlindClose: o.BlindClose,
		IdleLockMinutes: o.IdleLockMinutes,
	}
}

func TestOwnerLoginAndOutletSettings(t *testing.T) {
	srv, pool := newServer(t)
	a := seed(t, pool, "Kopi Senja", "K1")
	b := seed(t, pool, "Roti Pagi", "K1")
	br := newBrowser(t, srv.URL)

	if res := br.do(http.MethodGet, "/v1/auth/session", nil); res.status != http.StatusUnauthorized {
		t.Fatalf("anonymous session = %d", res.status)
	}
	if res := br.do(http.MethodPost, "/v1/auth/dev-login", map[string]string{"email": "nobody@example.test"}); res.status != http.StatusUnauthorized {
		t.Fatalf("unknown email = %d %s", res.status, res.body)
	}
	if res := br.do(http.MethodPost, "/v1/auth/dev-login", map[string]string{"email": "  " + strings.ToUpper(a.ownerEmail)}); res.status != http.StatusNoContent {
		t.Fatalf("dev login = %d %s", res.status, res.body)
	}

	res := br.do(http.MethodGet, "/v1/auth/session", nil)
	var sess apigen.OwnerSession
	if err := json.Unmarshal(res.body, &sess); err != nil || res.status != http.StatusOK || sess.Merchant.Id != a.merchant || sess.Owner.Email != a.ownerEmail {
		t.Fatalf("session = %d %s", res.status, res.body)
	}

	res = br.do(http.MethodGet, "/v1/backoffice/outlets", nil)
	var list apigen.OutletList
	if err := json.Unmarshal(res.body, &list); err != nil || len(list.Items) != 1 || list.Items[0].Id != a.outlet {
		t.Fatalf("outlets = %d %s", res.status, res.body)
	}
	if res := br.do(http.MethodGet, "/v1/backoffice/outlets/"+b.outlet.String(), nil); res.status != http.StatusNotFound {
		t.Fatalf("other merchant's outlet = %d", res.status)
	}

	in := settingsInput(list.Items[0])
	in.TaxRateBp, in.TaxLabel, in.ServiceRateBp, in.BusinessDayStartsAt = 1000, "PBJT 10%", 500, "05:30"
	in.CashRoundingMode, in.CashRoundingUnit = apigen.CashRoundingModeNearest, 500

	br.header = false
	if res := br.do(http.MethodPut, "/v1/backoffice/outlets/"+a.outlet.String(), in); res.status != http.StatusForbidden {
		t.Fatalf("write without client header = %d", res.status)
	}
	br.header = true

	res = br.do(http.MethodPut, "/v1/backoffice/outlets/"+a.outlet.String(), in)
	var saved apigen.OutletSettings
	if err := json.Unmarshal(res.body, &saved); err != nil || res.status != http.StatusOK {
		t.Fatalf("update = %d %s", res.status, res.body)
	}
	if saved.TaxLabel != "PBJT 10%" || saved.ServiceRateBp != 500 || saved.BusinessDayStartsAt != "05:30" || saved.CashRoundingUnit != 500 || saved.Edition != apigen.Counter {
		t.Fatalf("saved = %+v", saved)
	}
	if res := get(t, srv.URL+"/v1/device/me", a.token); !strings.Contains(string(res.body), `"businessDayStartsAt":"05:30"`) {
		t.Fatalf("device must see the new settings: %s", res.body)
	}

	bad := in
	bad.TaxRateBp, bad.CashRoundingMode, bad.CashRoundingUnit = 1000, apigen.CashRoundingModeNone, 100
	res = br.do(http.MethodPut, "/v1/backoffice/outlets/"+a.outlet.String(), bad)
	var p apigen.Problem
	_ = json.Unmarshal(res.body, &p)
	if res.status != http.StatusBadRequest || p.Code != "validation_failed" || p.Detail == nil || !strings.Contains(*p.Detail, "cashRoundingUnit") {
		t.Fatalf("invalid = %d %s", res.status, res.body)
	}
	if res := br.do(http.MethodPut, "/v1/backoffice/outlets/"+b.outlet.String(), in); res.status != http.StatusNotFound {
		t.Fatalf("update other merchant's outlet = %d", res.status)
	}

	if res := br.do(http.MethodPost, "/v1/auth/logout", nil); res.status != http.StatusNoContent {
		t.Fatalf("logout = %d %s", res.status, res.body)
	}
	if res := br.do(http.MethodGet, "/v1/backoffice/outlets", nil); res.status != http.StatusUnauthorized {
		t.Fatalf("after logout = %d", res.status)
	}
}

func TestOwnerSessionRevokedWhenOwnerDeactivated(t *testing.T) {
	srv, pool := newServer(t)
	a := seed(t, pool, "Kopi Senja", "K1")
	br := newBrowser(t, srv.URL)
	if res := br.do(http.MethodPost, "/v1/auth/dev-login", map[string]string{"email": a.ownerEmail}); res.status != http.StatusNoContent {
		t.Fatalf("dev login = %d", res.status)
	}
	if _, err := pool.Exec(context.Background(), "UPDATE staff SET active = false WHERE merchant_id = $1", a.merchant); err != nil {
		t.Fatal(err)
	}
	if res := br.do(http.MethodGet, "/v1/auth/session", nil); res.status != http.StatusUnauthorized {
		t.Fatalf("deactivated owner = %d", res.status)
	}
}
