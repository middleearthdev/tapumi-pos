package httpapi

import (
	"context"
	"errors"
	"net/http"

	"github.com/middleearthdev/tapumi-pos/internal/apigen"
	"github.com/middleearthdev/tapumi-pos/internal/catalog"
	"github.com/middleearthdev/tapumi-pos/internal/core/problem"
	"github.com/middleearthdev/tapumi-pos/internal/core/validate"
	"github.com/middleearthdev/tapumi-pos/internal/device"
	"github.com/middleearthdev/tapumi-pos/internal/staff"
	"github.com/middleearthdev/tapumi-pos/internal/tenant"
)

// mapErr turns domain errors into problems; anything else becomes a logged 500.
func mapErr(err error) error {
	var ve *validate.Error
	switch {
	case err == nil:
		return nil
	case errors.As(err, &ve):
		return problem.New(http.StatusBadRequest, problem.CodeValidation, ve.Detail())
	case errors.Is(err, catalog.ErrNotFound), errors.Is(err, staff.ErrNotFound), errors.Is(err, device.ErrNotFound),
		errors.Is(err, tenant.ErrNotFound), errors.Is(err, device.ErrPairingNotFound):
		return problem.NotFound()
	}
	return err
}

func categoryOut(c catalog.Category) apigen.Category {
	return apigen.Category{Id: c.ID, Name: c.Name, Position: c.Position}
}

func itemOut(it catalog.Item) apigen.Item {
	vs := make([]apigen.Variant, len(it.Variants))
	for i, v := range it.Variants {
		vs[i] = apigen.Variant{Id: v.ID, Name: v.Name, Price: v.Price}
	}
	return apigen.Item{
		Id: it.ID, CategoryId: it.CategoryID, Name: it.Name, Description: it.Description, Sku: it.SKU, Barcode: it.Barcode,
		Taxable: it.Taxable, ServiceApplies: it.ServiceApplies, Position: it.Position, Available: it.Available,
		Variants: vs, ModifierGroupIds: it.GroupIDs,
	}
}

func groupOut(g catalog.Group) apigen.ModifierGroup {
	ms := make([]apigen.Modifier, len(g.Modifiers))
	for i, m := range g.Modifiers {
		ms[i] = apigen.Modifier{Id: m.ID, Name: m.Name, Price: m.Price, Available: m.Available}
	}
	return apigen.ModifierGroup{Id: g.ID, Name: g.Name, MinSelect: g.MinSelect, MaxSelect: g.MaxSelect, Position: g.Position, Modifiers: ms}
}

func itemIn(b *apigen.ItemInput) catalog.ItemInput {
	vs := make([]catalog.VariantInput, len(b.Variants))
	for i, v := range b.Variants {
		vs[i] = catalog.VariantInput{ID: v.Id, Name: v.Name, Price: v.Price}
	}
	return catalog.ItemInput{
		CategoryID: b.CategoryId, Name: b.Name, Description: b.Description, SKU: b.Sku, Barcode: b.Barcode,
		Taxable: b.Taxable, ServiceApplies: b.ServiceApplies, Position: b.Position, Variants: vs, GroupIDs: b.ModifierGroupIds,
	}
}

func groupIn(b *apigen.ModifierGroupInput) catalog.GroupInput {
	ms := make([]catalog.ModifierInput, len(b.Modifiers))
	for i, m := range b.Modifiers {
		ms[i] = catalog.ModifierInput{ID: m.Id, Name: m.Name, Price: m.Price, Available: m.Available}
	}
	return catalog.GroupInput{Name: b.Name, MinSelect: b.MinSelect, MaxSelect: b.MaxSelect, Position: b.Position, Modifiers: ms}
}

var errNoBody = problem.BadRequest("Body wajib diisi.")

func (s *Server) catalogOut(c catalog.Catalog) apigen.Catalog {
	out := apigen.Catalog{
		Categories: []apigen.Category{}, Items: []apigen.Item{}, ModifierGroups: []apigen.ModifierGroup{}, DiscountPresets: []apigen.DiscountPreset{},
		PhotoImport: s.d.MenuImporter != nil, HasDraft: !c.Diff.Empty(), PublishedAt: c.PublishedAt,
		Changes: apigen.MenuChanges{
			AddedItems: orEmpty(c.Diff.Added), UpdatedItems: orEmpty(c.Diff.Updated), RemovedItems: orEmpty(c.Diff.Removed),
			Structure: c.Diff.Structure, ModifierGroups: c.Diff.Groups,
		},
	}
	for _, x := range c.Categories {
		out.Categories = append(out.Categories, categoryOut(x))
	}
	for _, x := range c.Items {
		out.Items = append(out.Items, itemOut(x))
	}
	for _, x := range c.Groups {
		out.ModifierGroups = append(out.ModifierGroups, groupOut(x))
	}
	for _, x := range c.Presets {
		out.DiscountPresets = append(out.DiscountPresets, presetOut(x))
	}
	return out
}

func orEmpty[T any](s []T) []T {
	if s == nil {
		return []T{}
	}
	return s
}

// GetCatalog returns the menu being edited, draft included.
func (s *Server) GetCatalog(ctx context.Context, req apigen.GetCatalogRequestObject) (apigen.GetCatalogResponseObject, error) {
	c, err := s.d.Catalog.Get(ctx, req.OutletId)
	if err != nil {
		return nil, mapErr(err)
	}
	return apigen.GetCatalog200JSONResponse(s.catalogOut(c)), nil
}

// PublishMenu sends the draft to the devices.
func (s *Server) PublishMenu(ctx context.Context, req apigen.PublishMenuRequestObject) (apigen.PublishMenuResponseObject, error) {
	c, err := s.d.Catalog.Publish(ctx, req.OutletId)
	if errors.Is(err, catalog.ErrMenuEmpty) {
		return nil, problem.Conflict("menu_empty", "Menu belum punya item. Tambah minimal satu item dulu.")
	}
	if err != nil {
		return nil, mapErr(err)
	}
	return apigen.PublishMenu200JSONResponse(s.catalogOut(c)), nil
}

// DiscardMenuDraft goes back to the published menu.
func (s *Server) DiscardMenuDraft(ctx context.Context, req apigen.DiscardMenuDraftRequestObject) (apigen.DiscardMenuDraftResponseObject, error) {
	c, err := s.d.Catalog.Discard(ctx, req.OutletId)
	if err != nil {
		return nil, mapErr(err)
	}
	return apigen.DiscardMenuDraft200JSONResponse(s.catalogOut(c)), nil
}

// CreateCategory adds a category.
func (s *Server) CreateCategory(ctx context.Context, req apigen.CreateCategoryRequestObject) (apigen.CreateCategoryResponseObject, error) {
	if req.Body == nil {
		return nil, errNoBody
	}
	c, err := s.d.Catalog.SaveCategory(ctx, req.OutletId, nil, req.Body.Name, req.Body.Position)
	if err != nil {
		return nil, mapErr(err)
	}
	return apigen.CreateCategory201JSONResponse(categoryOut(c)), nil
}

// UpdateCategory renames or moves a category.
func (s *Server) UpdateCategory(ctx context.Context, req apigen.UpdateCategoryRequestObject) (apigen.UpdateCategoryResponseObject, error) {
	if req.Body == nil {
		return nil, errNoBody
	}
	c, err := s.d.Catalog.SaveCategory(ctx, req.OutletId, &req.CategoryId, req.Body.Name, req.Body.Position)
	if err != nil {
		return nil, mapErr(err)
	}
	return apigen.UpdateCategory200JSONResponse(categoryOut(c)), nil
}

// DeleteCategory deletes a category.
func (s *Server) DeleteCategory(ctx context.Context, req apigen.DeleteCategoryRequestObject) (apigen.DeleteCategoryResponseObject, error) {
	if err := s.d.Catalog.DeleteCategory(ctx, req.OutletId, req.CategoryId); err != nil {
		return nil, mapErr(err)
	}
	return apigen.DeleteCategory204Response{}, nil
}

// CreateItem adds an item.
func (s *Server) CreateItem(ctx context.Context, req apigen.CreateItemRequestObject) (apigen.CreateItemResponseObject, error) {
	if req.Body == nil {
		return nil, errNoBody
	}
	it, err := s.d.Catalog.SaveItem(ctx, req.OutletId, nil, itemIn(req.Body))
	if err != nil {
		return nil, mapErr(err)
	}
	return apigen.CreateItem201JSONResponse(itemOut(it)), nil
}

// UpdateItem replaces an item.
func (s *Server) UpdateItem(ctx context.Context, req apigen.UpdateItemRequestObject) (apigen.UpdateItemResponseObject, error) {
	if req.Body == nil {
		return nil, errNoBody
	}
	it, err := s.d.Catalog.SaveItem(ctx, req.OutletId, &req.ItemId, itemIn(req.Body))
	if err != nil {
		return nil, mapErr(err)
	}
	return apigen.UpdateItem200JSONResponse(itemOut(it)), nil
}

// SetItemAvailability toggles "Tidak tersedia".
func (s *Server) SetItemAvailability(ctx context.Context, req apigen.SetItemAvailabilityRequestObject) (apigen.SetItemAvailabilityResponseObject, error) {
	if req.Body == nil {
		return nil, errNoBody
	}
	it, err := s.d.Catalog.SetAvailable(ctx, req.OutletId, req.ItemId, req.Body.Available)
	if err != nil {
		return nil, mapErr(err)
	}
	return apigen.SetItemAvailability200JSONResponse(itemOut(it)), nil
}

// DeleteItem deletes an item.
func (s *Server) DeleteItem(ctx context.Context, req apigen.DeleteItemRequestObject) (apigen.DeleteItemResponseObject, error) {
	if err := s.d.Catalog.DeleteItem(ctx, req.OutletId, req.ItemId); err != nil {
		return nil, mapErr(err)
	}
	return apigen.DeleteItem204Response{}, nil
}

// CreateModifierGroup adds a Tambahan group.
func (s *Server) CreateModifierGroup(ctx context.Context, req apigen.CreateModifierGroupRequestObject) (apigen.CreateModifierGroupResponseObject, error) {
	if req.Body == nil {
		return nil, errNoBody
	}
	g, err := s.d.Catalog.SaveGroup(ctx, req.OutletId, nil, groupIn(req.Body))
	if err != nil {
		return nil, mapErr(err)
	}
	return apigen.CreateModifierGroup201JSONResponse(groupOut(g)), nil
}

// UpdateModifierGroup replaces a Tambahan group.
func (s *Server) UpdateModifierGroup(ctx context.Context, req apigen.UpdateModifierGroupRequestObject) (apigen.UpdateModifierGroupResponseObject, error) {
	if req.Body == nil {
		return nil, errNoBody
	}
	g, err := s.d.Catalog.SaveGroup(ctx, req.OutletId, &req.GroupId, groupIn(req.Body))
	if err != nil {
		return nil, mapErr(err)
	}
	return apigen.UpdateModifierGroup200JSONResponse(groupOut(g)), nil
}

// DeleteModifierGroup deletes a Tambahan group.
func (s *Server) DeleteModifierGroup(ctx context.Context, req apigen.DeleteModifierGroupRequestObject) (apigen.DeleteModifierGroupResponseObject, error) {
	if err := s.d.Catalog.DeleteGroup(ctx, req.OutletId, req.GroupId); err != nil {
		return nil, mapErr(err)
	}
	return apigen.DeleteModifierGroup204Response{}, nil
}
