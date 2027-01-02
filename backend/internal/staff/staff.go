// Package staff manages owners, managers and cashiers with their outlets and PINs (docs/AUTH.md → Staf: PIN).
package staff

import (
	"context"
	"crypto/rand"
	"crypto/sha256"
	"crypto/subtle"
	"errors"
	"fmt"
	"math/big"
	"strings"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/middleearthdev/tapumi-pos/internal/core/clock"
	"github.com/middleearthdev/tapumi-pos/internal/core/db"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
	"github.com/middleearthdev/tapumi-pos/internal/core/ids"
	"github.com/middleearthdev/tapumi-pos/internal/core/pin"
	"github.com/middleearthdev/tapumi-pos/internal/core/validate"
)

// Roles.
const (
	RoleOwner   = "owner"
	RoleManager = "manager"
	RoleCashier = "cashier"
)

// PIN states shown in the backoffice.
const (
	PinNone              = "none"
	PinActivationPending = "activation_pending"
	PinSet               = "set"
)

// ActivationTTL is how long a PIN activation code works.
const ActivationTTL = 24 * time.Hour

// LockoutWindow is how long a reported lockout stays visible to the owner.
const LockoutWindow = 7 * 24 * time.Hour

// Errors.
var (
	ErrNotFound = errors.New("staff: not found")
	// ErrInactive means the staff member is deactivated and cannot get a code.
	ErrInactive = errors.New("staff: inactive")
	// ErrActivationInvalid covers a wrong, used or expired code without saying which.
	ErrActivationInvalid = errors.New("staff: activation code invalid")
)

// Member is a staff row for the backoffice.
type Member struct {
	ID        uuid.UUID
	Name      string
	Role      string
	Email     string
	OutletIDs []uuid.UUID
	Active    bool
	PinStatus string
	// Lockout is only filled by List.
	Lockout *Lockout
}

// Lockout is a tablet's report of five wrong PINs.
type Lockout struct {
	At         time.Time
	DeviceName string
}

// Input is what the backoffice sends.
type Input struct {
	Name      string
	Role      string
	OutletIDs []uuid.UUID
	Active    bool
}

// Service manages staff inside the request merchant.
type Service struct {
	pool  *pgxpool.Pool
	clock clock.Clock
}

// NewService returns a staff service.
func NewService(pool *pgxpool.Pool, c clock.Clock) *Service { return &Service{pool: pool, clock: c} }

func (s *Service) pinStatus(pinHash *string, expires *time.Time) string {
	switch {
	case pinHash != nil:
		return PinSet
	case expires != nil && s.clock.Now().Before(*expires):
		return PinActivationPending
	default:
		return PinNone
	}
}

func (s *Service) member(r dbq.ListStaffRow) Member {
	m := Member{ID: r.ID, Name: r.Name, Role: r.Role, OutletIDs: r.OutletIds, Active: r.Active, PinStatus: s.pinStatus(r.PinHash, r.ActivationExpiresAt)}
	if r.Email != nil {
		m.Email = *r.Email
	}
	if m.OutletIDs == nil {
		m.OutletIDs = []uuid.UUID{}
	}
	return m
}

// List returns every staff member of the merchant, owner first.
func (s *Service) List(ctx context.Context) ([]Member, error) {
	var out []Member
	err := db.InMerchantTx(ctx, s.pool, func(q *dbq.Queries) error {
		rows, err := q.ListStaff(ctx)
		if err != nil {
			return err
		}
		locks, err := q.ListLatestPinLockouts(ctx, s.clock.Now().Add(-LockoutWindow))
		if err != nil {
			return err
		}
		byStaff := make(map[uuid.UUID]*Lockout, len(locks))
		for _, l := range locks {
			byStaff[l.StaffID] = &Lockout{At: l.OccurredAt, DeviceName: l.DeviceName}
		}
		for _, r := range rows {
			m := s.member(r)
			m.Lockout = byStaff[r.ID]
			out = append(out, m)
		}
		return nil
	})
	return out, err
}

func normalize(in Input) (Input, *validate.Collector) {
	in.Name = strings.TrimSpace(in.Name)
	c := &validate.Collector{}
	c.Text("name", in.Name, 1, 60)
	seen := map[uuid.UUID]bool{}
	outlets := in.OutletIDs[:0:0]
	for _, o := range in.OutletIDs {
		if !seen[o] {
			outlets = append(outlets, o)
			seen[o] = true
		}
	}
	in.OutletIDs = outlets
	return in, c
}

func (s *Service) setOutlets(ctx context.Context, q *dbq.Queries, c *validate.Collector, id uuid.UUID, outlets []uuid.UUID) error {
	if len(outlets) > 0 {
		n, err := q.CountOutlets(ctx, outlets)
		if err != nil {
			return err
		}
		if int(n) != len(outlets) {
			c.Add("outletIds", "Outlet tidak ditemukan.")
		}
	}
	if err := c.Err(); err != nil {
		return err
	}
	if err := q.DeleteStaffOutlets(ctx, id); err != nil {
		return err
	}
	for _, o := range outlets {
		if err := q.InsertStaffOutlet(ctx, dbq.InsertStaffOutletParams{StaffID: id, OutletID: o}); err != nil {
			return err
		}
	}
	// outlet changes must reach devices, which pull staff rows by change_seq
	return q.TouchStaff(ctx, id)
}

func (s *Service) get(ctx context.Context, q *dbq.Queries, id uuid.UUID) (Member, error) {
	r, err := q.GetStaff(ctx, id)
	if errors.Is(err, pgx.ErrNoRows) {
		return Member{}, ErrNotFound
	}
	if err != nil {
		return Member{}, err
	}
	return s.member(dbq.ListStaffRow(r)), nil
}

// Create adds a manager or cashier.
func (s *Service) Create(ctx context.Context, in Input) (Member, error) {
	in, c := normalize(in)
	if in.Role != RoleManager && in.Role != RoleCashier {
		c.Add("role", "Pilih Manager atau Cashier.")
	}
	var out Member
	err := db.InMerchantTx(ctx, s.pool, func(q *dbq.Queries) error {
		id := ids.New()
		if c.Err() == nil {
			if err := q.InsertStaff(ctx, dbq.InsertStaffParams{ID: id, Name: in.Name, Role: in.Role}); err != nil {
				return err
			}
		}
		if err := s.setOutlets(ctx, q, c, id, in.OutletIDs); err != nil {
			return err
		}
		var err error
		out, err = s.get(ctx, q, id)
		return err
	})
	return out, err
}

// Update changes a member; deactivating clears the PIN, and the owner row keeps its role and stays active.
func (s *Service) Update(ctx context.Context, id uuid.UUID, in Input) (Member, error) {
	in, c := normalize(in)
	var out Member
	err := db.InMerchantTx(ctx, s.pool, func(q *dbq.Queries) error {
		cur, err := s.get(ctx, q, id)
		if err != nil {
			return err
		}
		if cur.Role == RoleOwner {
			if in.Role != RoleOwner {
				c.Add("role", "Peran owner tidak bisa diubah.")
			}
			if !in.Active {
				c.Add("active", "Owner tidak bisa dinonaktifkan.")
			}
		} else if in.Role != RoleManager && in.Role != RoleCashier {
			c.Add("role", "Pilih Manager atau Cashier.")
		}
		if c.Err() == nil {
			if err := q.UpdateStaff(ctx, dbq.UpdateStaffParams{ID: id, Name: in.Name, Role: in.Role, Active: in.Active}); err != nil {
				return err
			}
		}
		if err := s.setOutlets(ctx, q, c, id, in.OutletIDs); err != nil {
			return err
		}
		out, err = s.get(ctx, q, id)
		return err
	})
	return out, err
}

// IssueActivation clears the PIN and returns a one-time 8-digit code, shown to the owner once.
func (s *Service) IssueActivation(ctx context.Context, id uuid.UUID) (string, time.Time, error) {
	code, err := randomDigits(8)
	if err != nil {
		return "", time.Time{}, err
	}
	expires := s.clock.Now().Add(ActivationTTL)
	err = db.InMerchantTx(ctx, s.pool, func(q *dbq.Queries) error {
		cur, err := s.get(ctx, q, id)
		if err != nil {
			return err
		}
		if !cur.Active {
			return ErrInactive
		}
		h := sha256.Sum256([]byte(code))
		return q.SetStaffActivation(ctx, dbq.SetStaffActivationParams{ID: id, CodeHash: h[:], ExpiresAt: &expires})
	})
	if err != nil {
		return "", time.Time{}, err
	}
	return code, expires, nil
}

// Activate sets a PIN from a device of one of the staff's outlets.
func (s *Service) Activate(ctx context.Context, outletID, id uuid.UUID, code, newPin string) error {
	if !pin.Valid(newPin) {
		return pin.ErrInvalid
	}
	return db.InMerchantTx(ctx, s.pool, func(q *dbq.Queries) error {
		r, err := q.GetStaffForActivation(ctx, dbq.GetStaffForActivationParams{ID: id, OutletID: outletID})
		if errors.Is(err, pgx.ErrNoRows) {
			return ErrActivationInvalid
		}
		if err != nil {
			return err
		}
		h := sha256.Sum256([]byte(code))
		if r.ActivationCodeHash == nil || r.ActivationExpiresAt == nil || !s.clock.Now().Before(*r.ActivationExpiresAt) ||
			subtle.ConstantTimeCompare(h[:], r.ActivationCodeHash) != 1 {
			return ErrActivationInvalid
		}
		hash, err := pin.Hash(newPin)
		if err != nil {
			return err
		}
		return q.SetStaffPin(ctx, dbq.SetStaffPinParams{ID: id, PinHash: &hash})
	})
}

// Pulled is a staff row as a device of one outlet sees it.
type Pulled struct {
	ID                uuid.UUID
	Name              string
	Role              string
	PinHash           *string
	ActivationPending bool
	Deleted           bool
	Seq               int64
}

// ChangesAfter returns staff changed after a cursor; staff not at the outlet or inactive come back deleted with only their role, which the contract requires.
func (s *Service) ChangesAfter(ctx context.Context, q *dbq.Queries, outletID uuid.UUID, after int64, limit int32) ([]Pulled, error) {
	rows, err := q.PullStaff(ctx, dbq.PullStaffParams{OutletID: outletID, After: after, Lim: limit})
	if err != nil {
		return nil, err
	}
	out := make([]Pulled, len(rows))
	for i, r := range rows {
		p := Pulled{ID: r.ID, Role: r.Role, Seq: r.ChangeSeq, Deleted: !r.Active || !r.InOutlet}
		if !p.Deleted {
			p.Name, p.PinHash = r.Name, r.PinHash
			p.ActivationPending = s.pinStatus(r.PinHash, r.ActivationExpiresAt) == PinActivationPending
		}
		out[i] = p
	}
	return out, nil
}

func randomDigits(n int) (string, error) {
	var b strings.Builder
	for range n {
		d, err := rand.Int(rand.Reader, big.NewInt(10))
		if err != nil {
			return "", fmt.Errorf("staff: random: %w", err)
		}
		b.WriteByte("0123456789"[d.Int64()])
	}
	return b.String(), nil
}
