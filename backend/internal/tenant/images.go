package tenant

import (
	"bytes"
	"context"
	"crypto/sha256"
	"encoding/hex"
	"errors"
	"fmt"
	"image"
	_ "image/jpeg" // decoder for uploads
	_ "image/png"  // decoder for uploads

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/middleearthdev/tapumi-pos/internal/core/db"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
	"github.com/middleearthdev/tapumi-pos/internal/core/validate"
)

// Outlet image kinds.
const (
	ImageQris = "qris"
	ImageLogo = "logo"
)

// Upload limits (docs/PAYMENTS.md, docs/PRINTING.md).
const (
	MaxImageBytes = 1 << 20
	MaxImageSide  = 2000
)

// checkImage returns the content type of a complete PNG or JPEG within the limits.
func checkImage(data []byte) (string, error) {
	var c validate.Collector
	if len(data) == 0 || len(data) > MaxImageBytes {
		c.Add("data", "Ukuran gambar maksimal 1 MB.")
		return "", c.Err()
	}
	cfg, format, err := image.DecodeConfig(bytes.NewReader(data))
	if err != nil || (format != "png" && format != "jpeg") {
		c.Add("data", "Pakai gambar PNG atau JPG.")
		return "", c.Err()
	}
	// the size is checked before decoding, so a small file cannot expand into a huge bitmap
	if cfg.Width > MaxImageSide || cfg.Height > MaxImageSide {
		c.Add("data", "Lebar dan tinggi gambar maksimal 2000 piksel.")
		return "", c.Err()
	}
	if _, _, err := image.Decode(bytes.NewReader(data)); err != nil {
		c.Add("data", "File gambar rusak. Pilih file lain.")
		return "", c.Err()
	}
	return "image/" + format, nil
}

// Image returns an outlet image; ErrNotFound covers a missing image and another merchant's outlet.
func (s *Service) Image(ctx context.Context, outletID uuid.UUID, kind string) (dbq.GetOutletImageRow, error) {
	var row dbq.GetOutletImageRow
	err := db.InMerchantTx(ctx, s.pool, func(q *dbq.Queries) error {
		var err error
		row, err = q.GetOutletImage(ctx, dbq.GetOutletImageParams{OutletID: outletID, Kind: kind})
		return err
	})
	return row, imageErr(err)
}

// PutImage stores an image and its hash on the outlet, which sends the outlet to devices on their next pull.
func (s *Service) PutImage(ctx context.Context, outletID uuid.UUID, kind string, data []byte) (dbq.Outlet, error) {
	contentType, err := checkImage(data)
	if err != nil {
		return dbq.Outlet{}, err
	}
	sum := sha256.Sum256(data)
	hash := hex.EncodeToString(sum[:])
	var o dbq.Outlet
	err = db.InMerchantTx(ctx, s.pool, func(q *dbq.Queries) error {
		var err error
		// the outlet goes first: RLS answers no rows for another merchant's outlet
		if o, err = q.SetOutletImageHash(ctx, dbq.SetOutletImageHashParams{ID: outletID, Kind: kind, Hash: hash}); err != nil {
			return err
		}
		return q.UpsertOutletImage(ctx, dbq.UpsertOutletImageParams{OutletID: outletID, Kind: kind, ContentType: contentType, Hash: hash, Data: data})
	})
	return o, imageErr(err)
}

// DeleteImage removes an image; deleting a missing one is fine.
func (s *Service) DeleteImage(ctx context.Context, outletID uuid.UUID, kind string) (dbq.Outlet, error) {
	var o dbq.Outlet
	err := db.InMerchantTx(ctx, s.pool, func(q *dbq.Queries) error {
		var err error
		if o, err = q.SetOutletImageHash(ctx, dbq.SetOutletImageHashParams{ID: outletID, Kind: kind, Hash: ""}); err != nil {
			return err
		}
		return q.DeleteOutletImage(ctx, dbq.DeleteOutletImageParams{OutletID: outletID, Kind: kind})
	})
	return o, imageErr(err)
}

func imageErr(err error) error {
	if errors.Is(err, pgx.ErrNoRows) {
		return ErrNotFound
	}
	if err != nil {
		return fmt.Errorf("tenant: image: %w", err)
	}
	return nil
}
