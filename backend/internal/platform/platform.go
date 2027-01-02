// Package platform lets the Tapumi team onboard merchants and watch devices across tenants (docs/ADMIN.md).
package platform

import (
	"bytes"
	"context"
	"errors"
	"regexp"
	"strings"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/middleearthdev/tapumi-pos/internal/auth"
	"github.com/middleearthdev/tapumi-pos/internal/core/clock"
	"github.com/middleearthdev/tapumi-pos/internal/core/db"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
	"github.com/middleearthdev/tapumi-pos/internal/core/ids"
	"github.com/middleearthdev/tapumi-pos/internal/core/pii"
	"github.com/middleearthdev/tapumi-pos/internal/core/validate"
	"github.com/middleearthdev/tapumi-pos/internal/tenant"
)

// StaleAfter matches the sync warning owners see in Reports.
const StaleAfter = 24 * time.Hour

// AuditPage is how many audit entries one request returns.
const AuditPage = 50

// Errors returned by the service.
var (
	ErrNotFound = errors.New("platform: not found")
	// ErrOwnerEmailTaken means the email already owns another merchant; a session opens only one.
	ErrOwnerEmailTaken = errors.New("platform: owner email taken")
	ErrAdminExists     = errors.New("platform: admin exists")
	// ErrOwnAccount keeps at least the acting admin active.
	ErrOwnAccount = errors.New("platform: own account")
)

// Service runs as the table owner, outside RLS; only admin routes and cmd/admin may call it.
type Service struct {
	Pool  *pgxpool.Pool
	Clock clock.Clock
	// PII encrypts owner phone numbers; cmd/admin leaves it nil because it only adds admins.
	PII *pii.Keys
}

// NewMerchant is a merchant with its owner and first outlet.
type NewMerchant struct {
	Name, OwnerName, OwnerEmail, OwnerPhone, OutletName, Timezone string
}

// Merchant is one merchant without any sales figures.
type Merchant struct {
	Row   dbq.Merchant
	Owner dbq.GetMerchantOwnerRow
	// OwnerPhone is decrypted from Row.OwnerPhoneEnc.
	OwnerPhone string
	Outlets    []dbq.AdminListOutletsRow
	Devices    []dbq.AdminListDevicesRow
}

// audit never carries owner names, emails or phone numbers: the log cannot be erased.
type audit struct {
	action   string
	merchant uuid.UUID
	admin    uuid.UUID
	detail   string
	reason   string
}

func (s *Service) log(ctx context.Context, q *dbq.Queries, adminID uuid.UUID, a audit) error {
	return q.InsertAdminAudit(ctx, dbq.InsertAdminAuditParams{
		ID: ids.New(), AdminID: nullID(adminID), Action: a.action, MerchantID: nullID(a.merchant),
		TargetAdminID: nullID(a.admin), Detail: a.detail, Reason: a.reason, CreatedAt: s.Clock.Now(),
	})
}

func nullID(id uuid.UUID) uuid.NullUUID { return uuid.NullUUID{UUID: id, Valid: id != uuid.Nil} }

func (s *Service) staleBefore() time.Time { return s.Clock.Now().Add(-StaleAfter) }

// Merchants lists every merchant.
func (s *Service) Merchants(ctx context.Context) ([]dbq.AdminListMerchantsRow, error) {
	return dbq.New(s.Pool).AdminListMerchants(ctx, s.staleBefore())
}

// Devices lists every cashier device.
func (s *Service) Devices(ctx context.Context) ([]dbq.AdminListDevicesRow, error) {
	return dbq.New(s.Pool).AdminListDevices(ctx, dbq.AdminListDevicesParams{StaleBefore: s.staleBefore()})
}

// Merchant returns one merchant.
func (s *Service) Merchant(ctx context.Context, id uuid.UUID) (Merchant, error) {
	var m Merchant
	err := db.InTx(ctx, s.Pool, func(q *dbq.Queries) error {
		var err error
		m, err = s.load(ctx, q, id)
		return err
	})
	return m, err
}

func (s *Service) load(ctx context.Context, q *dbq.Queries, id uuid.UUID) (m Merchant, err error) {
	if m.Row, err = lockMerchant(ctx, q, id); err != nil {
		return m, err
	}
	if m.OwnerPhone, err = s.PII.OpenPhone(m.Row.OwnerPhoneEnc); err != nil {
		return m, err
	}
	if m.Owner, err = q.GetMerchantOwner(ctx, id); err != nil && !errors.Is(err, pgx.ErrNoRows) {
		return m, err
	}
	if m.Outlets, err = q.AdminListOutlets(ctx, nullID(id)); err != nil {
		return m, err
	}
	m.Devices, err = q.AdminListDevices(ctx, dbq.AdminListDevicesParams{StaleBefore: s.staleBefore(), MerchantID: nullID(id)})
	return m, err
}

func lockMerchant(ctx context.Context, q *dbq.Queries, id uuid.UUID) (dbq.Merchant, error) {
	m, err := q.LockMerchant(ctx, id)
	if errors.Is(err, pgx.ErrNoRows) {
		return m, ErrNotFound
	}
	return m, err
}

// CreateMerchant stores the merchant, its owner and its first Counter outlet together.
func (s *Service) CreateMerchant(ctx context.Context, adminID uuid.UUID, in NewMerchant) (Merchant, error) {
	var c validate.Collector
	in.Name = text(&c, "name", in.Name, 100)
	in.OwnerName = text(&c, "ownerName", in.OwnerName, 60)
	in.OwnerEmail = email(&c, "ownerEmail", in.OwnerEmail)
	in.OwnerPhone = phone(&c, "ownerPhone", in.OwnerPhone)
	if in.OwnerPhone == "" {
		c.Add("ownerPhone", "Wajib diisi.")
	}
	in.OutletName = text(&c, "outletName", in.OutletName, 100)
	timezone(&c, in.Timezone)
	if err := c.Err(); err != nil {
		return Merchant{}, err
	}
	phoneEnc, phoneHash, err := s.PII.SealPhone(in.OwnerPhone)
	if err != nil {
		return Merchant{}, err
	}
	id := ids.New()
	var out Merchant
	err = db.InTx(ctx, s.Pool, func(q *dbq.Queries) error {
		if err := ownerEmailFree(ctx, q, in.OwnerEmail, id); err != nil {
			return err
		}
		if err := q.InsertMerchant(ctx, dbq.InsertMerchantParams{ID: id, Name: in.Name, OwnerPhoneEnc: phoneEnc, OwnerPhoneHash: phoneHash}); err != nil {
			return err
		}
		if err := q.UpsertOwner(ctx, dbq.UpsertOwnerParams{ID: ids.New(), MerchantID: id, Name: in.OwnerName, Email: &in.OwnerEmail}); err != nil {
			return err
		}
		if err := addOutlet(ctx, q, id, in.OutletName, in.Timezone); err != nil {
			return err
		}
		if err := s.log(ctx, q, adminID, audit{action: "merchant.created", merchant: id, detail: "Outlet " + in.OutletName}); err != nil {
			return err
		}
		var err error
		out, err = s.load(ctx, q, id)
		return err
	})
	return out, err
}

// UpdateMerchant renames, deactivates or reactivates a merchant; deactivating needs a reason.
func (s *Service) UpdateMerchant(ctx context.Context, adminID, id uuid.UUID, name string, active bool, reason string) (Merchant, error) {
	var c validate.Collector
	name = text(&c, "name", name, 100)
	if err := c.Err(); err != nil {
		return Merchant{}, err
	}
	return s.change(ctx, id, func(q *dbq.Queries, m dbq.Merchant) error {
		disabledAt := m.DisabledAt
		var logs []audit
		if name != m.Name {
			logs = append(logs, audit{action: "merchant.renamed", merchant: id, detail: m.Name + " → " + name})
		}
		switch {
		case active && disabledAt != nil:
			disabledAt = nil
			logs = append(logs, audit{action: "merchant.activated", merchant: id})
		case !active && disabledAt == nil:
			why, err := required(reason)
			if err != nil {
				return err
			}
			now := s.Clock.Now()
			disabledAt = &now
			logs = append(logs, audit{action: "merchant.deactivated", merchant: id, reason: why})
		}
		if len(logs) == 0 {
			return nil
		}
		if err := q.AdminUpdateMerchant(ctx, dbq.AdminUpdateMerchantParams{ID: id, Name: name, DisabledAt: disabledAt}); err != nil {
			return err
		}
		for _, l := range logs {
			if err := s.log(ctx, q, adminID, l); err != nil {
				return err
			}
		}
		return nil
	})
}

// UpdateOwner changes the owner; a new email needs a reason and signs the previous Google account out.
func (s *Service) UpdateOwner(ctx context.Context, adminID, id uuid.UUID, name, addr, tel, reason string) (Merchant, error) {
	var c validate.Collector
	name = text(&c, "name", name, 60)
	addr = email(&c, "email", addr)
	tel = phone(&c, "phone", tel)
	if err := c.Err(); err != nil {
		return Merchant{}, err
	}
	phoneEnc, phoneHash, err := s.PII.SealPhone(tel)
	if err != nil {
		return Merchant{}, err
	}
	return s.change(ctx, id, func(q *dbq.Queries, m dbq.Merchant) error {
		owner, err := q.GetMerchantOwner(ctx, id)
		if errors.Is(err, pgx.ErrNoRows) {
			return ErrNotFound
		}
		if err != nil {
			return err
		}
		old := ""
		if owner.Email != nil {
			old = *owner.Email
		}
		var changed []string
		why := ""
		if owner.Name != name {
			changed = append(changed, "Nama")
		}
		if old != addr {
			changed = append(changed, "Email")
			if why, err = required(reason); err != nil {
				return err
			}
		}
		if !bytes.Equal(m.OwnerPhoneHash, phoneHash) {
			changed = append(changed, "WhatsApp")
			if err := q.SetOwnerPhone(ctx, dbq.SetOwnerPhoneParams{ID: id, OwnerPhoneEnc: phoneEnc, OwnerPhoneHash: phoneHash}); err != nil {
				return err
			}
		}
		if len(changed) == 0 {
			return nil
		}
		if err := ownerEmailFree(ctx, q, addr, id); err != nil {
			return err
		}
		if err := q.AdminUpdateOwner(ctx, dbq.AdminUpdateOwnerParams{ID: owner.ID, Name: name, Email: &addr}); err != nil {
			return err
		}
		if old != addr {
			if err := q.RevokeOwnerSessions(ctx, dbq.RevokeOwnerSessionsParams{RevokedAt: s.Clock.Now(), StaffID: owner.ID}); err != nil {
				return err
			}
		}
		return s.log(ctx, q, adminID, audit{action: "owner.updated", merchant: id, detail: strings.Join(changed, ", "), reason: why})
	})
}

// CreateOutlet adds a Counter outlet; the owner fills in tax and receipt details in the backoffice.
func (s *Service) CreateOutlet(ctx context.Context, adminID, id uuid.UUID, name, tz string) (Merchant, error) {
	var c validate.Collector
	name = text(&c, "name", name, 100)
	timezone(&c, tz)
	if err := c.Err(); err != nil {
		return Merchant{}, err
	}
	return s.change(ctx, id, func(q *dbq.Queries, _ dbq.Merchant) error {
		if err := addOutlet(ctx, q, id, name, tz); err != nil {
			return err
		}
		return s.log(ctx, q, adminID, audit{action: "outlet.created", merchant: id, detail: name})
	})
}

func (s *Service) change(ctx context.Context, id uuid.UUID, fn func(q *dbq.Queries, m dbq.Merchant) error) (Merchant, error) {
	var out Merchant
	err := db.InTx(ctx, s.Pool, func(q *dbq.Queries) error {
		m, err := lockMerchant(ctx, q, id)
		if err != nil {
			return err
		}
		if err := fn(q, m); err != nil {
			return err
		}
		out, err = s.load(ctx, q, id)
		return err
	})
	return out, err
}

// addOutlet also assigns the owner so they can get a PIN on its devices.
func addOutlet(ctx context.Context, q *dbq.Queries, merchantID uuid.UUID, name, tz string) error {
	id := ids.New()
	if err := q.AdminInsertOutlet(ctx, dbq.AdminInsertOutletParams{ID: id, MerchantID: merchantID, Name: name, Timezone: tz}); err != nil {
		return err
	}
	return q.AssignOwnersToOutlet(ctx, dbq.AssignOwnersToOutletParams{OutletID: id, MerchantID: merchantID})
}

// ownerEmailFree serializes on a lock so two requests cannot both take the same email.
func ownerEmailFree(ctx context.Context, q *dbq.Queries, addr string, merchantID uuid.UUID) error {
	if err := q.LockOwnerEmails(ctx); err != nil {
		return err
	}
	taken, err := q.OwnerEmailTaken(ctx, dbq.OwnerEmailTakenParams{Email: &addr, MerchantID: merchantID})
	if err != nil {
		return err
	}
	if taken {
		return ErrOwnerEmailTaken
	}
	return nil
}

// Audit returns one page, newest first; more is true when older entries remain.
func (s *Service) Audit(ctx context.Context, f dbq.ListAdminAuditParams) (rows []dbq.ListAdminAuditRow, more bool, err error) {
	f.Lim = AuditPage + 1
	rows, err = dbq.New(s.Pool).ListAdminAudit(ctx, f)
	if len(rows) > AuditPage {
		return rows[:AuditPage], true, err
	}
	return rows, false, err
}

// Admins lists the platform admins.
func (s *Service) Admins(ctx context.Context) ([]dbq.PlatformAdmin, error) {
	return dbq.New(s.Pool).ListPlatformAdmins(ctx)
}

// AddAdmin lets an email sign in; adminID is uuid.Nil from cmd/admin.
func (s *Service) AddAdmin(ctx context.Context, adminID uuid.UUID, name, addr string) error {
	var c validate.Collector
	name = text(&c, "name", name, 60)
	addr = email(&c, "email", addr)
	if err := c.Err(); err != nil {
		return err
	}
	id := ids.New()
	return db.InTx(ctx, s.Pool, func(q *dbq.Queries) error {
		n, err := q.InsertPlatformAdmin(ctx, dbq.InsertPlatformAdminParams{ID: id, Email: addr, Name: name})
		if err != nil {
			return err
		}
		if n == 0 {
			return ErrAdminExists
		}
		return s.log(ctx, q, adminID, audit{action: "admin.added", admin: id})
	})
}

// SetAdminActive deactivates or reactivates another admin; deactivating ends their sessions.
func (s *Service) SetAdminActive(ctx context.Context, adminID, id uuid.UUID, active bool) error {
	if adminID == id && !active {
		return ErrOwnAccount
	}
	return db.InTx(ctx, s.Pool, func(q *dbq.Queries) error {
		a, err := q.LockPlatformAdmin(ctx, id)
		if errors.Is(err, pgx.ErrNoRows) {
			return ErrNotFound
		}
		if err != nil || a.Active == active {
			return err
		}
		if err := q.SetPlatformAdminActive(ctx, dbq.SetPlatformAdminActiveParams{ID: id, Active: active}); err != nil {
			return err
		}
		action := "admin.activated"
		if !active {
			action = "admin.deactivated"
			if err := q.RevokeAdminSessions(ctx, dbq.RevokeAdminSessionsParams{RevokedAt: s.Clock.Now(), AdminID: id}); err != nil {
				return err
			}
		}
		return s.log(ctx, q, adminID, audit{action: action, admin: id})
	})
}

func text(c *validate.Collector, field, v string, maxLen int) string {
	v = strings.TrimSpace(v)
	c.Text(field, v, 1, maxLen)
	return v
}

func email(c *validate.Collector, field, v string) string {
	addr, err := auth.NormalizeEmail(v)
	if err != nil {
		c.Add(field, "Isi alamat email Google yang benar.")
	}
	return addr
}

var phoneRE = regexp.MustCompile(`^\+[1-9][0-9]{7,14}$`)

// phone stores 0812… and 62812… as +62812…; empty stays empty.
func phone(c *validate.Collector, field, v string) string {
	v = strings.NewReplacer(" ", "", "-", "", "(", "", ")", "", ".", "").Replace(v)
	switch {
	case v == "":
		return ""
	case strings.HasPrefix(v, "0"):
		v = "+62" + v[1:]
	case strings.HasPrefix(v, "62"):
		v = "+" + v
	}
	if !phoneRE.MatchString(v) {
		c.Add(field, "Isi nomor WhatsApp yang benar, mis. 0812 3456 7890.")
	}
	return v
}

func required(reason string) (string, error) {
	var c validate.Collector
	reason = text(&c, "reason", reason, 300)
	return reason, c.Err()
}

func timezone(c *validate.Collector, tz string) {
	if !tenant.Timezones[tz] {
		c.Add("timezone", "Pilih WIB, WITA, atau WIT.")
	}
}
