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
	fmt.Println("seeded merchant Kopi Senja, outlet Senja Kemang (counter), device Kasir 1 (code K1), owner", ownerEmail)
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
