package catalog

import (
	"errors"
	"strings"
	"testing"

	"github.com/google/uuid"

	"github.com/middleearthdev/tapumi-pos/internal/core/validate"
)

func fields(t *testing.T, err error) map[string]string {
	t.Helper()
	var ve *validate.Error
	if !errors.As(err, &ve) {
		t.Fatalf("want validation error, got %v", err)
	}
	return ve.Fields
}

func TestNormalizeItem(t *testing.T) {
	ok, err := normalizeItem(ItemInput{Name: "  Es Teh ", Variants: []VariantInput{{Name: " ", Price: 8000}}})
	if err != nil || ok.Name != "Es Teh" || ok.Variants[0].Name != "" {
		t.Fatalf("single unnamed variant: %+v %v", ok, err)
	}
	g := uuid.New()
	f := fields(t, func() error {
		_, err := normalizeItem(ItemInput{
			Name:     strings.Repeat("x", 81),
			Variants: []VariantInput{{Name: "Hot", Price: 1}, {Name: "hot", Price: MaxPrice + 1}, {Name: "", Price: -1}},
			GroupIDs: []uuid.UUID{g, g},
		})
		return err
	}())
	for _, k := range []string{"name", "variants[1].name", "variants[1].price", "variants[2].name", "variants[2].price", "modifierGroupIds"} {
		if f[k] == "" {
			t.Errorf("missing %s in %v", k, f)
		}
	}
	f = fields(t, func() error { _, err := normalizeItem(ItemInput{Name: "A"}); return err }())
	if f["variants"] == "" {
		t.Fatal("an item needs a price")
	}
}

func TestNormalizeGroup(t *testing.T) {
	if _, err := normalizeGroup(GroupInput{Name: "Gula", MinSelect: 1, MaxSelect: 1, Modifiers: []ModifierInput{{Name: "Normal"}}}); err != nil {
		t.Fatal(err)
	}
	f := fields(t, func() error {
		_, err := normalizeGroup(GroupInput{Name: "", MinSelect: 2, MaxSelect: 1, Modifiers: []ModifierInput{{Name: "A"}}})
		return err
	}())
	for _, k := range []string{"name", "maxSelect", "minSelect"} {
		if f[k] == "" {
			t.Errorf("missing %s in %v", k, f)
		}
	}
	f = fields(t, func() error { _, err := normalizeGroup(GroupInput{Name: "X", MaxSelect: 0}); return err }())
	if f["modifiers"] == "" || f["maxSelect"] == "" {
		t.Fatalf("empty group: %v", f)
	}
}
