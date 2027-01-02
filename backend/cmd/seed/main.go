// Command seed loads idempotent development data and prints a device token for the cashier app.
package main

import (
	"context"
	"errors"
	"flag"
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
const ownerEmail = "owner@rawabelong.test"

// adminEmail signs in through POST /v1/admin/auth/dev-login (platform admin → Dev sign-in).
const adminEmail = "admin@tapumi.test"

func main() {
	if err := run(); err != nil {
		fmt.Fprintln(os.Stderr, "seed:", err)
		os.Exit(1)
	}
}

func run() error {
	menuOutlet := flag.String("menu-outlet", "", "only add the sample menu, as a draft, to this empty outlet")
	flag.Parse()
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
	if *menuOutlet != "" {
		return seedOutletMenu(ctx, pool, *menuOutlet)
	}
	token, err := seed(ctx, pool)
	if err != nil {
		return err
	}
	code, err := seedCatalogAndStaff(ctx, pool)
	if err != nil {
		return err
	}
	fmt.Println("seeded merchant Kopi Rawabelong, outlet Rawabelong (counter), device Kasir 1 (code K1), owner", ownerEmail, "and platform admin", adminEmail)
	fmt.Println("staff: Sari (owner), Budi (cashier, PIN " + devCashierPin + "), Rina (manager, activation code " + code + ")")
	fmt.Println("device token (dev only, rotates on every seed):", token)
	return nil
}

func seed(ctx context.Context, pool *pgxpool.Pool) (string, error) {
	token, hash := device.NewToken()
	err := db.InTx(ctx, pool, func(q *dbq.Queries) error {
		if err := q.UpsertMerchant(ctx, dbq.UpsertMerchantParams{ID: merchantID, Name: "Kopi Rawabelong"}); err != nil {
			return err
		}
		if err := q.UpsertOutlet(ctx, dbq.UpsertOutletParams{
			ID: outletID, MerchantID: merchantID, Name: "Rawabelong", Edition: "counter",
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
		if err := seedMenu(ctx, cat, outletID); err != nil {
			return "", err
		}
	}
	if _, err := cat.Publish(ctx, outletID); err != nil {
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

// seedOutletMenu fills an existing outlet that has no menu yet and leaves publishing to the owner.
func seedOutletMenu(ctx context.Context, pool *pgxpool.Pool, outlet string) error {
	id, err := uuid.Parse(outlet)
	if err != nil {
		return err
	}
	var merchant uuid.UUID
	if err := pool.QueryRow(ctx, "SELECT merchant_id FROM outlets WHERE id = $1", id).Scan(&merchant); err != nil {
		return fmt.Errorf("outlet %s: %w", id, err)
	}
	ctx = tenantctx.WithMerchant(ctx, merchant)
	cat := catalog.NewService(pool)
	c, err := cat.Get(ctx, id)
	if err != nil {
		return err
	}
	if len(c.Categories)+len(c.Items)+len(c.Groups) > 0 {
		return fmt.Errorf("outlet %s already has a menu", id)
	}
	if err := seedMenu(ctx, cat, id); err != nil {
		return err
	}
	fmt.Println("sample menu added as a draft to outlet", id)
	return nil
}

// seedMenu writes the sample menu of a neighbourhood coffee shop to an empty outlet.
func seedMenu(ctx context.Context, cat *catalog.Service, outletID uuid.UUID) error {
	free := func(names ...string) []catalog.ModifierInput {
		var out []catalog.ModifierInput
		for _, n := range names {
			out = append(out, catalog.ModifierInput{Name: n, Available: true})
		}
		return out
	}
	groups := map[string]uuid.UUID{}
	for i, g := range []catalog.GroupInput{
		{Name: "Gula", MinSelect: 1, MaxSelect: 1, Modifiers: free("Normal", "Sedikit", "Tanpa gula")},
		{Name: "Es", MaxSelect: 1, Modifiers: free("Es sedikit", "Es pisah")},
		{Name: "Tambah kopi", MaxSelect: 3, Modifiers: []catalog.ModifierInput{
			{Name: "Espresso", Price: 6000, Available: true}, {Name: "Gula aren", Price: 3000, Available: true}, {Name: "Ganti susu oat", Price: 8000, Available: true},
		}},
		{Name: "Pedas", MinSelect: 1, MaxSelect: 1, Modifiers: free("Tidak pedas", "Sedang", "Pedas")},
		{Name: "Tambah lauk", MaxSelect: 4, Modifiers: []catalog.ModifierInput{
			{Name: "Nasi putih", Price: 5000, Available: true}, {Name: "Telur ceplok", Price: 5000, Available: true}, {Name: "Telur dadar", Price: 6000, Available: true}, {Name: "Kerupuk", Price: 2000, Available: true},
		}},
	} {
		g.Position = i
		saved, err := cat.SaveGroup(ctx, outletID, nil, g)
		if err != nil {
			return err
		}
		groups[g.Name] = saved.ID
	}
	one := func(price int64) []catalog.VariantInput { return []catalog.VariantInput{{Price: price}} }
	hotIce := func(hot, ice int64) []catalog.VariantInput {
		return []catalog.VariantInput{{Name: "Panas", Price: hot}, {Name: "Es", Price: ice}}
	}
	liter := func(cup, bottle int64) []catalog.VariantInput {
		return []catalog.VariantInput{{Name: "Gelas", Price: cup}, {Name: "Botol 1 liter", Price: bottle}}
	}
	type row struct {
		name, note string
		variants   []catalog.VariantInput
		groups     []string
		off        bool
	}
	sweet, iced := []string{"Gula"}, []string{"Gula", "Es"}
	milk, meal := []string{"Gula", "Es", "Tambah kopi"}, []string{"Pedas", "Tambah lauk"}
	for i, c := range []struct {
		name string
		rows []row
	}{
		{"Kopi", []row{
			{name: "Es Kopi Susu", note: "Robusta, susu, gula aren", variants: liter(18000, 78000), groups: milk},
			{name: "Kopi Tubruk", variants: one(10000), groups: sweet},
			{name: "Kopi Hitam", variants: hotIce(13000, 15000), groups: iced},
			{name: "Kopi Susu Kental Manis", variants: hotIce(13000, 15000)},
			{name: "Latte", variants: hotIce(23000, 25000), groups: milk},
			{name: "Cappuccino", variants: hotIce(23000, 25000), groups: milk},
			{name: "V60", note: "Tanya barista biji hari ini", variants: hotIce(25000, 27000)},
			{name: "Espresso", variants: one(14000)},
		}},
		{"Bukan Kopi", []row{
			{name: "Teh Tawar", variants: hotIce(4000, 5000)},
			{name: "Teh Manis", variants: hotIce(6000, 7000), groups: iced},
			{name: "Teh Tarik", variants: hotIce(14000, 16000), groups: iced},
			{name: "Lemon Tea", variants: hotIce(13000, 15000), groups: iced},
			{name: "Cokelat", variants: hotIce(19000, 21000), groups: iced},
			{name: "Matcha Susu", variants: hotIce(22000, 24000), groups: iced},
			{name: "Jeruk Peras", variants: hotIce(12000, 13000), groups: iced},
			{name: "Wedang Jahe", variants: one(11000), groups: sweet},
			{name: "Air Mineral", note: "600 ml", variants: one(5000)},
		}},
		{"Makan", []row{
			{name: "Nasi Goreng Telur", variants: one(23000), groups: meal},
			{name: "Nasi Goreng Teri", variants: one(26000), groups: meal},
			{name: "Nasi Ayam Sambal Matah", variants: one(28000), groups: meal},
			{name: "Nasi Telur Kecap", variants: one(17000), groups: meal},
			{name: "Mie Nyemek", variants: one(19000), groups: meal},
			{name: "Mie Goreng Telur", variants: one(18000), groups: meal},
			{name: "Soto Ayam", note: "Sudah pakai nasi", variants: one(24000), groups: []string{"Tambah lauk"}, off: true},
		}},
		{"Camilan", []row{
			{name: "Pisang Goreng", note: "5 potong", variants: one(15000)},
			{name: "Tempe Mendoan", note: "4 lembar, sambal kecap", variants: one(14000)},
			{name: "Tahu Cabe Garam", variants: one(16000)},
			{name: "Cireng Bumbu Rujak", variants: one(14000)},
			{name: "Kentang Goreng", variants: one(17000)},
			{name: "Singkong Keju", variants: one(16000)},
			{name: "Roti Bakar", variants: []catalog.VariantInput{{Name: "Cokelat", Price: 16000}, {Name: "Keju", Price: 17000}, {Name: "Cokelat keju", Price: 19000}}},
		}},
	} {
		saved, err := cat.SaveCategory(ctx, outletID, nil, c.name, i)
		if err != nil {
			return err
		}
		for n, x := range c.rows {
			in := catalog.ItemInput{CategoryID: &saved.ID, Name: x.name, Description: x.note, Variants: x.variants, Position: n, Taxable: true, ServiceApplies: true}
			for _, g := range x.groups {
				in.GroupIDs = append(in.GroupIDs, groups[g])
			}
			it, err := cat.SaveItem(ctx, outletID, nil, in)
			if err != nil {
				return err
			}
			if x.off {
				if _, err := cat.SetAvailable(ctx, outletID, it.ID, false); err != nil {
					return err
				}
			}
		}
	}
	for i, p := range []catalog.Preset{
		{Name: "Karyawan", Kind: "percent", Value: 2000, Scope: "order"},
		{Name: "Bawa gelas sendiri", Kind: "amount", Value: 2000, Scope: "line"},
	} {
		p.Position = i
		if _, err := cat.SavePreset(ctx, outletID, nil, p); err != nil {
			return err
		}
	}
	return nil
}
