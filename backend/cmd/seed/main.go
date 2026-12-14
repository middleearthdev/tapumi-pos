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

	"github.com/middleearthdev/tapumi-pos/internal/core/config"
	"github.com/middleearthdev/tapumi-pos/internal/core/db"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
	"github.com/middleearthdev/tapumi-pos/internal/device"
)

// Fixed ids keep seeding idempotent and let the Android debug build point at known rows.
var (
	merchantID = uuid.MustParse("01900000-0000-7000-8000-000000000001")
	outletID   = uuid.MustParse("01900000-0000-7000-8000-000000000101")
	deviceID   = uuid.MustParse("01900000-0000-7000-8000-000000001001")
	ownerID    = uuid.MustParse("01900000-0000-7000-8000-000000002001")
)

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
	fmt.Println("seeded merchant Kopi Senja, outlet Senja Kemang (counter), device Kasir 1 (code K1), owner", ownerEmail)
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
