//go:build integration

package httpapi_test

import (
	"bytes"
	"context"
	"encoding/base64"
	"errors"
	"fmt"
	"image"
	"image/jpeg"
	"io"
	"log/slog"
	"net/http"
	"sync"
	"testing"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/middleearthdev/tapumi-pos/internal/apigen"
	"github.com/middleearthdev/tapumi-pos/internal/catalog"
)

func publishMenu(t *testing.T, br *browser, f fixture) apigen.Catalog {
	t.Helper()
	c := decode[apigen.Catalog](t, br.do(http.MethodPost, "/v1/backoffice/outlets/"+f.outlet.String()+"/menu/publish", nil), http.StatusOK)
	if c.HasDraft || c.PublishedAt == nil {
		t.Fatalf("after publish = %+v", c)
	}
	return c
}

func simpleItem(name string, price int64) apigen.ItemInput {
	return apigen.ItemInput{Name: name, Taxable: true, ServiceApplies: true, Variants: []apigen.VariantInput{{Price: price}}, ModifierGroupIds: []uuid.UUID{}}
}

func TestMenuDraftPublishDiscard(t *testing.T) {
	srv, pool := newServer(t)
	a := seed(t, pool, "Kopi Senja", "K1")
	b := seed(t, pool, "Roti Pagi", "K1")
	br := ownerBrowser(t, srv.URL, a)
	base := "/v1/backoffice/outlets/" + a.outlet.String()
	catalogNow := func() apigen.Catalog {
		return decode[apigen.Catalog](t, br.do(http.MethodGet, base+"/catalog", nil), http.StatusOK)
	}
	pull := func(cursor int64) apigen.SyncPull {
		p := pulled{cursor: cursor}
		pullAll(t, srv.URL, a.token, &p)
		out := apigen.SyncPull{NextCursor: p.cursor}
		for _, i := range p.items {
			out.Items = append(out.Items, i)
		}
		return out
	}

	kopi := decode[apigen.Item](t, br.do(http.MethodPost, base+"/items", simpleItem("Kopi", 10000)), http.StatusCreated)
	teh := decode[apigen.Item](t, br.do(http.MethodPost, base+"/items", simpleItem("Teh", 8000)), http.StatusCreated)
	if c := catalogNow(); !c.HasDraft || len(c.Changes.AddedItems) != 2 || c.PublishedAt != nil {
		t.Fatalf("first draft = %+v", c)
	}
	publishMenu(t, br, a)
	cursor := pull(0).NextCursor

	// a price change waits for publishing
	in := simpleItem("Kopi", 12000)
	in.Variants[0].Id = &kopi.Variants[0].Id
	decode[apigen.Item](t, br.do(http.MethodPut, base+"/items/"+kopi.Id.String(), in), http.StatusOK)
	if c := catalogNow(); len(c.Changes.UpdatedItems) != 1 || c.Changes.UpdatedItems[0] != kopi.Id || len(c.Changes.AddedItems) != 0 {
		t.Fatalf("changes = %+v", c.Changes)
	}
	if p := pull(cursor); len(p.Items) != 0 {
		t.Fatalf("draft price pulled: %+v", p.Items)
	}

	// Tidak tersedia does not wait, and does not carry the draft price along
	decode[apigen.Item](t, br.do(http.MethodPut, base+"/items/"+kopi.Id.String()+"/availability", apigen.ItemAvailability{Available: false}), http.StatusOK)
	p := pull(cursor)
	if len(p.Items) != 1 || p.Items[0].Available || p.Items[0].Variants[0].Price != 10000 {
		t.Fatalf("availability pull = %+v", p.Items)
	}
	cursor = p.NextCursor

	// publishing sends only the changed item, with the same Varian id and still unavailable
	publishMenu(t, br, a)
	p = pull(cursor)
	if len(p.Items) != 1 || p.Items[0].Id != kopi.Id || p.Items[0].Available || p.Items[0].Variants[0].Price != 12000 || p.Items[0].Variants[0].Id != kopi.Variants[0].Id {
		t.Fatalf("published pull = %+v", p.Items)
	}
	cursor = p.NextCursor

	// saving the published value again leaves no draft
	in.Name = "Kopi Hitam"
	decode[apigen.Item](t, br.do(http.MethodPut, base+"/items/"+kopi.Id.String(), in), http.StatusOK)
	in.Name = "Kopi"
	decode[apigen.Item](t, br.do(http.MethodPut, base+"/items/"+kopi.Id.String(), in), http.StatusOK)
	if c := catalogNow(); c.HasDraft {
		t.Fatalf("reverted edit still counts: %+v", c.Changes)
	}

	// discard brings the deleted item back
	if res := br.do(http.MethodDelete, base+"/items/"+teh.Id.String(), nil); res.status != http.StatusNoContent {
		t.Fatalf("delete = %d", res.status)
	}
	if c := catalogNow(); len(c.Changes.RemovedItems) != 1 || c.Changes.RemovedItems[0] != "Teh" {
		t.Fatalf("removed = %+v", c.Changes)
	}
	if c := decode[apigen.Catalog](t, br.do(http.MethodDelete, base+"/menu/draft", nil), http.StatusOK); c.HasDraft || len(c.Items) != 2 {
		t.Fatalf("discard = %+v", c)
	}

	// a published delete is a tombstone; an empty menu is refused
	br.do(http.MethodDelete, base+"/items/"+teh.Id.String(), nil)
	publishMenu(t, br, a)
	if p := pull(cursor); len(p.Items) != 1 || !p.Items[0].Deleted {
		t.Fatalf("tombstone = %+v", p.Items)
	}
	br.do(http.MethodDelete, base+"/items/"+kopi.Id.String(), nil)
	if p := decode[apigen.Problem](t, br.do(http.MethodPost, base+"/menu/publish", nil), http.StatusConflict); p.Code != "menu_empty" {
		t.Fatalf("empty menu = %+v", p)
	}

	// another merchant reaches neither
	other := ownerBrowser(t, srv.URL, b)
	for _, r := range [][2]string{{http.MethodPost, "/menu/publish"}, {http.MethodDelete, "/menu/draft"}} {
		if res := other.do(r[0], base+r[1], nil); res.status != http.StatusNotFound {
			t.Fatalf("foreign %s = %d", r[1], res.status)
		}
	}
}

func TestParallelMenuEditsKeepAll(t *testing.T) {
	srv, pool := newServer(t)
	a := seed(t, pool, "Kopi Senja", "K1")
	br := ownerBrowser(t, srv.URL, a)
	base := "/v1/backoffice/outlets/" + a.outlet.String()
	var wg sync.WaitGroup
	for i := range 12 {
		wg.Go(func() {
			if res := br.do(http.MethodPost, base+"/items", simpleItem(fmt.Sprintf("Item %d", i), 1000)); res.status != http.StatusCreated {
				t.Errorf("create = %d %s", res.status, res.body)
			}
		})
	}
	wg.Wait()
	if c := decode[apigen.Catalog](t, br.do(http.MethodGet, base+"/catalog", nil), http.StatusOK); len(c.Items) != 12 {
		t.Fatalf("%d of 12 items survived", len(c.Items))
	}
}

type fakeExtractor struct {
	menu  catalog.PhotoMenu
	err   error
	calls int
}

func (f *fakeExtractor) Extract(context.Context, [][]byte) (catalog.PhotoMenu, catalog.Usage, error) {
	f.calls++
	return f.menu, catalog.Usage{Model: "test", InputTokens: 100, OutputTokens: 10}, f.err
}

func photo(t *testing.T, w, h int) string {
	t.Helper()
	var b bytes.Buffer
	if err := jpeg.Encode(&b, image.NewRGBA(image.Rect(0, 0, w, h)), nil); err != nil {
		t.Fatal(err)
	}
	return base64.StdEncoding.EncodeToString(b.Bytes())
}

func photosLeft(t *testing.T, pool *pgxpool.Pool) int {
	t.Helper()
	var n int
	if err := pool.QueryRow(context.Background(), "SELECT count(*) FROM menu_import_photos").Scan(&n); err != nil {
		t.Fatal(err)
	}
	return n
}

func TestMenuImportGoesToDraft(t *testing.T) {
	srv, pool := newServer(t)
	ctx := context.Background()
	a := seed(t, pool, "Kopi Senja", "K1")
	b := seed(t, pool, "Roti Pagi", "K1")
	br := ownerBrowser(t, srv.URL, a)
	base := "/v1/backoffice/outlets/" + a.outlet.String()
	cat := decode[apigen.Category](t, br.do(http.MethodPost, base+"/categories", apigen.CategoryInput{Name: "Kopi"}), http.StatusCreated)
	existing := simpleItem("Americano", 20000)
	existing.CategoryId = &cat.Id
	decode[apigen.Item](t, br.do(http.MethodPost, base+"/items", existing), http.StatusCreated)
	publishMenu(t, br, a)

	start := func(want int, photos ...string) reply {
		t.Helper()
		res := br.do(http.MethodPost, base+"/menu-imports", apigen.MenuImportInput{Photos: photos})
		if res.status != want {
			t.Fatalf("start = %d, want %d: %s", res.status, want, res.body)
		}
		return res
	}
	start(http.StatusBadRequest)
	start(http.StatusBadRequest, base64.StdEncoding.EncodeToString([]byte("not a photo")))
	start(http.StatusBadRequest, photo(t, 2049, 10))

	imp := decode[apigen.MenuImport](t, start(http.StatusAccepted, photo(t, 20, 20), photo(t, 20, 30)), http.StatusAccepted)
	if imp.Status != apigen.ImportPending || photosLeft(t, pool) != 2 {
		t.Fatalf("queued = %+v", imp)
	}
	var queued int
	if err := pool.QueryRow(ctx, "SELECT count(*) FROM river_job WHERE kind = 'catalog.menu_import' AND args->>'importId' = $1", imp.Id.String()).Scan(&queued); err != nil || queued != 1 {
		t.Fatalf("jobs = %d %v", queued, err)
	}
	status := func(id uuid.UUID) apigen.MenuImport {
		return decode[apigen.MenuImport](t, br.do(http.MethodGet, base+"/menu-imports/"+id.String(), nil), http.StatusOK)
	}
	if res := ownerBrowser(t, srv.URL, b).do(http.MethodGet, "/v1/backoffice/outlets/"+b.outlet.String()+"/menu-imports/"+imp.Id.String(), nil); res.status != http.StatusNotFound {
		t.Fatalf("foreign import = %d", res.status)
	}

	reader := &fakeExtractor{err: errors.New("busy")}
	worker := &catalog.Importer{Pool: pool, Log: slog.New(slog.NewTextHandler(io.Discard, nil)), Extractor: reader}
	if err := worker.Run(ctx, imp.Id, false); err == nil || photosLeft(t, pool) != 2 {
		t.Fatalf("a retry must keep the photos: %v", err)
	}
	reader.err = nil
	reader.menu = catalog.PhotoMenu{Categories: []catalog.PhotoCategory{
		{Name: "KOPI", Items: []catalog.PhotoItem{
			{Name: "americano", Variants: []catalog.PhotoVariant{{Price: 1}}},
			{Name: "Latte", Variants: []catalog.PhotoVariant{{Name: "Panas", Price: 25000}, {Name: "Dingin", Price: 28000}}},
			{Name: "Tanpa harga", Variants: []catalog.PhotoVariant{{Price: 0}}},
		}},
		{Name: "Roti", Items: []catalog.PhotoItem{{Name: "Croissant", Variants: []catalog.PhotoVariant{{Price: 23000}}}}},
	}}
	// a job that runs twice must not add items twice
	for range 2 {
		if err := worker.Run(ctx, imp.Id, true); err != nil {
			t.Fatal(err)
		}
	}
	if s := status(imp.Id); s.Status != apigen.ImportSucceeded || s.ItemCount != 2 || s.SkippedCount != 1 || s.DroppedCount != 1 || photosLeft(t, pool) != 0 || reader.calls != 2 {
		t.Fatalf("done = %+v, %d calls", s, reader.calls)
	}
	var tokens int64
	if err := pool.QueryRow(ctx, "SELECT input_tokens FROM menu_imports WHERE id = $1", imp.Id).Scan(&tokens); err != nil || tokens != 200 {
		t.Fatalf("failed calls are billed too: %d %v", tokens, err)
	}
	c := decode[apigen.Catalog](t, br.do(http.MethodGet, base+"/catalog", nil), http.StatusOK)
	if !c.PhotoImport || len(c.Changes.AddedItems) != 2 || len(c.Categories) != 2 || len(c.Items) != 3 {
		t.Fatalf("draft = %+v", c)
	}
	var got pulled
	pullAll(t, srv.URL, a.token, &got)
	if len(got.items) != 1 {
		t.Fatalf("import reached the device before publishing: %d items", len(got.items))
	}

	// nothing readable, then a last attempt that fails: photos go, the owner sees why
	reader.menu = catalog.PhotoMenu{}
	for _, err := range []error{nil, errors.New("busy")} {
		reader.err = err
		failed := decode[apigen.MenuImport](t, start(http.StatusAccepted, photo(t, 20, 20)), http.StatusAccepted)
		if err := worker.Run(ctx, failed.Id, true); err != nil {
			t.Fatal(err)
		}
		if s := status(failed.Id); s.Status != apigen.ImportFailed || s.Error == nil || photosLeft(t, pool) != 0 {
			t.Fatalf("failed = %+v", s)
		}
	}
	// invalid photos count too, so 6 of 10 are used
	for range 4 {
		start(http.StatusAccepted, photo(t, 20, 20))
	}
	start(http.StatusTooManyRequests, photo(t, 20, 20))
}
