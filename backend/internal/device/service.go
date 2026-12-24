// Package device pairs and authenticates cashier devices (docs/AUTH.md → Perangkat kasir).
package device

import (
	"context"
	"crypto/rand"
	"crypto/sha256"
	"encoding/base64"
	"errors"
	"fmt"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/middleearthdev/tapumi-pos/internal/core/clock"
	"github.com/middleearthdev/tapumi-pos/internal/core/db"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
)

// Errors returned by Authenticate.
var (
	ErrUnknownToken = errors.New("device: unknown token")
	ErrRevoked      = errors.New("device: revoked")
)

// Device is the authenticated caller of /v1/device/*.
type Device struct {
	ID         uuid.UUID
	MerchantID uuid.UUID
	OutletID   uuid.UUID
	Name       string
	Code       string
	// RevokedAt is set only on the push route, which still takes events from before the revoke.
	RevokedAt *time.Time
}

// Service looks devices up by token.
type Service struct {
	pool  *pgxpool.Pool
	clock clock.Clock
}

// NewService returns a Service.
func NewService(pool *pgxpool.Pool, c clock.Clock) *Service { return &Service{pool: pool, clock: c} }

// NewToken returns a random bearer token and the hash stored in devices.token_hash.
func NewToken() (token string, hash []byte) {
	b := make([]byte, 32)
	if _, err := rand.Read(b); err != nil {
		panic("device: crypto/rand failed: " + err.Error())
	}
	token = base64.RawURLEncoding.EncodeToString(b)
	return token, HashToken(token)
}

// HashToken is the only form of a device token the server keeps.
func HashToken(token string) []byte {
	h := sha256.Sum256([]byte(token))
	return h[:]
}

// Authenticate resolves a bearer token and records when the device was last seen.
func (s *Service) Authenticate(ctx context.Context, token, appVersion string) (Device, error) {
	if token == "" {
		return Device{}, ErrUnknownToken
	}
	var d dbq.Device
	err := db.InTx(ctx, s.pool, func(q *dbq.Queries) error {
		var err error
		d, err = q.GetDeviceByTokenHash(ctx, HashToken(token))
		if err != nil || d.RevokedAt != nil {
			return err
		}
		var version *string
		if appVersion != "" {
			version = &appVersion
		}
		return q.TouchDevice(ctx, dbq.TouchDeviceParams{SeenAt: s.clock.Now(), AppVersion: version, ID: d.ID})
	})
	switch {
	case errors.Is(err, pgx.ErrNoRows):
		return Device{}, ErrUnknownToken
	case err != nil:
		return Device{}, fmt.Errorf("device: authenticate: %w", err)
	case d.RevokedAt != nil:
		return Device{ID: d.ID, MerchantID: d.MerchantID, OutletID: d.OutletID, Name: d.Name, Code: d.DeviceCode, RevokedAt: d.RevokedAt}, ErrRevoked
	}
	return Device{ID: d.ID, MerchantID: d.MerchantID, OutletID: d.OutletID, Name: d.Name, Code: d.DeviceCode}, nil
}
