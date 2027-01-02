package catalog

import (
	"strings"

	"github.com/google/uuid"

	"github.com/middleearthdev/tapumi-pos/internal/core/ids"
)

// PhotoMenu is what a model read from menu photos, before any check.
type PhotoMenu struct {
	Categories []PhotoCategory `json:"categories"`
}

// PhotoCategory is one heading on the menu.
type PhotoCategory struct {
	Name  string      `json:"name"`
	Items []PhotoItem `json:"items"`
}

// PhotoItem is one dish or drink.
type PhotoItem struct {
	Name        string         `json:"name"`
	Description string         `json:"description"`
	Variants    []PhotoVariant `json:"variants"`
}

// PhotoVariant is one price; the name is empty when the item has a single price.
type PhotoVariant struct {
	Name  string `json:"name"`
	Price int64  `json:"price"`
}

// maxPhotoItems caps one import, far above five menu pages.
const maxPhotoItems = 500

func clip(s string, limit int) string {
	s = strings.Join(strings.Fields(s), " ")
	if r := []rune(s); len(r) > limit {
		s = strings.TrimSpace(string(r[:limit]))
	}
	return s
}

// sanitizePhotoMenu keeps what fits the menu rules and counts the items it had to drop.
func sanitizePhotoMenu(raw PhotoMenu) (PhotoMenu, int) {
	var out PhotoMenu
	total, dropped := 0, 0
	for _, cat := range raw.Categories {
		clean := PhotoCategory{Name: clip(cat.Name, 50)}
		if clean.Name == "" {
			clean.Name = "Menu"
		}
		for _, it := range cat.Items {
			fixed, ok := sanitizePhotoItem(it)
			if !ok || total == maxPhotoItems {
				dropped++
				continue
			}
			total++
			clean.Items = append(clean.Items, fixed)
		}
		if len(clean.Items) > 0 {
			out.Categories = append(out.Categories, clean)
		}
	}
	return out, dropped
}

func sanitizePhotoItem(it PhotoItem) (PhotoItem, bool) {
	out := PhotoItem{Name: clip(it.Name, 80), Description: clip(it.Description, 300)}
	seen := map[string]bool{}
	for _, v := range it.Variants {
		v.Name = clip(v.Name, 40)
		key := strings.ToLower(v.Name)
		if v.Price <= 0 || v.Price > MaxPrice || seen[key] || len(out.Variants) == 20 {
			continue
		}
		seen[key] = true
		out.Variants = append(out.Variants, v)
	}
	if len(out.Variants) > 1 {
		named := out.Variants[:0]
		for _, v := range out.Variants {
			if v.Name != "" {
				named = append(named, v)
			}
		}
		out.Variants = named
	}
	return out, out.Name != "" && len(out.Variants) > 0
}

// merge appends new items to the menu; a category with the same name is reused and items it already holds are skipped.
func (c *Content) merge(in PhotoMenu) (added, skipped int) {
	key := func(category uuid.UUID, name string) string { return category.String() + strings.ToLower(name) }
	byName := map[string]uuid.UUID{}
	catPos, itemPos := 0, 0
	for _, x := range c.Categories {
		byName[strings.ToLower(x.Name)] = x.ID
		catPos = max(catPos, x.Position+1)
	}
	have := map[string]bool{}
	for _, x := range c.Items {
		if x.CategoryID != nil {
			have[key(*x.CategoryID, x.Name)] = true
		}
		itemPos = max(itemPos, x.Position+1)
	}
	for _, cat := range in.Categories {
		id, ok := byName[strings.ToLower(cat.Name)]
		if !ok {
			id = ids.New()
			byName[strings.ToLower(cat.Name)] = id
			c.Categories = append(c.Categories, Category{ID: id, Name: cat.Name, Position: catPos})
			catPos++
		}
		for _, it := range cat.Items {
			if have[key(id, it.Name)] {
				skipped++
				continue
			}
			have[key(id, it.Name)] = true
			item := Item{
				ID: ids.New(), CategoryID: &id, Name: it.Name, Description: it.Description, Taxable: true, ServiceApplies: true,
				Position: itemPos, Available: true, GroupIDs: []uuid.UUID{},
			}
			for _, v := range it.Variants {
				item.Variants = append(item.Variants, Variant{ID: ids.New(), Name: v.Name, Price: v.Price})
			}
			c.Items = append(c.Items, item)
			itemPos++
			added++
		}
	}
	return added, skipped
}
