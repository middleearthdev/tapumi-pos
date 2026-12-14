package device

import (
	"context"
	"crypto/rand"
	"encoding/json"
	"errors"
	"fmt"
	"math/big"
	"strings"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgconn"
	"github.com/redis/go-redis/v9"

	"github.com/middleearthdev/tapumi-pos/internal/core/db"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
	"github.com/middleearthdev/tapumi-pos/internal/core/ids"
	"github.com/middleearthdev/tapumi-pos/internal/core/tenantctx"
)

// PairingTTL is how long a pairing code can be claimed.
const PairingTTL = 5 * time.Minute

// QRPrefix starts the QR payload so the scanner ignores unrelated codes.
const QRPrefix = "tapumipos-pair:"

// codeAlphabet leaves out 0/O, 1/I/L so codes typed by hand are not misread.
const codeAlphabet = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

// Pairing errors.
var (
	ErrPairingNotFound = errors.New("device: pairing not found")
	ErrNoDeviceCode    = errors.New("device: no free device code in this outlet")
	ErrNotFound        = errors.New("device: not found")
)

// Pairing statuses.
const (
	PairingPending = "pending"
	PairingPaired  = "paired"
	PairingExpired = "expired"
)

// Pairing is a started pairing as the backoffice sees it.
type Pairing struct {
	ID        uuid.UUID
	Code      string
	ExpiresAt time.Time
}

// pairingState lives in Redis only: losing it just means starting the pairing again.
type pairingState struct {
	MerchantID uuid.UUID  `json:"merchantId"`
	OutletID   uuid.UUID  `json:"outletId"`
	Name       string     `json:"name"`
	Code       string     `json:"code"`
	ExpiresAt  time.Time  `json:"expiresAt"`
	DeviceID   *uuid.UUID `json:"deviceId,omitempty"`
	Cancelled  bool       `json:"cancelled,omitempty"`
}

// Pairer issues and claims pairing codes.
type Pairer struct {
	Svc   *Service
	Redis *redis.Client
}

func codeKey(code string) string   { return "device:pairing:code:" + code }
func stateKey(id uuid.UUID) string { return "device:pairing:" + id.String() }

// Start creates a pairing for an outlet of the context merchant.
func (p *Pairer) Start(ctx context.Context, outletID uuid.UUID, name string) (Pairing, error) {
	merchantID, ok := tenantctx.MerchantID(ctx)
	if !ok {
		return Pairing{}, errors.New("device: no merchant in context")
	}
	err := db.InMerchantTx(ctx, p.Svc.pool, func(q *dbq.Queries) error {
		_, err := q.GetOutlet(ctx, outletID)
		return err
	})
	if errors.Is(err, pgx.ErrNoRows) {
		return Pairing{}, ErrNotFound
	}
	if err != nil {
		return Pairing{}, err
	}
	pr := Pairing{ID: ids.New(), ExpiresAt: p.Svc.clock.Now().Add(PairingTTL)}
	for range 5 {
		if pr.Code, err = randomCode(6); err != nil {
			return Pairing{}, err
		}
		ok, err := p.Redis.SetNX(ctx, codeKey(pr.Code), pr.ID.String(), PairingTTL).Result()
		if err != nil {
			return Pairing{}, err
		}
		if ok {
			raw, err := json.Marshal(pairingState{MerchantID: merchantID, OutletID: outletID, Name: name, Code: pr.Code, ExpiresAt: pr.ExpiresAt})
			if err != nil {
				return Pairing{}, err
			}
			// the state outlives the code so the backoffice can still see "paired" after the claim
			return pr, p.Redis.Set(ctx, stateKey(pr.ID), raw, 2*PairingTTL).Err()
		}
	}
	return Pairing{}, errors.New("device: could not allocate a pairing code")
}

func (p *Pairer) state(ctx context.Context, id uuid.UUID) (pairingState, error) {
	raw, err := p.Redis.Get(ctx, stateKey(id)).Bytes()
	if errors.Is(err, redis.Nil) {
		return pairingState{}, ErrPairingNotFound
	}
	if err != nil {
		return pairingState{}, err
	}
	var st pairingState
	return st, json.Unmarshal(raw, &st)
}

// Status reports whether a pairing of the context merchant's outlet was claimed.
func (p *Pairer) Status(ctx context.Context, outletID, id uuid.UUID) (string, *dbq.Device, error) {
	merchantID, _ := tenantctx.MerchantID(ctx)
	st, err := p.state(ctx, id)
	if errors.Is(err, ErrPairingNotFound) {
		return PairingExpired, nil, nil
	}
	if err != nil {
		return "", nil, err
	}
	if st.MerchantID != merchantID || st.OutletID != outletID {
		return "", nil, ErrPairingNotFound
	}
	if st.DeviceID != nil {
		var d dbq.Device
		err := db.InMerchantTx(ctx, p.Svc.pool, func(q *dbq.Queries) error {
			var err error
			d, err = q.GetOutletDevice(ctx, dbq.GetOutletDeviceParams{ID: *st.DeviceID, OutletID: outletID})
			return err
		})
		if err != nil {
			return "", nil, err
		}
		return PairingPaired, &d, nil
	}
	if st.Cancelled || !p.Svc.clock.Now().Before(st.ExpiresAt) {
		return PairingExpired, nil, nil
	}
	return PairingPending, nil, nil
}

// Cancel invalidates a pending code.
func (p *Pairer) Cancel(ctx context.Context, outletID, id uuid.UUID) error {
	merchantID, _ := tenantctx.MerchantID(ctx)
	st, err := p.state(ctx, id)
	if err != nil {
		return err
	}
	if st.MerchantID != merchantID || st.OutletID != outletID || st.DeviceID != nil {
		return ErrPairingNotFound
	}
	st.Cancelled = true
	raw, _ := json.Marshal(st)
	if err := p.Redis.Set(ctx, stateKey(id), raw, redis.KeepTTL).Err(); err != nil {
		return err
	}
	return p.Redis.Del(ctx, codeKey(st.Code)).Err()
}

// NormalizeCode accepts the bare code or the whole QR payload, any case, with spaces.
func NormalizeCode(raw string) string {
	c := strings.ToUpper(strings.TrimSpace(raw))
	c = strings.TrimPrefix(c, strings.ToUpper(QRPrefix))
	return strings.ReplaceAll(strings.ReplaceAll(c, " ", ""), "-", "")
}

// Claimed is a new device with its token, returned once.
type Claimed struct {
	Token  string
	Device dbq.Device
	Outlet dbq.Outlet
}

// Claim takes a code atomically, creates the device and assigns it a free device code.
func (p *Pairer) Claim(ctx context.Context, rawCode string) (Claimed, error) {
	code := NormalizeCode(rawCode)
	if len(code) != 6 {
		return Claimed{}, ErrPairingNotFound
	}
	idStr, err := p.Redis.GetDel(ctx, codeKey(code)).Result()
	if errors.Is(err, redis.Nil) {
		return Claimed{}, ErrPairingNotFound
	}
	if err != nil {
		return Claimed{}, err
	}
	id, err := uuid.Parse(idStr)
	if err != nil {
		return Claimed{}, ErrPairingNotFound
	}
	st, err := p.state(ctx, id)
	if err != nil {
		return Claimed{}, err
	}
	if st.Cancelled || st.DeviceID != nil || !p.Svc.clock.Now().Before(st.ExpiresAt) {
		return Claimed{}, ErrPairingNotFound
	}
	token, hash := NewToken()
	var out Claimed
	ctx = tenantctx.WithMerchant(ctx, st.MerchantID)
	// a concurrent pairing can take the same free code; the unique index makes the loser retry
	for range 3 {
		err = db.InMerchantTx(ctx, p.Svc.pool, func(q *dbq.Queries) error {
			used, err := q.UsedDeviceCodes(ctx, st.OutletID)
			if err != nil {
				return err
			}
			dc, ok := FreeDeviceCode(used)
			if !ok {
				return ErrNoDeviceCode
			}
			if out.Device, err = q.InsertDevice(ctx, dbq.InsertDeviceParams{
				ID: ids.New(), OutletID: st.OutletID, Name: st.Name, DeviceCode: dc, TokenHash: hash,
			}); err != nil {
				return err
			}
			out.Outlet, err = q.GetOutlet(ctx, st.OutletID)
			return err
		})
		var pgErr *pgconn.PgError
		if !errors.As(err, &pgErr) || pgErr.Code != "23505" {
			break
		}
	}
	if err != nil {
		return Claimed{}, err
	}
	out.Token = token
	st.DeviceID = &out.Device.ID
	raw, _ := json.Marshal(st)
	if err := p.Redis.Set(ctx, stateKey(id), raw, redis.KeepTTL).Err(); err != nil {
		return Claimed{}, fmt.Errorf("device: mark pairing claimed: %w", err)
	}
	return out, nil
}

// FreeDeviceCode returns the first of A1…A9, B1…Z9 never used in the outlet; revoked codes stay taken so receipt numbers never repeat.
func FreeDeviceCode(used []string) (string, bool) {
	taken := make(map[string]bool, len(used))
	for _, u := range used {
		taken[strings.TrimSpace(u)] = true
	}
	for l := 'A'; l <= 'Z'; l++ {
		for d := '1'; d <= '9'; d++ {
			c := string([]rune{l, d})
			if !taken[c] {
				return c, true
			}
		}
	}
	return "", false
}

func randomCode(n int) (string, error) {
	var b strings.Builder
	for range n {
		i, err := rand.Int(rand.Reader, big.NewInt(int64(len(codeAlphabet))))
		if err != nil {
			return "", err
		}
		b.WriteByte(codeAlphabet[i.Int64()])
	}
	return b.String(), nil
}

// List returns an outlet's devices, active first.
func (s *Service) List(ctx context.Context, outletID uuid.UUID) ([]dbq.Device, error) {
	var out []dbq.Device
	err := db.InMerchantTx(ctx, s.pool, func(q *dbq.Queries) error {
		if _, err := q.GetOutlet(ctx, outletID); err != nil {
			return err
		}
		var err error
		out, err = q.ListOutletDevices(ctx, outletID)
		return err
	})
	if errors.Is(err, pgx.ErrNoRows) {
		return nil, ErrNotFound
	}
	return out, err
}

// Revoke stops a device's token; its unsynced sales stay on the tablet (docs/OFFLINE_SYNC.md → Konflik).
func (s *Service) Revoke(ctx context.Context, outletID, id uuid.UUID) error {
	return db.InMerchantTx(ctx, s.pool, func(q *dbq.Queries) error {
		n, err := q.RevokeDevice(ctx, dbq.RevokeDeviceParams{RevokedAt: s.clock.Now(), ID: id, OutletID: outletID})
		if err == nil && n == 0 {
			return ErrNotFound
		}
		return err
	})
}

// MarkSynced records a successful pull.
func (s *Service) MarkSynced(ctx context.Context, q *dbq.Queries, id uuid.UUID) error {
	return q.MarkDeviceSynced(ctx, dbq.MarkDeviceSyncedParams{SyncedAt: s.clock.Now(), ID: id})
}
