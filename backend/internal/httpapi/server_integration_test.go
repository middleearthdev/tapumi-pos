//go:build integration

package httpapi_test

import (
	"context"
	"encoding/json"
	"errors"
	"io"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"testing"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/middleearthdev/tapumi-pos/internal/apigen"
	"github.com/middleearthdev/tapumi-pos/internal/core/clock"
	"github.com/middleearthdev/tapumi-pos/internal/core/db"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
	"github.com/middleearthdev/tapumi-pos/internal/core/ids"
	"github.com/middleearthdev/tapumi-pos/internal/core/redisx"
	"github.com/middleearthdev/tapumi-pos/internal/core/tenantctx"
	"github.com/middleearthdev/tapumi-pos/internal/core/testenv"
	"github.com/middleearthdev/tapumi-pos/internal/device"
	"github.com/middleearthdev/tapumi-pos/internal/httpapi"
	"github.com/middleearthdev/tapumi-pos/internal/tenant"
)

type fixture struct {
	merchant, outlet, device uuid.UUID
	token                    string
}

func seed(t *testing.T, pool *pgxpool.Pool, name, code string) fixture {
	t.Helper()
	ctx := context.Background()
	f := fixture{merchant: ids.New(), outlet: ids.New(), device: ids.New()}
	token, hash := device.NewToken()
	f.token = token
	err := db.InTx(ctx, pool, func(q *dbq.Queries) error {
		if err := q.UpsertMerchant(ctx, dbq.UpsertMerchantParams{ID: f.merchant, Name: name}); err != nil {
			return err
		}
		if err := q.UpsertOutlet(ctx, dbq.UpsertOutletParams{ID: f.outlet, MerchantID: f.merchant, Name: name + " Outlet", Edition: "counter", Timezone: "Asia/Jakarta", TaxRateBp: 1000}); err != nil {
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
	tenants := tenant.NewService(pool)
	h := httpapi.Router(httpapi.Deps{
		Log:     slog.New(slog.NewTextHandler(io.Discard, nil)),
		Version: "test",
		DB:      pool,
		Redis:   redisx.Pinger{Client: rdb},
		Devices: device.NewService(pool, clock.Real{}),
		Outlets: func(ctx context.Context, d device.Device) (dbq.Outlet, error) { return tenants.Outlet(ctx, d.OutletID) },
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
