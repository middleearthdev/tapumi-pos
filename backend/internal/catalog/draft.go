package catalog

import (
	"cmp"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"slices"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
)

// ErrMenuEmpty refuses to publish a menu without items, which would leave the cashier nothing to sell.
var ErrMenuEmpty = errors.New("catalog: menu empty")

// Content is the part of a menu that is edited as a draft (docs/PRODUCT.md → Draf menu).
type Content struct {
	Categories []Category `json:"categories"`
	Items      []Item     `json:"items"`
	Groups     []Group    `json:"groups"`
}

func (c *Content) category(id uuid.UUID) int {
	return slices.IndexFunc(c.Categories, func(x Category) bool { return x.ID == id })
}

func (c *Content) item(id uuid.UUID) int {
	return slices.IndexFunc(c.Items, func(x Item) bool { return x.ID == id })
}

func (c *Content) group(id uuid.UUID) int {
	return slices.IndexFunc(c.Groups, func(x Group) bool { return x.ID == id })
}

// sort uses the same order as the queries devices and the backoffice read with.
func (c *Content) sort() {
	slices.SortStableFunc(c.Categories, func(a, b Category) int {
		return cmp.Or(cmp.Compare(a.Position, b.Position), cmp.Compare(a.Name, b.Name))
	})
	slices.SortStableFunc(c.Items, func(a, b Item) int {
		return cmp.Or(cmp.Compare(a.Position, b.Position), cmp.Compare(a.Name, b.Name))
	})
	slices.SortStableFunc(c.Groups, func(a, b Group) int {
		return cmp.Or(cmp.Compare(a.Position, b.Position), cmp.Compare(a.Name, b.Name))
	})
}

// Diff is what publishing a draft would change.
type Diff struct {
	Added, Updated []uuid.UUID
	// Removed holds names, because the items are no longer in the draft.
	Removed []string
	// Structure covers categories, order and items moved to another category.
	Structure bool
	Groups    bool
}

// Empty reports that the draft equals the published menu.
func (d Diff) Empty() bool {
	return len(d.Added) == 0 && len(d.Updated) == 0 && len(d.Removed) == 0 && !d.Structure && !d.Groups
}

func sameCategory(a, b *uuid.UUID) bool {
	return (a == nil) == (b == nil) && (a == nil || *a == *b)
}

// sameDetails ignores placement, and availability, which never waits for publishing.
func sameDetails(a, b Item) bool {
	return a.Name == b.Name && a.Description == b.Description && a.SKU == b.SKU && a.Barcode == b.Barcode &&
		a.Taxable == b.Taxable && a.ServiceApplies == b.ServiceApplies &&
		slices.Equal(a.Variants, b.Variants) && slices.Equal(a.GroupIDs, b.GroupIDs)
}

func samePlace(a, b Item) bool {
	return a.Position == b.Position && sameCategory(a.CategoryID, b.CategoryID)
}

func sameGroup(a, b Group) bool {
	return a.Name == b.Name && a.MinSelect == b.MinSelect && a.MaxSelect == b.MaxSelect && a.Position == b.Position &&
		slices.Equal(a.Modifiers, b.Modifiers)
}

func diff(live, draft Content) Diff {
	var d Diff
	for _, it := range draft.Items {
		i := live.item(it.ID)
		switch {
		case i < 0:
			d.Added = append(d.Added, it.ID)
		case !sameDetails(live.Items[i], it):
			d.Updated = append(d.Updated, it.ID)
		}
		if i >= 0 && !samePlace(live.Items[i], it) {
			d.Structure = true
		}
	}
	for _, it := range live.Items {
		if draft.item(it.ID) < 0 {
			d.Removed = append(d.Removed, it.Name)
		}
	}
	d.Structure = d.Structure || len(live.Categories) != len(draft.Categories)
	for _, c := range draft.Categories {
		i := live.category(c.ID)
		d.Structure = d.Structure || i < 0 || live.Categories[i] != c
	}
	d.Groups = len(live.Groups) != len(draft.Groups)
	for _, g := range draft.Groups {
		i := live.group(g.ID)
		d.Groups = d.Groups || i < 0 || !sameGroup(live.Groups[i], g)
	}
	return d
}

type menuState struct {
	live, draft Content
	publishedAt *time.Time
}

func loadLive(ctx context.Context, q *dbq.Queries, outletID uuid.UUID) (Content, error) {
	var c Content
	cats, err := q.ListCategories(ctx, outletID)
	if err != nil {
		return c, err
	}
	for _, r := range cats {
		c.Categories = append(c.Categories, categoryFrom(r))
	}
	items, err := q.ListItems(ctx, outletID)
	if err != nil {
		return c, err
	}
	if c.Items, err = withChildren(ctx, q, items); err != nil {
		return c, err
	}
	groups, err := q.ListModifierGroups(ctx, outletID)
	if err != nil {
		return c, err
	}
	c.Groups, err = groupsWithModifiers(ctx, q, groups)
	return c, err
}

// clone keeps draft edits from writing through to the live copy they are compared with.
func (c Content) clone() Content {
	out := Content{Categories: slices.Clone(c.Categories), Items: slices.Clone(c.Items), Groups: slices.Clone(c.Groups)}
	for i := range out.Items {
		out.Items[i].Variants = slices.Clone(out.Items[i].Variants)
		out.Items[i].GroupIDs = slices.Clone(out.Items[i].GroupIDs)
	}
	for i := range out.Groups {
		out.Groups[i].Modifiers = slices.Clone(out.Groups[i].Modifiers)
	}
	return out
}

func loadMenu(ctx context.Context, q *dbq.Queries, outletID uuid.UUID) (menuState, error) {
	var m menuState
	if err := outletExists(ctx, q, outletID); err != nil {
		return m, err
	}
	var err error
	if m.live, err = loadLive(ctx, q, outletID); err != nil {
		return m, err
	}
	m.draft = m.live.clone()
	row, err := q.GetOutletMenu(ctx, outletID)
	if errors.Is(err, pgx.ErrNoRows) {
		return m, nil
	}
	if err != nil {
		return m, err
	}
	m.publishedAt = row.PublishedAt
	if row.Draft == nil {
		return m, nil
	}
	m.draft = Content{}
	if err := json.Unmarshal(row.Draft, &m.draft); err != nil {
		return m, fmt.Errorf("catalog: draft json: %w", err)
	}
	for i := range m.draft.Items {
		if j := m.live.item(m.draft.Items[i].ID); j >= 0 {
			m.draft.Items[i].Available = m.live.Items[j].Available
		}
	}
	return m, nil
}

type step func(ctx context.Context, q *dbq.Queries) error

// edit changes the draft under a per-outlet lock, so parallel saves (reordering) do not lose each other; also runs in the same transaction.
func (s *Service) edit(ctx context.Context, outletID uuid.UUID, change func(m *Content) error, also ...step) error {
	return s.tx(ctx, func(q *dbq.Queries) error {
		return editDraft(ctx, q, outletID, change, also...)
	})
}

func editDraft(ctx context.Context, q *dbq.Queries, outletID uuid.UUID, change func(m *Content) error, also ...step) error {
	if err := q.LockOutletMenu(ctx, outletID); err != nil {
		return err
	}
	m, err := loadMenu(ctx, q, outletID)
	if err != nil {
		return err
	}
	if err := change(&m.draft); err != nil {
		return err
	}
	var raw []byte
	// a draft that equals the published menu again is no draft
	if !diff(m.live, m.draft).Empty() {
		if raw, err = json.Marshal(m.draft); err != nil {
			return err
		}
	}
	if err := q.SaveMenuDraft(ctx, dbq.SaveMenuDraftParams{OutletID: outletID, Draft: raw}); err != nil {
		return err
	}
	for _, f := range also {
		if err := f(ctx, q); err != nil {
			return err
		}
	}
	return nil
}

// Discard drops the draft and returns the published menu.
func (s *Service) Discard(ctx context.Context, outletID uuid.UUID) (Catalog, error) {
	var out Catalog
	err := s.tx(ctx, func(q *dbq.Queries) error {
		if err := outletExists(ctx, q, outletID); err != nil {
			return err
		}
		if err := q.LockOutletMenu(ctx, outletID); err != nil {
			return err
		}
		if err := q.SaveMenuDraft(ctx, dbq.SaveMenuDraftParams{OutletID: outletID}); err != nil {
			return err
		}
		var err error
		out, err = get(ctx, q, outletID)
		return err
	})
	return out, err
}

// Publish writes the draft to the tables devices pull from; only changed rows get a new change_seq.
func (s *Service) Publish(ctx context.Context, outletID uuid.UUID) (Catalog, error) {
	var out Catalog
	err := s.tx(ctx, func(q *dbq.Queries) error {
		if err := q.LockOutletMenu(ctx, outletID); err != nil {
			return err
		}
		m, err := loadMenu(ctx, q, outletID)
		if err != nil {
			return err
		}
		if !diff(m.live, m.draft).Empty() {
			if len(m.draft.Items) == 0 {
				return ErrMenuEmpty
			}
			if err := apply(ctx, q, outletID, m.live, m.draft); err != nil {
				return err
			}
			if err := q.MarkMenuPublished(ctx, outletID); err != nil {
				return err
			}
		}
		out, err = get(ctx, q, outletID)
		return err
	})
	return out, err
}

func apply(ctx context.Context, q *dbq.Queries, outletID uuid.UUID, live, draft Content) error {
	for _, c := range draft.Categories {
		i := live.category(c.ID)
		var err error
		switch {
		case i < 0:
			_, err = q.InsertCategory(ctx, dbq.InsertCategoryParams{ID: c.ID, OutletID: outletID, Name: c.Name, Position: int32(c.Position)}) //nolint:gosec // positions are small
		case live.Categories[i] != c:
			_, err = q.UpdateCategory(ctx, dbq.UpdateCategoryParams{ID: c.ID, OutletID: outletID, Name: c.Name, Position: int32(c.Position)}) //nolint:gosec // positions are small
		}
		if err != nil {
			return err
		}
	}
	for _, g := range draft.Groups {
		if i := live.group(g.ID); i >= 0 && sameGroup(live.Groups[i], g) {
			continue
		}
		if err := writeGroup(ctx, q, outletID, g, live.group(g.ID) < 0); err != nil {
			return err
		}
	}
	for _, it := range draft.Items {
		if i := live.item(it.ID); i >= 0 && sameDetails(live.Items[i], it) && samePlace(live.Items[i], it) {
			continue
		}
		if err := writeItem(ctx, q, outletID, it, live.item(it.ID) < 0); err != nil {
			return err
		}
	}
	for _, it := range live.Items {
		if draft.item(it.ID) < 0 {
			if _, err := q.DeleteItem(ctx, dbq.DeleteItemParams{ID: it.ID, OutletID: outletID}); err != nil {
				return err
			}
		}
	}
	for _, g := range live.Groups {
		if draft.group(g.ID) < 0 {
			if _, err := q.DeleteModifierGroup(ctx, dbq.DeleteModifierGroupParams{ID: g.ID, OutletID: outletID}); err != nil {
				return err
			}
			if err := q.UnlinkGroup(ctx, g.ID); err != nil {
				return err
			}
		}
	}
	for _, c := range live.Categories {
		if draft.category(c.ID) < 0 {
			if _, err := q.DeleteCategory(ctx, dbq.DeleteCategoryParams{ID: c.ID, OutletID: outletID}); err != nil {
				return err
			}
		}
	}
	return nil
}

func writeItem(ctx context.Context, q *dbq.Queries, outletID uuid.UUID, it Item, isNew bool) error {
	pos := int32(it.Position) //nolint:gosec // positions are small
	var err error
	if isNew {
		_, err = q.InsertItem(ctx, dbq.InsertItemParams{
			ID: it.ID, OutletID: outletID, CategoryID: toNull(it.CategoryID), Name: it.Name, Description: it.Description,
			Sku: it.SKU, Barcode: it.Barcode, Taxable: it.Taxable, ServiceApplies: it.ServiceApplies, Position: pos,
		})
		if err == nil && !it.Available {
			_, err = q.SetItemAvailable(ctx, dbq.SetItemAvailableParams{ID: it.ID, OutletID: outletID, Available: false})
		}
	} else {
		_, err = q.UpdateItem(ctx, dbq.UpdateItemParams{
			ID: it.ID, OutletID: outletID, CategoryID: toNull(it.CategoryID), Name: it.Name, Description: it.Description,
			Sku: it.SKU, Barcode: it.Barcode, Taxable: it.Taxable, ServiceApplies: it.ServiceApplies, Position: pos,
		})
	}
	if err != nil {
		return err
	}
	keep := make([]uuid.UUID, 0, len(it.Variants))
	for i, v := range it.Variants {
		keep = append(keep, v.ID)
		if err := q.UpsertVariant(ctx, dbq.UpsertVariantParams{ID: v.ID, ItemID: it.ID, Name: v.Name, Price: v.Price, Position: int32(i)}); err != nil { //nolint:gosec // at most 20
			return err
		}
	}
	if err := q.DeleteVariantsExcept(ctx, dbq.DeleteVariantsExceptParams{ItemID: it.ID, Keep: keep}); err != nil {
		return err
	}
	if err := q.DeleteItemGroups(ctx, it.ID); err != nil {
		return err
	}
	for i, g := range it.GroupIDs {
		if err := q.InsertItemGroup(ctx, dbq.InsertItemGroupParams{ItemID: it.ID, GroupID: g, Position: int32(i)}); err != nil { //nolint:gosec // at most 20
			return err
		}
	}
	return nil
}

func writeGroup(ctx context.Context, q *dbq.Queries, outletID uuid.UUID, g Group, isNew bool) error {
	minSel, maxSel, pos := int32(g.MinSelect), int32(g.MaxSelect), int32(g.Position) //nolint:gosec // bounded by normalizeGroup
	var err error
	if isNew {
		_, err = q.InsertModifierGroup(ctx, dbq.InsertModifierGroupParams{ID: g.ID, OutletID: outletID, Name: g.Name, MinSelect: minSel, MaxSelect: maxSel, Position: pos})
	} else {
		_, err = q.UpdateModifierGroup(ctx, dbq.UpdateModifierGroupParams{ID: g.ID, OutletID: outletID, Name: g.Name, MinSelect: minSel, MaxSelect: maxSel, Position: pos})
	}
	if err != nil {
		return err
	}
	keep := make([]uuid.UUID, 0, len(g.Modifiers))
	for i, m := range g.Modifiers {
		keep = append(keep, m.ID)
		if err := q.UpsertModifier(ctx, dbq.UpsertModifierParams{ID: m.ID, GroupID: g.ID, Name: m.Name, Price: m.Price, Available: m.Available, Position: int32(i)}); err != nil { //nolint:gosec // at most 30
			return err
		}
	}
	return q.DeleteModifiersExcept(ctx, dbq.DeleteModifiersExceptParams{GroupID: g.ID, Keep: keep})
}
