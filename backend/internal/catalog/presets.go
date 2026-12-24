package catalog

import (
	"context"
	"strings"

	"github.com/google/uuid"

	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
	"github.com/middleearthdev/tapumi-pos/internal/core/ids"
	"github.com/middleearthdev/tapumi-pos/internal/core/validate"
)

// Preset is a discount cashiers may give without a manager PIN; Value is basis points for percent, else rupiah.
type Preset struct {
	ID       uuid.UUID
	Name     string
	Kind     string
	Value    int64
	Scope    string
	Position int
	Deleted  bool
}

func presetFrom(r dbq.DiscountPreset) Preset {
	return Preset{
		ID: r.ID, Name: r.Name, Kind: r.Kind, Value: r.Value, Scope: r.Scope, Position: int(r.Position), Deleted: r.DeletedAt != nil,
	}
}

func normalizePreset(in Preset) (Preset, error) {
	in.Name = strings.TrimSpace(in.Name)
	var c validate.Collector
	c.Text("name", in.Name, 1, 40)
	switch in.Kind {
	case "percent":
		if in.Value < 1 || in.Value > 10000 {
			c.Add("value", "Diskon persen harus di atas 0% sampai 100%.")
		}
	case "amount":
		if in.Value < 1 || in.Value > MaxPrice {
			c.Add("value", "Diskon harus Rp1 sampai Rp100.000.000.")
		}
	default:
		c.Add("kind", "Pilih persen atau rupiah.")
	}
	if in.Scope != "line" && in.Scope != "order" {
		c.Add("scope", "Pilih per item atau per pesanan.")
	}
	return in, c.Err()
}

// SavePreset creates (id nil) or replaces a discount preset.
func (s *Service) SavePreset(ctx context.Context, outletID uuid.UUID, id *uuid.UUID, in Preset) (Preset, error) {
	in, err := normalizePreset(in)
	if err != nil {
		return Preset{}, err
	}
	var out Preset
	err = s.tx(ctx, func(q *dbq.Queries) error {
		if err := outletExists(ctx, q, outletID); err != nil {
			return err
		}
		var r dbq.DiscountPreset
		var err error
		pos := int32(in.Position) //nolint:gosec // positions are small
		if id == nil {
			r, err = q.InsertDiscountPreset(ctx, dbq.InsertDiscountPresetParams{
				ID: ids.New(), OutletID: outletID, Name: in.Name, Kind: in.Kind, Value: in.Value, Scope: in.Scope, Position: pos,
			})
		} else {
			r, err = q.UpdateDiscountPreset(ctx, dbq.UpdateDiscountPresetParams{
				ID: *id, OutletID: outletID, Name: in.Name, Kind: in.Kind, Value: in.Value, Scope: in.Scope, Position: pos,
			})
		}
		out = presetFrom(r)
		return err
	})
	return out, err
}

// DeletePreset soft-deletes a preset; sales that used it keep their discount.
func (s *Service) DeletePreset(ctx context.Context, outletID, id uuid.UUID) error {
	return s.tx(ctx, func(q *dbq.Queries) error {
		n, err := q.DeleteDiscountPreset(ctx, dbq.DeleteDiscountPresetParams{ID: id, OutletID: outletID})
		if err == nil && n == 0 {
			return ErrNotFound
		}
		return err
	})
}
