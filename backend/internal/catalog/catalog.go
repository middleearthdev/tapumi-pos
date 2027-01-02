// Package catalog owns categories, items with Varian, and Tambahan groups per outlet (docs/ORDERS.md → Baris pesanan).
package catalog

import (
	"context"
	"errors"
	"fmt"
	"slices"
	"strings"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/middleearthdev/tapumi-pos/internal/core/db"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
	"github.com/middleearthdev/tapumi-pos/internal/core/ids"
	"github.com/middleearthdev/tapumi-pos/internal/core/validate"
)

// ErrNotFound covers missing, deleted and other merchants' rows (RLS).
var ErrNotFound = errors.New("catalog: not found")

// MaxPrice is a sanity cap per Varian or Tambahan, Rp100.000.000.
const MaxPrice int64 = 100_000_000

// Category groups items on the register; the JSON names are the stored draft format.
type Category struct {
	ID       uuid.UUID `json:"id"`
	Name     string    `json:"name"`
	Position int       `json:"position"`
	Deleted  bool      `json:"-"`
}

// Variant is one sellable price of an item; an item without Varian has one with an empty name.
type Variant struct {
	ID    uuid.UUID `json:"id"`
	Name  string    `json:"name"`
	Price int64     `json:"price"`
}

// Item is an item with its Varian and linked Tambahan groups.
type Item struct {
	ID             uuid.UUID   `json:"id"`
	CategoryID     *uuid.UUID  `json:"categoryId,omitempty"`
	Name           string      `json:"name"`
	Description    string      `json:"description"`
	SKU            string      `json:"sku"`
	Barcode        string      `json:"barcode"`
	Taxable        bool        `json:"taxable"`
	ServiceApplies bool        `json:"serviceApplies"`
	Position       int         `json:"position"`
	Available      bool        `json:"available"`
	Variants       []Variant   `json:"variants"`
	GroupIDs       []uuid.UUID `json:"groupIds"`
	Deleted        bool        `json:"-"`
}

// VariantInput keeps an existing Varian when ID belongs to the item.
type VariantInput struct {
	ID    *uuid.UUID
	Name  string
	Price int64
}

// ItemInput is what the backoffice sends for an item.
type ItemInput struct {
	CategoryID     *uuid.UUID
	Name           string
	Description    string
	SKU            string
	Barcode        string
	Taxable        bool
	ServiceApplies bool
	Position       int
	Variants       []VariantInput
	GroupIDs       []uuid.UUID
}

// Modifier is one Tambahan option.
type Modifier struct {
	ID        uuid.UUID `json:"id"`
	Name      string    `json:"name"`
	Price     int64     `json:"price"`
	Available bool      `json:"available"`
}

// ModifierInput keeps an existing option when ID belongs to the group.
type ModifierInput struct {
	ID        *uuid.UUID
	Name      string
	Price     int64
	Available bool
}

// Group is a Tambahan group with min/max choices.
type Group struct {
	ID        uuid.UUID  `json:"id"`
	Name      string     `json:"name"`
	MinSelect int        `json:"minSelect"`
	MaxSelect int        `json:"maxSelect"`
	Position  int        `json:"position"`
	Modifiers []Modifier `json:"modifiers"`
	Deleted   bool       `json:"-"`
}

// GroupInput is what the backoffice sends for a Tambahan group.
type GroupInput struct {
	Name      string
	MinSelect int
	MaxSelect int
	Position  int
	Modifiers []ModifierInput
}

// Catalog is the menu of one outlet as the owner edits it: the draft when there is one, else the published menu.
type Catalog struct {
	Content
	Presets []Preset
	// Diff is what publishing would change.
	Diff        Diff
	PublishedAt *time.Time
}

// Service reads and writes the catalog inside the request merchant.
type Service struct{ pool *pgxpool.Pool }

// NewService returns a catalog service.
func NewService(pool *pgxpool.Pool) *Service { return &Service{pool: pool} }

func (s *Service) tx(ctx context.Context, fn func(q *dbq.Queries) error) error {
	err := db.InMerchantTx(ctx, s.pool, fn)
	if errors.Is(err, pgx.ErrNoRows) {
		return ErrNotFound
	}
	return err
}

func outletExists(ctx context.Context, q *dbq.Queries, outletID uuid.UUID) error {
	if _, err := q.GetOutlet(ctx, outletID); err != nil {
		return err
	}
	return nil
}

// Get returns the menu being edited and the live discounts.
func (s *Service) Get(ctx context.Context, outletID uuid.UUID) (Catalog, error) {
	var c Catalog
	err := s.tx(ctx, func(q *dbq.Queries) error {
		var err error
		c, err = get(ctx, q, outletID)
		return err
	})
	return c, err
}

func get(ctx context.Context, q *dbq.Queries, outletID uuid.UUID) (Catalog, error) {
	m, err := loadMenu(ctx, q, outletID)
	if err != nil {
		return Catalog{}, err
	}
	c := Catalog{Content: m.draft, Diff: diff(m.live, m.draft), PublishedAt: m.publishedAt}
	c.sort()
	presets, err := q.ListDiscountPresets(ctx, outletID)
	for _, r := range presets {
		c.Presets = append(c.Presets, presetFrom(r))
	}
	return c, err
}

func categoryFrom(r dbq.Category) Category {
	return Category{ID: r.ID, Name: r.Name, Position: int(r.Position), Deleted: r.DeletedAt != nil}
}

func withChildren(ctx context.Context, q *dbq.Queries, rows []dbq.Item) ([]Item, error) {
	itemIDs := make([]uuid.UUID, len(rows))
	for i, r := range rows {
		itemIDs[i] = r.ID
	}
	variants, err := q.ListVariantsForItems(ctx, itemIDs)
	if err != nil {
		return nil, err
	}
	links, err := q.ListItemGroupsForItems(ctx, itemIDs)
	if err != nil {
		return nil, err
	}
	vs := map[uuid.UUID][]Variant{}
	for _, v := range variants {
		vs[v.ItemID] = append(vs[v.ItemID], Variant{ID: v.ID, Name: v.Name, Price: v.Price})
	}
	gs := map[uuid.UUID][]uuid.UUID{}
	for _, l := range links {
		gs[l.ItemID] = append(gs[l.ItemID], l.GroupID)
	}
	out := make([]Item, len(rows))
	for i, r := range rows {
		out[i] = Item{
			ID: r.ID, CategoryID: fromNull(r.CategoryID), Name: r.Name, Description: r.Description, SKU: r.Sku, Barcode: r.Barcode,
			Taxable: r.Taxable, ServiceApplies: r.ServiceApplies, Position: int(r.Position), Available: r.Available,
			Variants: nonNil(vs[r.ID]), GroupIDs: nonNil(gs[r.ID]), Deleted: r.DeletedAt != nil,
		}
	}
	return out, nil
}

func groupsWithModifiers(ctx context.Context, q *dbq.Queries, rows []dbq.ModifierGroup) ([]Group, error) {
	groupIDs := make([]uuid.UUID, len(rows))
	for i, r := range rows {
		groupIDs[i] = r.ID
	}
	mods, err := q.ListModifiersForGroups(ctx, groupIDs)
	if err != nil {
		return nil, err
	}
	ms := map[uuid.UUID][]Modifier{}
	for _, m := range mods {
		ms[m.GroupID] = append(ms[m.GroupID], Modifier{ID: m.ID, Name: m.Name, Price: m.Price, Available: m.Available})
	}
	out := make([]Group, len(rows))
	for i, r := range rows {
		out[i] = Group{
			ID: r.ID, Name: r.Name, MinSelect: int(r.MinSelect), MaxSelect: int(r.MaxSelect), Position: int(r.Position),
			Modifiers: nonNil(ms[r.ID]), Deleted: r.DeletedAt != nil,
		}
	}
	return out, nil
}

func nonNil[T any](s []T) []T {
	if s == nil {
		return []T{}
	}
	return s
}

// SaveCategory creates (id nil) or updates a category in the draft.
func (s *Service) SaveCategory(ctx context.Context, outletID uuid.UUID, id *uuid.UUID, name string, position int) (Category, error) {
	name = strings.TrimSpace(name)
	var c validate.Collector
	c.Text("name", name, 1, 50)
	if err := c.Err(); err != nil {
		return Category{}, err
	}
	out := Category{ID: ids.New(), Name: name, Position: position}
	err := s.edit(ctx, outletID, func(m *Content) error {
		if id == nil {
			m.Categories = append(m.Categories, out)
			return nil
		}
		i := m.category(*id)
		if i < 0 {
			return ErrNotFound
		}
		out.ID = *id
		m.Categories[i] = out
		return nil
	})
	return out, err
}

// DeleteCategory removes a category from the draft; its items stay without a category.
func (s *Service) DeleteCategory(ctx context.Context, outletID, id uuid.UUID) error {
	return s.edit(ctx, outletID, func(m *Content) error {
		i := m.category(id)
		if i < 0 {
			return ErrNotFound
		}
		m.Categories = slices.Delete(m.Categories, i, i+1)
		for j := range m.Items {
			if c := m.Items[j].CategoryID; c != nil && *c == id {
				m.Items[j].CategoryID = nil
			}
		}
		return nil
	})
}

// normalizeItem trims text and checks every rule that needs no database.
func normalizeItem(in ItemInput) (ItemInput, error) {
	in.Name = strings.TrimSpace(in.Name)
	in.Description = strings.TrimSpace(in.Description)
	in.SKU = strings.TrimSpace(in.SKU)
	in.Barcode = strings.TrimSpace(in.Barcode)
	var c validate.Collector
	c.Text("name", in.Name, 1, 80)
	c.Text("description", in.Description, 0, 300)
	c.Text("sku", in.SKU, 0, 40)
	c.Text("barcode", in.Barcode, 0, 40)
	switch {
	case len(in.Variants) == 0:
		c.Add("variants", "Minimal satu harga.")
	case len(in.Variants) > 20:
		c.Add("variants", "Maksimal 20 Varian.")
	}
	seen := map[string]bool{}
	for i := range in.Variants {
		v := &in.Variants[i]
		v.Name = strings.TrimSpace(v.Name)
		f := fmt.Sprintf("variants[%d]", i)
		if len(in.Variants) > 1 {
			c.Text(f+".name", v.Name, 1, 40)
			key := strings.ToLower(v.Name)
			if v.Name != "" && seen[key] {
				c.Add(f+".name", "Nama Varian sudah dipakai.")
			}
			seen[key] = true
		} else {
			c.Text(f+".name", v.Name, 0, 40)
		}
		if v.Price < 0 || v.Price > MaxPrice {
			c.Add(f+".price", "Harga Rp0 sampai Rp100.000.000.")
		}
	}
	if len(in.GroupIDs) > 20 {
		c.Add("modifierGroupIds", "Maksimal 20 grup Tambahan.")
	}
	dup := map[uuid.UUID]bool{}
	for _, g := range in.GroupIDs {
		if dup[g] {
			c.Add("modifierGroupIds", "Grup Tambahan dipilih dua kali.")
		}
		dup[g] = true
	}
	return in, c.Err()
}

// SaveItem creates (id nil) or replaces an item in the draft; Varian ids of the item are kept so reports stay grouped.
func (s *Service) SaveItem(ctx context.Context, outletID uuid.UUID, id *uuid.UUID, in ItemInput) (Item, error) {
	in, err := normalizeItem(in)
	if err != nil {
		return Item{}, err
	}
	var out Item
	err = s.edit(ctx, outletID, func(m *Content) error {
		var c validate.Collector
		if in.CategoryID != nil && m.category(*in.CategoryID) < 0 {
			c.Add("categoryId", "Kategori tidak ditemukan.")
		}
		for _, g := range in.GroupIDs {
			if m.group(g) < 0 {
				c.Add("modifierGroupIds", "Grup Tambahan tidak ditemukan.")
			}
		}
		if err := c.Err(); err != nil {
			return err
		}
		out = Item{
			ID: ids.New(), CategoryID: in.CategoryID, Name: in.Name, Description: in.Description, SKU: in.SKU, Barcode: in.Barcode,
			Taxable: in.Taxable, ServiceApplies: in.ServiceApplies, Position: in.Position, Available: true, GroupIDs: nonNil(in.GroupIDs),
		}
		existing := map[uuid.UUID]bool{}
		at := -1
		if id != nil {
			if at = m.item(*id); at < 0 {
				return ErrNotFound
			}
			out.ID, out.Available = *id, m.Items[at].Available
			for _, v := range m.Items[at].Variants {
				existing[v.ID] = true
			}
		}
		for _, v := range in.Variants {
			vid := ids.New()
			if v.ID != nil && existing[*v.ID] {
				vid = *v.ID
				delete(existing, vid)
			}
			out.Variants = append(out.Variants, Variant{ID: vid, Name: v.Name, Price: v.Price})
		}
		if at < 0 {
			m.Items = append(m.Items, out)
		} else {
			m.Items[at] = out
		}
		return nil
	})
	return out, err
}

// SetAvailable marks an item available or "Tidak tersedia"; a published item changes at once, outside the draft.
func (s *Service) SetAvailable(ctx context.Context, outletID, id uuid.UUID, available bool) (Item, error) {
	var out Item
	err := s.edit(ctx, outletID, func(m *Content) error {
		i := m.item(id)
		if i < 0 {
			return ErrNotFound
		}
		m.Items[i].Available = available
		out = m.Items[i]
		return nil
	}, func(ctx context.Context, q *dbq.Queries) error {
		_, err := q.SetItemAvailable(ctx, dbq.SetItemAvailableParams{ID: id, OutletID: outletID, Available: available})
		if errors.Is(err, pgx.ErrNoRows) {
			// not published yet: the draft carries it
			return nil
		}
		return err
	})
	return out, err
}

// DeleteItem removes an item from the draft; past orders keep their snapshot.
func (s *Service) DeleteItem(ctx context.Context, outletID, id uuid.UUID) error {
	return s.edit(ctx, outletID, func(m *Content) error {
		i := m.item(id)
		if i < 0 {
			return ErrNotFound
		}
		m.Items = slices.Delete(m.Items, i, i+1)
		return nil
	})
}

func normalizeGroup(in GroupInput) (GroupInput, error) {
	in.Name = strings.TrimSpace(in.Name)
	var c validate.Collector
	c.Text("name", in.Name, 1, 50)
	n := len(in.Modifiers)
	switch {
	case n == 0:
		c.Add("modifiers", "Minimal satu pilihan.")
	case n > 30:
		c.Add("modifiers", "Maksimal 30 pilihan.")
	}
	if in.MinSelect < 0 || in.MinSelect > 20 {
		c.Add("minSelect", "Minimal pilihan 0–20.")
	}
	if in.MaxSelect < 1 || in.MaxSelect > 20 {
		c.Add("maxSelect", "Maksimal pilihan 1–20.")
	} else if in.MaxSelect < in.MinSelect {
		c.Add("maxSelect", "Maksimal tidak boleh lebih kecil dari minimal.")
	}
	if n > 0 && in.MinSelect > n {
		c.Add("minSelect", "Minimal pilihan melebihi jumlah pilihan.")
	}
	seen := map[string]bool{}
	for i := range in.Modifiers {
		m := &in.Modifiers[i]
		m.Name = strings.TrimSpace(m.Name)
		f := fmt.Sprintf("modifiers[%d]", i)
		c.Text(f+".name", m.Name, 1, 50)
		if key := strings.ToLower(m.Name); m.Name != "" && seen[key] {
			c.Add(f+".name", "Nama pilihan sudah dipakai.")
		} else {
			seen[key] = true
		}
		if m.Price < 0 || m.Price > MaxPrice {
			c.Add(f+".price", "Harga Rp0 sampai Rp100.000.000.")
		}
	}
	return in, c.Err()
}

// SaveGroup creates (id nil) or replaces a Tambahan group in the draft.
func (s *Service) SaveGroup(ctx context.Context, outletID uuid.UUID, id *uuid.UUID, in GroupInput) (Group, error) {
	in, err := normalizeGroup(in)
	if err != nil {
		return Group{}, err
	}
	var out Group
	err = s.edit(ctx, outletID, func(m *Content) error {
		out = Group{ID: ids.New(), Name: in.Name, MinSelect: in.MinSelect, MaxSelect: in.MaxSelect, Position: in.Position}
		existing := map[uuid.UUID]bool{}
		at := -1
		if id != nil {
			if at = m.group(*id); at < 0 {
				return ErrNotFound
			}
			out.ID = *id
			for _, x := range m.Groups[at].Modifiers {
				existing[x.ID] = true
			}
		}
		for _, x := range in.Modifiers {
			mid := ids.New()
			if x.ID != nil && existing[*x.ID] {
				mid = *x.ID
				delete(existing, mid)
			}
			out.Modifiers = append(out.Modifiers, Modifier{ID: mid, Name: x.Name, Price: x.Price, Available: x.Available})
		}
		if at < 0 {
			m.Groups = append(m.Groups, out)
		} else {
			m.Groups[at] = out
		}
		return nil
	})
	return out, err
}

// DeleteGroup removes a Tambahan group from the draft and unlinks it from items.
func (s *Service) DeleteGroup(ctx context.Context, outletID, id uuid.UUID) error {
	return s.edit(ctx, outletID, func(m *Content) error {
		i := m.group(id)
		if i < 0 {
			return ErrNotFound
		}
		m.Groups = slices.Delete(m.Groups, i, i+1)
		for j := range m.Items {
			m.Items[j].GroupIDs = slices.DeleteFunc(m.Items[j].GroupIDs, func(g uuid.UUID) bool { return g == id })
		}
		return nil
	})
}

// Changes is one pull page of an outlet's catalog; each kind is cut at limit rows.
type Changes struct {
	Categories []Category
	Items      []Item
	Groups     []Group
	Presets    []Preset
	// Seqs are the change_seq of each kind's rows, ascending, for paging.
	CategorySeqs, ItemSeqs, GroupSeqs, PresetSeqs []int64
}

// ChangesAfter returns rows of an outlet changed after a cursor, deleted ones included.
func ChangesAfter(ctx context.Context, q *dbq.Queries, outletID uuid.UUID, after int64, limit int32) (Changes, error) {
	var c Changes
	cats, err := q.PullCategories(ctx, dbq.PullCategoriesParams{OutletID: outletID, After: after, Lim: limit})
	if err != nil {
		return c, err
	}
	for _, r := range cats {
		c.Categories = append(c.Categories, categoryFrom(r))
		c.CategorySeqs = append(c.CategorySeqs, r.ChangeSeq)
	}
	itemRows, err := q.PullItems(ctx, dbq.PullItemsParams{OutletID: outletID, After: after, Lim: limit})
	if err != nil {
		return c, err
	}
	if c.Items, err = withChildren(ctx, q, itemRows); err != nil {
		return c, err
	}
	for _, r := range itemRows {
		c.ItemSeqs = append(c.ItemSeqs, r.ChangeSeq)
	}
	groupRows, err := q.PullModifierGroups(ctx, dbq.PullModifierGroupsParams{OutletID: outletID, After: after, Lim: limit})
	if err != nil {
		return c, err
	}
	if c.Groups, err = groupsWithModifiers(ctx, q, groupRows); err != nil {
		return c, err
	}
	for _, r := range groupRows {
		c.GroupSeqs = append(c.GroupSeqs, r.ChangeSeq)
	}
	presets, err := q.PullDiscountPresets(ctx, dbq.PullDiscountPresetsParams{OutletID: outletID, After: after, Lim: limit})
	if err != nil {
		return c, err
	}
	for _, r := range presets {
		c.Presets = append(c.Presets, presetFrom(r))
		c.PresetSeqs = append(c.PresetSeqs, r.ChangeSeq)
	}
	return c, nil
}

func fromNull(n uuid.NullUUID) *uuid.UUID {
	if !n.Valid {
		return nil
	}
	return &n.UUID
}

func toNull(id *uuid.UUID) uuid.NullUUID {
	if id == nil {
		return uuid.NullUUID{}
	}
	return uuid.NullUUID{UUID: *id, Valid: true}
}
