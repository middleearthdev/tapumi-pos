// Command seed loads idempotent development data and prints a device token for the cashier app.
package main

import (
	"context"
	"errors"
	"fmt"
	"os"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/middleearthdev/tapumi-pos/internal/catalog"
	"github.com/middleearthdev/tapumi-pos/internal/core/clock"
	"github.com/middleearthdev/tapumi-pos/internal/core/config"
	"github.com/middleearthdev/tapumi-pos/internal/core/db"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
	"github.com/middleearthdev/tapumi-pos/internal/core/ids"
	"github.com/middleearthdev/tapumi-pos/internal/core/pin"
	"github.com/middleearthdev/tapumi-pos/internal/core/tenantctx"
	"github.com/middleearthdev/tapumi-pos/internal/device"
	"github.com/middleearthdev/tapumi-pos/internal/staff"
)

// Fixed ids keep seeding idempotent and let the Android debug build point at known rows.
var (
	merchantID = uuid.MustParse("01900000-0000-7000-8000-000000000001")
	outletID   = uuid.MustParse("01900000-0000-7000-8000-000000000101")
	deviceID   = uuid.MustParse("01900000-0000-7000-8000-000000001001")
	ownerID    = uuid.MustParse("01900000-0000-7000-8000-000000002001")
	cashierID  = uuid.MustParse("01900000-0000-7000-8000-000000002002")
	managerID  = uuid.MustParse("01900000-0000-7000-8000-000000002003")
)

// devCashierPin is the dev-only PIN of cashier Budi; real PINs are set on the device with an activation code.
const devCashierPin = "246810"

// ownerEmail signs in through POST /v1/auth/dev-login (backoffice → Dev sign-in).
const ownerEmail = "owner@kopisenja.test"

// adminEmail signs in through POST /v1/admin/auth/dev-login (platform admin → Dev sign-in).
const adminEmail = "admin@tapumi.test"

func main() {
	if err := run(); err != nil {
		fmt.Fprintln(os.Stderr, "seed:", err)
		os.Exit(1)
	}
}

func run() error {
	cfg, err := config.Load(nil)
	if err != nil {
		return err
	}
	if !cfg.IsDev() {
		return errors.New("seed only runs with APP_ENV=development")
	}
	ctx, cancel := context.WithTimeout(context.Background(), time.Minute)
	defer cancel()
	pool, err := db.Open(ctx, cfg.DatabaseURL)
	if err != nil {
		return err
	}
	defer pool.Close()
	token, err := seed(ctx, pool)
	if err != nil {
		return err
	}
	code, err := seedCatalogAndStaff(ctx, pool)
	if err != nil {
		return err
	}
	fmt.Println("seeded merchant Kopi Senja, outlet Senja Kemang (counter), device Kasir 1 (code K1), owner", ownerEmail, "and platform admin", adminEmail)
	fmt.Println("staff: Sari (owner), Budi (cashier, PIN " + devCashierPin + "), Rina (manager, activation code " + code + ")")
	fmt.Println("device token (dev only, rotates on every seed):", token)
	return nil
}

func seed(ctx context.Context, pool *pgxpool.Pool) (string, error) {
	token, hash := device.NewToken()
	err := db.InTx(ctx, pool, func(q *dbq.Queries) error {
		if err := q.UpsertMerchant(ctx, dbq.UpsertMerchantParams{ID: merchantID, Name: "Kopi Senja"}); err != nil {
			return err
		}
		if err := q.UpsertOutlet(ctx, dbq.UpsertOutletParams{
			ID: outletID, MerchantID: merchantID, Name: "Senja Kemang", Edition: "counter",
			Timezone: "Asia/Jakarta", TaxRateBp: 1000, ServiceRateBp: 0,
		}); err != nil {
			return err
		}
		email := ownerEmail
		if err := q.UpsertOwner(ctx, dbq.UpsertOwnerParams{ID: ownerID, MerchantID: merchantID, Name: "Sari", Email: &email}); err != nil {
			return err
		}
		if _, err := q.UpsertPlatformAdmin(ctx, dbq.UpsertPlatformAdminParams{ID: ids.New(), Email: adminEmail, Name: "Admin Dev"}); err != nil {
			return err
		}
		return q.UpsertDevice(ctx, dbq.UpsertDeviceParams{
			ID: deviceID, MerchantID: merchantID, OutletID: outletID, Name: "Kasir 1", DeviceCode: "K1", TokenHash: hash,
		})
	})
	return token, err
}

// seedCatalogAndStaff adds a sample menu once and resets the dev staff; it returns Rina's activation code.
func seedCatalogAndStaff(ctx context.Context, pool *pgxpool.Pool) (string, error) {
	ctx = tenantctx.WithMerchant(ctx, merchantID)
	cat := catalog.NewService(pool)
	st := staff.NewService(pool, clock.Real{})
	c, err := cat.Get(ctx, outletID)
	if err != nil {
		return "", err
	}
	if len(c.Categories) == 0 {
		if err := seedMenu(ctx, cat); err != nil {
			return "", err
		}
	}
	if err := seedFullMenu(ctx, cat); err != nil {
		return "", err
	}
	existing := map[uuid.UUID]bool{}
	members, err := st.List(ctx)
	if err != nil {
		return "", err
	}
	for _, m := range members {
		existing[m.ID] = true
	}
	err = db.InMerchantTx(ctx, pool, func(q *dbq.Queries) error {
		for id, row := range map[uuid.UUID][2]string{cashierID: {"Budi", staff.RoleCashier}, managerID: {"Rina", staff.RoleManager}} {
			if !existing[id] {
				if err := q.InsertStaff(ctx, dbq.InsertStaffParams{ID: id, Name: row[0], Role: row[1]}); err != nil {
					return err
				}
			}
		}
		return nil
	})
	if err != nil {
		return "", err
	}
	outlets := []uuid.UUID{outletID}
	for id, row := range map[uuid.UUID][2]string{ownerID: {"Sari", staff.RoleOwner}, cashierID: {"Budi", staff.RoleCashier}, managerID: {"Rina", staff.RoleManager}} {
		if _, err := st.Update(ctx, id, staff.Input{Name: row[0], Role: row[1], OutletIDs: outlets, Active: true}); err != nil {
			return "", err
		}
	}
	hash, err := pin.Hash(devCashierPin)
	if err != nil {
		return "", err
	}
	if err := db.InMerchantTx(ctx, pool, func(q *dbq.Queries) error {
		return q.SetStaffPin(ctx, dbq.SetStaffPinParams{ID: cashierID, PinHash: &hash})
	}); err != nil {
		return "", err
	}
	code, _, err := st.IssueActivation(ctx, managerID)
	return code, err
}

func seedMenu(ctx context.Context, cat *catalog.Service) error {
	sugar, err := cat.SaveGroup(ctx, outletID, nil, catalog.GroupInput{Name: "Level gula", MinSelect: 1, MaxSelect: 1, Modifiers: []catalog.ModifierInput{
		{Name: "Normal", Available: true}, {Name: "Less sugar", Available: true}, {Name: "Tanpa gula", Available: true},
	}})
	if err != nil {
		return err
	}
	topping, err := cat.SaveGroup(ctx, outletID, nil, catalog.GroupInput{Name: "Topping", MinSelect: 0, MaxSelect: 2, Position: 1, Modifiers: []catalog.ModifierInput{
		{Name: "Boba", Price: 5000, Available: true}, {Name: "Extra shot", Price: 6000, Available: true}, {Name: "Cheese foam", Price: 7000, Available: true},
	}})
	if err != nil {
		return err
	}
	coffee, err := cat.SaveCategory(ctx, outletID, nil, "Kopi", 0)
	if err != nil {
		return err
	}
	nonCoffee, err := cat.SaveCategory(ctx, outletID, nil, "Non-kopi", 1)
	if err != nil {
		return err
	}
	food, err := cat.SaveCategory(ctx, outletID, nil, "Makanan", 2)
	if err != nil {
		return err
	}
	one := func(price int64) []catalog.VariantInput { return []catalog.VariantInput{{Price: price}} }
	sizes := func(r, l int64) []catalog.VariantInput {
		return []catalog.VariantInput{{Name: "Regular", Price: r}, {Name: "Large", Price: l}}
	}
	drinks := []uuid.UUID{sugar.ID, topping.ID}
	items := []catalog.ItemInput{
		{CategoryID: &coffee.ID, Name: "Es Kopi Susu Senja", Variants: sizes(18000, 22000), GroupIDs: drinks},
		{CategoryID: &coffee.ID, Name: "Americano", Variants: sizes(20000, 24000), GroupIDs: []uuid.UUID{sugar.ID}, Position: 1},
		{CategoryID: &coffee.ID, Name: "Cappuccino", Variants: one(25000), GroupIDs: drinks, Position: 2},
		{CategoryID: &coffee.ID, Name: "Kopi Tubruk", Variants: one(12000), GroupIDs: []uuid.UUID{sugar.ID}, Position: 3},
		{CategoryID: &nonCoffee.ID, Name: "Matcha Latte", Variants: sizes(25000, 29000), GroupIDs: drinks},
		{CategoryID: &nonCoffee.ID, Name: "Coklat Panas", Variants: one(22000), GroupIDs: []uuid.UUID{sugar.ID}, Position: 1},
		{CategoryID: &nonCoffee.ID, Name: "Teh Tarik", Variants: one(18000), GroupIDs: drinks, Position: 2},
		{CategoryID: &food.ID, Name: "Roti Bakar Coklat Keju", Variants: one(20000)},
		{CategoryID: &food.ID, Name: "Kentang Goreng", Variants: one(18000), Position: 1},
		{CategoryID: &food.ID, Name: "Croissant Butter", Variants: one(23000), Position: 2},
	}
	for _, in := range items {
		in.Taxable, in.ServiceApplies = true, true
		it, err := cat.SaveItem(ctx, outletID, nil, in)
		if err != nil {
			return err
		}
		if in.Name == "Croissant Butter" {
			if _, err := cat.SetAvailable(ctx, outletID, it.ID, false); err != nil {
				return err
			}
		}
	}
	return nil
}

// seedFullMenu tops the sample menu up to a realistic cafe size; it adds only what is missing, by name.
func seedFullMenu(ctx context.Context, cat *catalog.Service) error {
	c, err := cat.Get(ctx, outletID)
	if err != nil {
		return err
	}
	cats := map[string]uuid.UUID{}
	for _, k := range c.Categories {
		if !k.Deleted {
			cats[k.Name] = k.ID
		}
	}
	items := map[string]bool{}
	for _, it := range c.Items {
		items[it.Name] = true
	}
	groups := map[string]uuid.UUID{}
	for _, g := range c.Groups {
		groups[g.Name] = g.ID
	}
	if _, ok := groups["Level es"]; !ok {
		g, err := cat.SaveGroup(ctx, outletID, nil, catalog.GroupInput{Name: "Level es", MinSelect: 0, MaxSelect: 1, Position: 2, Modifiers: []catalog.ModifierInput{
			{Name: "Less ice", Available: true}, {Name: "Tanpa es", Available: true}, {Name: "Es dipisah", Available: true},
		}})
		if err != nil {
			return err
		}
		groups["Level es"] = g.ID
	}
	if _, ok := groups["Tingkat pedas"]; !ok {
		g, err := cat.SaveGroup(ctx, outletID, nil, catalog.GroupInput{Name: "Tingkat pedas", MinSelect: 1, MaxSelect: 1, Position: 3, Modifiers: []catalog.ModifierInput{
			{Name: "Tidak pedas", Available: true}, {Name: "Sedang", Available: true}, {Name: "Pedas", Available: true}, {Name: "Extra pedas", Price: 2000, Available: true},
		}})
		if err != nil {
			return err
		}
		groups["Tingkat pedas"] = g.ID
	}
	if len(c.Presets) == 0 {
		for i, p := range []catalog.Preset{
			{Name: "Promo Senin", Kind: "percent", Value: 1000, Scope: "order"},
			{Name: "Diskon karyawan", Kind: "percent", Value: 2000, Scope: "order"},
			{Name: "Bawa tumbler", Kind: "amount", Value: 3000, Scope: "line"},
		} {
			p.Position = i
			if _, err := cat.SavePreset(ctx, outletID, nil, p); err != nil {
				return err
			}
		}
	}
	for i, name := range []string{"Kopi", "Non-kopi", "Makanan", "Teh", "Makanan berat", "Snack", "Dessert", "Bakery", "Minuman botol"} {
		if _, ok := cats[name]; ok {
			continue
		}
		k, err := cat.SaveCategory(ctx, outletID, nil, name, i)
		if err != nil {
			return err
		}
		cats[name] = k.ID
	}
	one := func(price int64) []catalog.VariantInput { return []catalog.VariantInput{{Price: price}} }
	sizes := func(r, l int64) []catalog.VariantInput {
		return []catalog.VariantInput{{Name: "Regular", Price: r}, {Name: "Large", Price: l}}
	}
	hotIce := func(hot, ice int64) []catalog.VariantInput {
		return []catalog.VariantInput{{Name: "Panas", Price: hot}, {Name: "Dingin", Price: ice}}
	}
	cold := []uuid.UUID{groups["Level gula"], groups["Level es"]}
	spicy := []uuid.UUID{groups["Tingkat pedas"]}
	type row struct {
		cat, name string
		variants  []catalog.VariantInput
		groups    []uuid.UUID
		barcode   string
		off       bool
	}
	rows := []row{
		{"Kopi", "Kopi Susu Gula Aren", sizes(20000, 24000), cold, "", false},
		{"Kopi", "Caffe Latte", hotIce(25000, 27000), cold, "", false},
		{"Kopi", "Flat White", one(27000), nil, "", false},
		{"Kopi", "Espresso", one(18000), nil, "", false},
		{"Kopi", "Mocha", hotIce(28000, 30000), cold, "", false},
		{"Kopi", "Caramel Macchiato", sizes(29000, 33000), cold, "", false},
		{"Kopi", "Vietnam Drip", one(22000), nil, "", false},
		{"Kopi", "Affogato", one(30000), nil, "", true},
		{"Kopi", "Cold Brew", sizes(26000, 30000), nil, "", false},
		{"Kopi", "Kopi Pandan", one(23000), cold, "", false},
		{"Non-kopi", "Red Velvet Latte", sizes(25000, 29000), cold, "", false},
		{"Non-kopi", "Taro Latte", sizes(25000, 29000), cold, "", false},
		{"Non-kopi", "Susu Segar Madu", one(20000), cold, "", false},
		{"Non-kopi", "Es Jeruk", one(15000), cold, "", false},
		{"Non-kopi", "Jus Alpukat", one(24000), cold, "", false},
		{"Non-kopi", "Soda Gembira", one(18000), nil, "", false},
		{"Teh", "Es Teh Manis", one(8000), cold, "", false},
		{"Teh", "Teh Lemon", hotIce(12000, 14000), cold, "", false},
		{"Teh", "Lychee Tea", one(22000), cold, "", false},
		{"Teh", "Thai Tea", sizes(18000, 22000), cold, "", false},
		{"Teh", "Teh Melati Poci", one(25000), nil, "", false},
		{"Teh", "Peach Tea", one(22000), cold, "", false},
		{"Makanan berat", "Nasi Goreng Kampung", one(28000), spicy, "", false},
		{"Makanan berat", "Mie Goreng Jawa", one(27000), spicy, "", false},
		{"Makanan berat", "Ayam Geprek", one(25000), spicy, "", false},
		{"Makanan berat", "Nasi Ayam Bakar Madu", one(35000), spicy, "", false},
		{"Makanan berat", "Spaghetti Bolognese", one(38000), nil, "", false},
		{"Makanan berat", "Chicken Katsu Curry", one(39000), nil, "", false},
		{"Makanan berat", "Nasi Rendang", one(40000), nil, "", true},
		{"Makanan berat", "Sop Buntut", one(55000), nil, "", false},
		{"Snack", "Pisang Goreng Keju", one(18000), nil, "", false},
		{"Snack", "Tahu Cabai Garam", one(17000), spicy, "", false},
		{"Snack", "Onion Rings", one(20000), nil, "", false},
		{"Snack", "Cireng Rujak", one(15000), nil, "", false},
		{"Snack", "Chicken Wings", one(32000), spicy, "", false},
		{"Snack", "Dimsum Ayam", one(22000), nil, "", false},
		{"Snack", "Mix Platter", one(45000), nil, "", false},
		{"Dessert", "Pancake Durian", one(30000), nil, "", false},
		{"Dessert", "Es Krim Vanila", one(15000), nil, "", false},
		{"Dessert", "Brownies Lumer", one(25000), nil, "", false},
		{"Dessert", "Pudding Coklat", one(18000), nil, "", false},
		{"Dessert", "Banana Split", one(32000), nil, "", false},
		{"Bakery", "Croissant Almond", one(28000), nil, "", false},
		{"Bakery", "Pain au Chocolat", one(27000), nil, "", false},
		{"Bakery", "Cinnamon Roll", one(25000), nil, "", false},
		{"Bakery", "Banana Bread", one(22000), nil, "", false},
		{"Bakery", "Donat Gula", one(10000), nil, "", false},
		{"Bakery", "Roti Sobek Pandan", one(20000), nil, "", false},
		{"Minuman botol", "Air Mineral 600 ml", one(6000), nil, "8990000000017", false},
		{"Minuman botol", "Teh Botol 350 ml", one(8000), nil, "8990000000024", false},
		{"Minuman botol", "Soda Lemon 330 ml", one(12000), nil, "8990000000031", false},
		{"Minuman botol", "Kopi Botol 250 ml", one(15000), nil, "8990000000048", false},
	}
	pos := map[string]int{}
	for _, r := range rows {
		pos[r.cat]++
		if items[r.name] {
			continue
		}
		id := cats[r.cat]
		it, err := cat.SaveItem(ctx, outletID, nil, catalog.ItemInput{
			CategoryID: &id, Name: r.name, Variants: r.variants, GroupIDs: r.groups, Barcode: r.barcode,
			Position: 10 + pos[r.cat], Taxable: true, ServiceApplies: true,
		})
		if err != nil {
			return err
		}
		if r.off {
			if _, err := cat.SetAvailable(ctx, outletID, it.ID, false); err != nil {
				return err
			}
		}
	}
	return nil
}
