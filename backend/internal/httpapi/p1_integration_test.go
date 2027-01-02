//go:build integration

package httpapi_test

import (
	"encoding/json"
	"fmt"
	"net/http"
	"strings"
	"testing"

	"github.com/google/uuid"

	"github.com/middleearthdev/tapumi-pos/internal/apigen"
	"github.com/middleearthdev/tapumi-pos/internal/core/pin"
)

// pullLimit is small so tests cross page boundaries.
const pullLimit = 3

func decode[T any](t *testing.T, res reply, want int) T {
	t.Helper()
	var v T
	if res.status != want {
		t.Fatalf("status = %d, want %d: %s", res.status, want, res.body)
	}
	if len(res.body) > 0 {
		if err := json.Unmarshal(res.body, &v); err != nil {
			t.Fatalf("decode %s: %v", res.body, err)
		}
	}
	return v
}

func ownerBrowser(t *testing.T, base string, f fixture) *browser {
	br := newBrowser(t, base)
	if res := br.do(http.MethodPost, "/v1/auth/dev-login", map[string]string{"email": f.ownerEmail}); res.status != http.StatusNoContent {
		t.Fatalf("dev login = %d", res.status)
	}
	return br
}

// deviceClient calls /v1/device/* with a bearer token.
func deviceDo(t *testing.T, base, token, method, path string, body any) reply {
	t.Helper()
	br := newBrowser(t, base)
	br.header = false
	req := br.newRequest(method, path, body)
	if token != "" {
		req.Header.Set("Authorization", "Bearer "+token)
	}
	return br.send(req)
}

type pulled struct {
	categories map[uuid.UUID]apigen.PullCategory
	items      map[uuid.UUID]apigen.PullItem
	groups     map[uuid.UUID]apigen.PullModifierGroup
	staff      map[uuid.UUID]apigen.PullStaff
	outlet     *apigen.OutletSettings
	cursor     int64
	pages      int
}

// pullAll pages like the app does and applies rows as a local database would.
func pullAll(t *testing.T, base, token string, p *pulled) {
	t.Helper()
	if p.categories == nil {
		p.categories, p.items, p.groups, p.staff = map[uuid.UUID]apigen.PullCategory{}, map[uuid.UUID]apigen.PullItem{}, map[uuid.UUID]apigen.PullModifierGroup{}, map[uuid.UUID]apigen.PullStaff{}
	}
	for range 50 {
		page := decode[apigen.SyncPull](t, deviceDo(t, base, token, http.MethodGet, fmt.Sprintf("/v1/device/sync/pull?cursor=%d", p.cursor), nil), http.StatusOK)
		p.pages++
		if page.NextCursor < p.cursor {
			t.Fatalf("cursor went back %d -> %d", p.cursor, page.NextCursor)
		}
		for _, c := range page.Categories {
			p.categories[c.Id] = c
		}
		for _, i := range page.Items {
			p.items[i.Id] = i
		}
		for _, g := range page.ModifierGroups {
			p.groups[g.Id] = g
		}
		for _, m := range page.Staff {
			p.staff[m.Id] = m
		}
		if page.Outlet != nil {
			p.outlet = page.Outlet
		}
		p.cursor = page.NextCursor
		if !page.HasMore {
			return
		}
	}
	t.Fatal("pull did not finish")
}

func live[T any](m map[uuid.UUID]T, deleted func(T) bool) int {
	n := 0
	for _, v := range m {
		if !deleted(v) {
			n++
		}
	}
	return n
}

func TestCatalogStaffPairingAndPull(t *testing.T) {
	srv, pool := newServer(t)
	a := seed(t, pool, "Kopi Senja", "K1")
	b := seed(t, pool, "Roti Pagi", "K1")
	br := ownerBrowser(t, srv.URL, a)
	base := "/v1/backoffice/outlets/" + a.outlet.String()

	// catalog
	sugar := decode[apigen.ModifierGroup](t, br.do(http.MethodPost, base+"/modifier-groups", apigen.ModifierGroupInput{
		Name: "Level gula", MinSelect: 1, MaxSelect: 1, Modifiers: []apigen.ModifierInput{{Name: "Normal", Available: true}, {Name: "Less", Available: true}},
	}), http.StatusCreated)
	res := br.do(http.MethodPost, base+"/modifier-groups", apigen.ModifierGroupInput{
		Name: "Topping", MinSelect: 3, MaxSelect: 2, Modifiers: []apigen.ModifierInput{{Name: "Boba", Price: 5000, Available: true}, {Name: "boba", Price: -1, Available: true}},
	})
	p := decode[apigen.Problem](t, res, http.StatusBadRequest)
	for _, f := range []string{"maxSelect", "minSelect", "modifiers[1].name"} {
		if !strings.Contains(*p.Detail, f+":") {
			t.Errorf("group validation misses %s: %s", f, *p.Detail)
		}
	}
	coffee := decode[apigen.Category](t, br.do(http.MethodPost, base+"/categories", apigen.CategoryInput{Name: "Kopi"}), http.StatusCreated)
	item := decode[apigen.Item](t, br.do(http.MethodPost, base+"/items", apigen.ItemInput{
		CategoryId: &coffee.Id, Name: "Es Kopi Susu", Taxable: true, ServiceApplies: true,
		Variants:         []apigen.VariantInput{{Name: "Regular", Price: 18000}, {Name: "Large", Price: 22000}},
		ModifierGroupIds: []uuid.UUID{sugar.Id},
	}), http.StatusCreated)
	if len(item.Variants) != 2 || item.Variants[1].Price != 22000 || len(item.ModifierGroupIds) != 1 || !item.Available {
		t.Fatalf("item = %+v", item)
	}
	p = decode[apigen.Problem](t, br.do(http.MethodPost, base+"/items", apigen.ItemInput{
		Name: "X", Variants: []apigen.VariantInput{{Name: "A", Price: 1}, {Name: "", Price: 2}}, ModifierGroupIds: []uuid.UUID{uuid.New()},
	}), http.StatusBadRequest)
	if !strings.Contains(*p.Detail, "variants[1].name") {
		t.Fatalf("multi-variant item needs names: %s", *p.Detail)
	}
	// other merchant cannot use this outlet's group or category
	bb := ownerBrowser(t, srv.URL, b)
	if res := bb.do(http.MethodPost, "/v1/backoffice/outlets/"+b.outlet.String()+"/items", apigen.ItemInput{
		Name: "Roti", Variants: []apigen.VariantInput{{Price: 1000}}, ModifierGroupIds: []uuid.UUID{sugar.Id},
	}); res.status != http.StatusBadRequest {
		t.Fatalf("foreign group = %d %s", res.status, res.body)
	}
	if res := bb.do(http.MethodGet, base+"/catalog", nil); res.status != http.StatusNotFound {
		t.Fatalf("foreign catalog = %d", res.status)
	}

	// keep the Regular variant id, drop Large, add Jumbo
	updated := decode[apigen.Item](t, br.do(http.MethodPut, base+"/items/"+item.Id.String(), apigen.ItemInput{
		CategoryId: &coffee.Id, Name: "Es Kopi Susu Senja", Taxable: true, ServiceApplies: true,
		Variants:         []apigen.VariantInput{{Id: &item.Variants[0].Id, Name: "Regular", Price: 19000}, {Name: "Jumbo", Price: 27000}},
		ModifierGroupIds: []uuid.UUID{sugar.Id},
	}), http.StatusOK)
	if updated.Variants[0].Id != item.Variants[0].Id || updated.Variants[0].Price != 19000 || updated.Variants[1].Id == item.Variants[1].Id {
		t.Fatalf("variant ids: before %+v after %+v", item.Variants, updated.Variants)
	}
	decode[apigen.Item](t, br.do(http.MethodPut, base+"/items/"+item.Id.String()+"/availability", apigen.ItemAvailability{Available: false}), http.StatusOK)
	for i := range 4 {
		decode[apigen.Item](t, br.do(http.MethodPost, base+"/items", apigen.ItemInput{
			Name: fmt.Sprintf("Roti %d", i), Taxable: true, Variants: []apigen.VariantInput{{Price: int64(10000 + i)}}, ModifierGroupIds: []uuid.UUID{},
		}), http.StatusCreated)
	}
	cat := decode[apigen.Catalog](t, br.do(http.MethodGet, base+"/catalog", nil), http.StatusOK)
	if len(cat.Categories) != 1 || len(cat.Items) != 5 || len(cat.ModifierGroups) != 1 {
		t.Fatalf("catalog = %d cats %d items %d groups", len(cat.Categories), len(cat.Items), len(cat.ModifierGroups))
	}

	// staff and PIN activation
	staffList := decode[apigen.StaffList](t, br.do(http.MethodGet, "/v1/backoffice/staff", nil), http.StatusOK)
	if len(staffList.Items) != 1 || staffList.Items[0].Role != apigen.Owner {
		t.Fatalf("staff = %+v", staffList)
	}
	ownerRow := staffList.Items[0]
	p = decode[apigen.Problem](t, br.do(http.MethodPut, "/v1/backoffice/staff/"+ownerRow.Id.String(), apigen.StaffUpdate{Name: "Owner", Role: apigen.Cashier, OutletIds: []uuid.UUID{}, Active: false}), http.StatusBadRequest)
	if !strings.Contains(*p.Detail, "role:") || !strings.Contains(*p.Detail, "active:") {
		t.Fatalf("owner guard: %s", *p.Detail)
	}
	budi := decode[apigen.StaffMember](t, br.do(http.MethodPost, "/v1/backoffice/staff", apigen.StaffInput{Name: "Budi", Role: apigen.Cashier, OutletIds: []uuid.UUID{a.outlet}}), http.StatusCreated)
	if res := br.do(http.MethodPost, "/v1/backoffice/staff", apigen.StaffInput{Name: "Spy", Role: apigen.Cashier, OutletIds: []uuid.UUID{b.outlet}}); res.status != http.StatusBadRequest {
		t.Fatalf("foreign outlet for staff = %d", res.status)
	}
	act := decode[apigen.StaffActivation](t, br.do(http.MethodPost, "/v1/backoffice/staff/"+budi.Id.String()+"/activation", nil), http.StatusCreated)
	if len(act.Code) != 8 {
		t.Fatalf("activation = %+v", act)
	}

	// pairing: owner starts, device claims with the QR payload, owner sees it paired
	pairing := decode[apigen.DevicePairing](t, br.do(http.MethodPost, base+"/device-pairings", apigen.DevicePairingInput{Name: "Kasir 2"}), http.StatusCreated)
	st := decode[apigen.DevicePairingStatus](t, br.do(http.MethodGet, base+"/device-pairings/"+pairing.PairingId.String(), nil), http.StatusOK)
	if st.Status != apigen.Pending {
		t.Fatalf("status = %s", st.Status)
	}
	if res := bb.do(http.MethodGet, base+"/device-pairings/"+pairing.PairingId.String(), nil); res.status != http.StatusNotFound {
		t.Fatalf("foreign pairing status = %d", res.status)
	}
	claimed := decode[apigen.DevicePairingResult](t, deviceDo(t, srv.URL, "", http.MethodPost, "/v1/device/pairing", apigen.DevicePairingClaim{Code: strings.ToLower(pairing.QrPayload)}), http.StatusCreated)
	if claimed.Device.DeviceCode != "A1" || claimed.Outlet.Id != a.outlet || claimed.DeviceToken == "" {
		t.Fatalf("claimed = %+v", claimed)
	}
	if res := deviceDo(t, srv.URL, "", http.MethodPost, "/v1/device/pairing", apigen.DevicePairingClaim{Code: pairing.Code}); res.status != http.StatusNotFound {
		t.Fatalf("second claim = %d", res.status)
	}
	st = decode[apigen.DevicePairingStatus](t, br.do(http.MethodGet, base+"/device-pairings/"+pairing.PairingId.String(), nil), http.StatusOK)
	if st.Status != apigen.Paired || st.Device == nil || st.Device.Id != claimed.Device.Id {
		t.Fatalf("paired status = %+v", st)
	}
	cancelled := decode[apigen.DevicePairing](t, br.do(http.MethodPost, base+"/device-pairings", apigen.DevicePairingInput{Name: "Kasir 3"}), http.StatusCreated)
	if res := br.do(http.MethodDelete, base+"/device-pairings/"+cancelled.PairingId.String(), nil); res.status != http.StatusNoContent {
		t.Fatalf("cancel = %d", res.status)
	}
	if res := deviceDo(t, srv.URL, "", http.MethodPost, "/v1/device/pairing", apigen.DevicePairingClaim{Code: cancelled.Code}); res.status != http.StatusNotFound {
		t.Fatalf("claim cancelled = %d", res.status)
	}

	// full pull in small pages; a draft stays invisible until it is published
	tok := claimed.DeviceToken
	var got pulled
	pullAll(t, srv.URL, tok, &got)
	if len(got.items)+len(got.categories)+len(got.groups) != 0 {
		t.Fatalf("draft reached the device: %+v", got)
	}
	publishMenu(t, br, a)
	got = pulled{}
	pullAll(t, srv.URL, tok, &got)
	if got.pages < 2 || got.outlet == nil || got.outlet.Id != a.outlet {
		t.Fatalf("pages %d outlet %+v", got.pages, got.outlet)
	}
	if live(got.items, func(i apigen.PullItem) bool { return i.Deleted }) != 5 || len(got.categories) != 1 || len(got.groups) != 1 {
		t.Fatalf("pulled %d items %d cats %d groups", len(got.items), len(got.categories), len(got.groups))
	}
	if it := got.items[item.Id]; it.Available || len(it.Variants) != 2 || it.Variants[1].Name != "Jumbo" {
		t.Fatalf("pulled item = %+v", it)
	}
	if m := got.staff[budi.Id]; m.Deleted || !m.ActivationPending || m.PinHash != nil {
		t.Fatalf("pulled budi = %+v", m)
	}
	if m := got.staff[ownerRow.Id]; !m.Deleted || m.Role != apigen.Owner || m.Name != "" {
		t.Fatalf("owner without outlet must be absent: %+v", m)
	}

	// activation from the device, wrong code first
	path := "/v1/device/staff/" + budi.Id.String() + "/activate"
	if res := deviceDo(t, srv.URL, tok, http.MethodPost, path, apigen.StaffPinActivation{ActivationCode: "00000000", NewPin: "482915"}); res.status != http.StatusNotFound {
		t.Fatalf("wrong code = %d %s", res.status, res.body)
	}
	if res := deviceDo(t, srv.URL, tok, http.MethodPost, path, apigen.StaffPinActivation{ActivationCode: act.Code, NewPin: "444444"}); res.status != http.StatusBadRequest {
		t.Fatalf("weak pin = %d", res.status)
	}
	if res := deviceDo(t, srv.URL, tok, http.MethodPost, path, apigen.StaffPinActivation{ActivationCode: act.Code, NewPin: "482915"}); res.status != http.StatusNoContent {
		t.Fatalf("activate = %d %s", res.status, res.body)
	}
	if res := deviceDo(t, srv.URL, tok, http.MethodPost, path, apigen.StaffPinActivation{ActivationCode: act.Code, NewPin: "482915"}); res.status != http.StatusNotFound {
		t.Fatalf("code reused = %d", res.status)
	}

	// incremental pull sees only what changed
	before := got.pages
	decode[apigen.Category](t, br.do(http.MethodPut, base+"/categories/"+coffee.Id.String(), apigen.CategoryInput{Name: "Kopi Susu", Position: 2}), http.StatusOK)
	if res := br.do(http.MethodDelete, base+"/modifier-groups/"+sugar.Id.String(), nil); res.status != http.StatusNoContent {
		t.Fatalf("delete group = %d", res.status)
	}
	publishMenu(t, br, a)
	got.items = map[uuid.UUID]apigen.PullItem{}
	pullAll(t, srv.URL, tok, &got)
	if got.pages-before != 1 {
		t.Fatalf("incremental pull took %d pages", got.pages-before)
	}
	if !got.groups[sugar.Id].Deleted || got.categories[coffee.Id].Name != "Kopi Susu" {
		t.Fatalf("incremental = %+v %+v", got.groups[sugar.Id], got.categories[coffee.Id])
	}
	if it, ok := got.items[item.Id]; !ok || len(it.ModifierGroupIds) != 0 || len(got.items) != 1 {
		t.Fatalf("item using the deleted group must come back unlinked: %+v (%d items)", it, len(got.items))
	}
	m := got.staff[budi.Id]
	if m.PinHash == nil || !pin.Verify("482915", *m.PinHash) || m.ActivationPending {
		t.Fatalf("pulled pin = %+v", m)
	}

	// deactivation removes the staff from the device; revoke stops the token
	decode[apigen.StaffMember](t, br.do(http.MethodPut, "/v1/backoffice/staff/"+budi.Id.String(), apigen.StaffUpdate{Name: "Budi", Role: apigen.Cashier, OutletIds: []uuid.UUID{a.outlet}, Active: false}), http.StatusOK)
	pullAll(t, srv.URL, tok, &got)
	if m := got.staff[budi.Id]; !m.Deleted || m.PinHash != nil || m.Role != apigen.Cashier {
		t.Fatalf("deactivated = %+v", m)
	}
	devs := decode[apigen.OutletDeviceList](t, br.do(http.MethodGet, base+"/devices", nil), http.StatusOK)
	if len(devs.Items) != 2 || devs.Items[1].LastSyncAt == nil && devs.Items[0].LastSyncAt == nil {
		t.Fatalf("devices = %+v", devs.Items)
	}
	if res := br.do(http.MethodDelete, base+"/devices/"+claimed.Device.Id.String(), nil); res.status != http.StatusNoContent {
		t.Fatalf("revoke = %d", res.status)
	}
	if res := deviceDo(t, srv.URL, tok, http.MethodGet, "/v1/device/sync/pull", nil); res.status != http.StatusForbidden {
		t.Fatalf("pull after revoke = %d", res.status)
	}
}

func TestPairingRateLimit(t *testing.T) {
	srv, _ := newServer(t)
	for i := range 11 {
		res := deviceDo(t, srv.URL, "", http.MethodPost, "/v1/device/pairing", apigen.DevicePairingClaim{Code: "ZZZZZZ"})
		want := http.StatusNotFound
		if i == 10 {
			want = http.StatusTooManyRequests
		}
		if res.status != want {
			t.Fatalf("attempt %d = %d", i+1, res.status)
		}
	}
}
