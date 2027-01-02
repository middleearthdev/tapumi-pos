//go:build integration

package httpapi_test

import (
	"bytes"
	"context"
	"encoding/base64"
	"fmt"
	"image"
	"image/png"
	"net/http"
	"strings"
	"testing"
	"time"

	"github.com/google/uuid"

	"github.com/middleearthdev/tapumi-pos/internal/apigen"
	"github.com/middleearthdev/tapumi-pos/internal/core/ids"
)

func pngBase64(t *testing.T, w, h int) string {
	t.Helper()
	var b bytes.Buffer
	if err := png.Encode(&b, image.NewGray(image.Rect(0, 0, w, h))); err != nil {
		t.Fatal(err)
	}
	return base64.StdEncoding.EncodeToString(b.Bytes())
}

func TestOutletImagesReachOnlyTheirOwnDevices(t *testing.T) {
	srv, pool := newServer(t)
	a := seed(t, pool, "Kopi Senja", "K1")
	b := seed(t, pool, "Roti Pagi", "K1")
	owner := ownerBrowser(t, srv.URL, a)
	path := func(f fixture, kind string) string {
		return "/v1/backoffice/outlets/" + f.outlet.String() + "/images/" + kind
	}
	pull := func(cursor int64) apigen.SyncPull {
		return decode[apigen.SyncPull](t, get(t, fmt.Sprintf("%s/v1/device/sync/pull?cursor=%d", srv.URL, cursor), a.token), http.StatusOK)
	}
	cursor := pull(0).NextCursor
	img := apigen.OutletImageInput{Data: pngBase64(t, 300, 300)}

	saved := decode[apigen.OutletSettings](t, owner.do(http.MethodPut, path(a, "qris"), img), http.StatusOK)
	if saved.QrisImageHash == nil || len(*saved.QrisImageHash) != 64 || *saved.LogoImageHash != "" {
		t.Fatalf("hashes = %v %v", saved.QrisImageHash, saved.LogoImageHash)
	}
	page := pull(cursor)
	if page.Outlet == nil || *page.Outlet.QrisImageHash != *saved.QrisImageHash {
		t.Fatalf("a new image must send the outlet to devices: %+v", page.Outlet)
	}
	got := decode[apigen.OutletImage](t, get(t, srv.URL+"/v1/device/images/qris", a.token), http.StatusOK)
	if got.Data != img.Data || got.ContentType != "image/png" || got.Hash != *saved.QrisImageHash {
		t.Fatalf("device image = %s %s", got.ContentType, got.Hash)
	}

	for name, res := range map[string]reply{
		"other device":       get(t, srv.URL+"/v1/device/images/qris", b.token),
		"missing logo":       get(t, srv.URL+"/v1/device/images/logo", a.token),
		"unknown kind":       get(t, srv.URL+"/v1/device/images/menu", a.token),
		"other outlet read":  owner.do(http.MethodGet, path(b, "qris"), nil),
		"other outlet write": owner.do(http.MethodPut, path(b, "qris"), img),
		"other outlet del":   owner.do(http.MethodDelete, path(b, "qris"), nil),
	} {
		if res.status != http.StatusNotFound {
			t.Errorf("%s = %d %s", name, res.status, res.body)
		}
	}
	for _, data := range []string{"", "%%%", base64.StdEncoding.EncodeToString([]byte("<svg/>")), pngBase64(t, 2001, 1)} {
		if res := owner.do(http.MethodPut, path(a, "logo"), apigen.OutletImageInput{Data: data}); res.status != http.StatusBadRequest {
			t.Errorf("bad image = %d", res.status)
		}
	}

	gone := decode[apigen.OutletSettings](t, owner.do(http.MethodDelete, path(a, "qris"), nil), http.StatusOK)
	if *gone.QrisImageHash != "" {
		t.Fatalf("hash after delete = %q", *gone.QrisImageHash)
	}
	if res := get(t, srv.URL+"/v1/device/images/qris", a.token); res.status != http.StatusNotFound {
		t.Fatalf("deleted image = %d", res.status)
	}
}

func TestPinPerTransactionKeepsItsValueWhenOmitted(t *testing.T) {
	srv, pool := newServer(t)
	a := seed(t, pool, "Kopi Senja", "K1")
	owner := ownerBrowser(t, srv.URL, a)
	path := "/v1/backoffice/outlets/" + a.outlet.String()
	cur := decode[apigen.OutletSettings](t, owner.do(http.MethodGet, path, nil), http.StatusOK)
	if *cur.PinPerTransaction {
		t.Fatal("off by default")
	}
	in, on := settingsInput(cur), true
	in.PinPerTransaction = &on
	if s := decode[apigen.OutletSettings](t, owner.do(http.MethodPut, path, in), http.StatusOK); !*s.PinPerTransaction {
		t.Fatal("not saved")
	}
	in.PinPerTransaction = nil
	if s := decode[apigen.OutletSettings](t, owner.do(http.MethodPut, path, in), http.StatusOK); !*s.PinPerTransaction {
		t.Fatal("an older client must not switch it off")
	}
}

func TestReceiptItemLayoutReachesTheDevice(t *testing.T) {
	srv, pool := newServer(t)
	a := seed(t, pool, "Kopi Uji", "K1")
	owner := ownerBrowser(t, srv.URL, a)
	path := "/v1/backoffice/outlets/" + a.outlet.String()
	cur := decode[apigen.OutletSettings](t, owner.do(http.MethodGet, path, nil), http.StatusOK)
	if *cur.ReceiptItemLayout != "compact" {
		t.Fatalf("default = %s", *cur.ReceiptItemLayout)
	}
	in, layout := settingsInput(cur), apigen.ReceiptItemLayout("detailed")
	in.ReceiptItemLayout = &layout
	decode[apigen.OutletSettings](t, owner.do(http.MethodPut, path, in), http.StatusOK)
	in.ReceiptItemLayout = nil
	if s := decode[apigen.OutletSettings](t, owner.do(http.MethodPut, path, in), http.StatusOK); *s.ReceiptItemLayout != "detailed" {
		t.Fatal("an older client must not reset it")
	}
	pulled := get(t, srv.URL+"/v1/device/sync/pull?cursor=0", a.token)
	if pulled.status != http.StatusOK || !strings.Contains(string(pulled.body), `"receiptItemLayout":"detailed"`) {
		t.Fatalf("pull = %d %s", pulled.status, pulled.body)
	}
	layout = "fancy"
	in.ReceiptItemLayout = &layout
	if res := owner.do(http.MethodPut, path, in); res.status != http.StatusBadRequest {
		t.Fatalf("unknown layout = %d", res.status)
	}
}

func TestPinLockoutIsReportedToTheOwner(t *testing.T) {
	srv, pool := newServer(t)
	a := seed(t, pool, "Kopi Senja", "K1")
	owner := ownerBrowser(t, srv.URL, a)
	staffList := func() []apigen.StaffMember {
		return decode[apigen.StaffList](t, owner.do(http.MethodGet, "/v1/backoffice/staff", nil), http.StatusOK).Items
	}
	who := staffList()[0]
	if who.LastPinLockout != nil {
		t.Fatal("no lockout yet")
	}
	item := func(deviceID uuid.UUID, at time.Time) apigen.SyncPushItem {
		return apigen.SyncPushItem{Id: ids.New(), Entity: apigen.PushEntityPinLockout, PinLockout: &apigen.PushPinLockout{
			Id: ids.New(), OutletId: a.outlet, DeviceId: deviceID, StaffId: who.Id,
			OccurredAtMillis: ms(at), LockedUntilMillis: ms(at.Add(15 * time.Minute)),
		}}
	}
	at := time.Now().Add(-time.Hour).UTC().Truncate(time.Millisecond)
	recent := item(a.device, at)
	wantStatus(t, push(t, srv.URL, a, recent, item(a.device, at.Add(-30*24*time.Hour)), item(ids.New(), at)),
		apigen.Accepted, apigen.Accepted, apigen.Rejected)
	wantStatus(t, push(t, srv.URL, a, recent), apigen.Duplicate)
	got := staffList()[0].LastPinLockout
	if got == nil || !got.OccurredAt.Equal(at) || got.DeviceName != "Kasir 1" {
		t.Fatalf("lockout = %+v", got)
	}
	if _, err := pool.Exec(context.Background(), "UPDATE pin_lockouts SET occurred_at = now() - interval '8 days'"); err != nil {
		t.Fatal(err)
	}
	if staffList()[0].LastPinLockout != nil {
		t.Fatal("lockouts older than a week are not shown")
	}
}

func TestSyncRateLimitIsPerDevice(t *testing.T) {
	srv, pool := newServer(t)
	a := seed(t, pool, "Kopi Senja", "K1")
	b := seed(t, pool, "Roti Pagi", "K1")
	limited := 0
	// more than two windows of 120, so a window edge in the middle cannot hide the limit
	for range 241 {
		res := get(t, srv.URL+"/v1/device/sync/pull", a.token)
		switch res.status {
		case http.StatusOK:
		case http.StatusTooManyRequests:
			limited++
		default:
			t.Fatalf("pull = %d %s", res.status, res.body)
		}
	}
	if limited == 0 {
		t.Fatal("241 pulls in a row must hit the limit")
	}
	res := deviceDo(t, srv.URL, a.token, http.MethodPost, "/v1/device/sync/push",
		apigen.SyncPushRequest{Items: []apigen.SyncPushItem{shiftItem(a, ids.New(), ids.New(), false)}})
	if res.status != http.StatusTooManyRequests {
		t.Fatalf("push shares the limit with pull, got %d", res.status)
	}
	if res := get(t, srv.URL+"/v1/device/sync/pull", b.token); res.status != http.StatusOK {
		t.Fatalf("another device = %d", res.status)
	}
}
