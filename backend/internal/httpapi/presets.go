package httpapi

import (
	"context"

	"github.com/middleearthdev/tapumi-pos/internal/apigen"
	"github.com/middleearthdev/tapumi-pos/internal/catalog"
)

func presetOut(p catalog.Preset) apigen.DiscountPreset {
	return apigen.DiscountPreset{
		Id: p.ID, Name: p.Name, Kind: apigen.PushDiscountKind(p.Kind), Value: p.Value, Scope: apigen.DiscountScope(p.Scope), Position: p.Position,
	}
}

func presetIn(b *apigen.DiscountPresetInput) catalog.Preset {
	return catalog.Preset{Name: b.Name, Kind: string(b.Kind), Value: b.Value, Scope: string(b.Scope), Position: b.Position}
}

// CreateDiscountPreset adds a discount preset.
func (s *Server) CreateDiscountPreset(ctx context.Context, req apigen.CreateDiscountPresetRequestObject) (apigen.CreateDiscountPresetResponseObject, error) {
	if req.Body == nil {
		return nil, errNoBody
	}
	p, err := s.d.Catalog.SavePreset(ctx, req.OutletId, nil, presetIn(req.Body))
	if err != nil {
		return nil, mapErr(err)
	}
	return apigen.CreateDiscountPreset201JSONResponse(presetOut(p)), nil
}

// UpdateDiscountPreset replaces a discount preset.
func (s *Server) UpdateDiscountPreset(ctx context.Context, req apigen.UpdateDiscountPresetRequestObject) (apigen.UpdateDiscountPresetResponseObject, error) {
	if req.Body == nil {
		return nil, errNoBody
	}
	p, err := s.d.Catalog.SavePreset(ctx, req.OutletId, &req.PresetId, presetIn(req.Body))
	if err != nil {
		return nil, mapErr(err)
	}
	return apigen.UpdateDiscountPreset200JSONResponse(presetOut(p)), nil
}

// DeleteDiscountPreset deletes a discount preset.
func (s *Server) DeleteDiscountPreset(ctx context.Context, req apigen.DeleteDiscountPresetRequestObject) (apigen.DeleteDiscountPresetResponseObject, error) {
	if err := s.d.Catalog.DeletePreset(ctx, req.OutletId, req.PresetId); err != nil {
		return nil, mapErr(err)
	}
	return apigen.DeleteDiscountPreset204Response{}, nil
}
