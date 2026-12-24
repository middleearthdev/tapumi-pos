// Package sync serves device pulls of master data (docs/OFFLINE_SYNC.md → Pull).
package sync

import (
	"context"
	"errors"
	"math"

	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/middleearthdev/tapumi-pos/internal/catalog"
	"github.com/middleearthdev/tapumi-pos/internal/core/db"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
	"github.com/middleearthdev/tapumi-pos/internal/device"
	"github.com/middleearthdev/tapumi-pos/internal/staff"
)

// PageSize caps each kind of row in one pull page.
const PageSize = 500

// Page is one pull response.
type Page struct {
	NextCursor int64
	HasMore    bool
	Outlet     *dbq.Outlet
	Categories []catalog.Category
	Items      []catalog.Item
	Groups     []catalog.Group
	Presets    []catalog.Preset
	Staff      []staff.Pulled
}

// Service builds pull pages.
type Service struct {
	Pool    *pgxpool.Pool
	Staff   *staff.Service
	Devices *device.Service
	// Limit overrides PageSize in tests.
	Limit int32
}

// Pull returns master data of the device's outlet changed after cursor.
func (s *Service) Pull(ctx context.Context, d device.Device, cursor int64) (Page, error) {
	if cursor < 0 {
		return Page{}, errors.New("sync: negative cursor")
	}
	limit := s.Limit
	if limit <= 0 {
		limit = PageSize
	}
	var p Page
	err := db.InMerchantTx(ctx, s.Pool, func(q *dbq.Queries) error {
		cat, err := catalog.ChangesAfter(ctx, q, d.OutletID, cursor, limit)
		if err != nil {
			return err
		}
		st, err := s.Staff.ChangesAfter(ctx, q, d.OutletID, cursor, limit)
		if err != nil {
			return err
		}
		stSeqs := make([]int64, len(st))
		for i, r := range st {
			stSeqs[i] = r.Seq
		}
		// a kind cut at the limit bounds the page so no row below the next cursor is skipped
		bound := int64(math.MaxInt64)
		for _, seqs := range [][]int64{cat.CategorySeqs, cat.ItemSeqs, cat.GroupSeqs, cat.PresetSeqs, stSeqs} {
			if len(seqs) == int(limit) && seqs[len(seqs)-1] < bound {
				bound = seqs[len(seqs)-1]
			}
		}
		p.HasMore = bound != math.MaxInt64
		next := cursor
		keep := func(seq int64) bool {
			if seq > bound {
				return false
			}
			next = max(next, seq)
			return true
		}
		for i, c := range cat.Categories {
			if keep(cat.CategorySeqs[i]) {
				p.Categories = append(p.Categories, c)
			}
		}
		for i, it := range cat.Items {
			if keep(cat.ItemSeqs[i]) {
				p.Items = append(p.Items, it)
			}
		}
		for i, g := range cat.Groups {
			if keep(cat.GroupSeqs[i]) {
				p.Groups = append(p.Groups, g)
			}
		}
		for i, d := range cat.Presets {
			if keep(cat.PresetSeqs[i]) {
				p.Presets = append(p.Presets, d)
			}
		}
		for _, r := range st {
			if keep(r.Seq) {
				p.Staff = append(p.Staff, r)
			}
		}
		outlets, err := q.GetOutletIfChanged(ctx, dbq.GetOutletIfChangedParams{ID: d.OutletID, After: cursor})
		if err != nil {
			return err
		}
		if len(outlets) == 1 && keep(outlets[0].ChangeSeq) {
			p.Outlet = &outlets[0]
		}
		p.NextCursor = next
		return s.Devices.MarkSynced(ctx, q, d.ID)
	})
	return p, err
}
