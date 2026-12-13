package tenant

import (
	"context"
	"errors"
	"fmt"
	"regexp"
	"strings"
	"unicode/utf8"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgtype"

	"github.com/middleearthdev/tapumi-pos/internal/core/db"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
)

// Settings is the editable part of an outlet (backoffice → Settings).
type Settings struct {
	Name                  string
	Address               string
	Timezone              string
	BusinessDayStartsAt   string
	TaxRateBp             int
	TaxLabel              string
	TaxInclusive          bool
	ServiceRateBp         int
	ServiceTaxable        bool
	CashRoundingUnit      int
	CashRoundingMode      string
	ManualDiscountLimitBp int
	ReceiptHeader         string
	ReceiptFooter         string
	TaxNumber             string
}

// ValidationError lists invalid fields with an Indonesian message per field.
type ValidationError struct {
	Fields map[string]string
}

func (e *ValidationError) Error() string {
	parts := make([]string, 0, len(e.Fields))
	for k, v := range e.Fields {
		parts = append(parts, k+": "+v)
	}
	return "tenant: invalid settings: " + strings.Join(parts, "; ")
}

var clockRE = regexp.MustCompile(`^([01][0-9]|2[0-3]):[0-5][0-9]$`)

// Timezones are WIB, WITA and WIT.
var Timezones = map[string]bool{"Asia/Jakarta": true, "Asia/Makassar": true, "Asia/Jayapura": true}

// MaxTaxRateBp is the PBJT ceiling of UU 1/2022 (docs/ORDERS.md).
const MaxTaxRateBp = 1000

// Normalize trims text fields and returns every rule the settings break.
func (s Settings) Normalize() (Settings, error) {
	s.Name = strings.TrimSpace(s.Name)
	s.Address = strings.TrimSpace(s.Address)
	s.TaxLabel = strings.TrimSpace(s.TaxLabel)
	s.ReceiptHeader = strings.TrimSpace(s.ReceiptHeader)
	s.ReceiptFooter = strings.TrimSpace(s.ReceiptFooter)
	s.TaxNumber = strings.TrimSpace(s.TaxNumber)
	f := map[string]string{}
	textLen := func(field, v string, lo, hi int) {
		if n := utf8.RuneCountInString(v); n < lo || n > hi {
			if lo > 0 && n == 0 {
				f[field] = "Wajib diisi."
				return
			}
			f[field] = fmt.Sprintf("Maksimal %d karakter.", hi)
		}
	}
	textLen("name", s.Name, 1, 100)
	textLen("address", s.Address, 0, 300)
	textLen("taxLabel", s.TaxLabel, 1, 20)
	textLen("receiptHeader", s.ReceiptHeader, 0, 500)
	textLen("receiptFooter", s.ReceiptFooter, 0, 500)
	textLen("taxNumber", s.TaxNumber, 0, 40)
	if !Timezones[s.Timezone] {
		f["timezone"] = "Pilih WIB, WITA, atau WIT."
	}
	if !clockRE.MatchString(s.BusinessDayStartsAt) {
		f["businessDayStartsAt"] = "Format jam HH:MM, mis. 04:00."
	}
	if s.TaxRateBp < 0 || s.TaxRateBp > MaxTaxRateBp {
		f["taxRateBp"] = "Pajak 0–10%."
	}
	if s.ServiceRateBp < 0 || s.ServiceRateBp > 10000 {
		f["serviceRateBp"] = "Service 0–100%."
	}
	if s.ManualDiscountLimitBp < 0 || s.ManualDiscountLimitBp > 10000 {
		f["manualDiscountLimitBp"] = "Batas diskon 0–100%."
	}
	switch s.CashRoundingMode {
	case "none":
		if s.CashRoundingUnit != 0 {
			f["cashRoundingUnit"] = "Kosongkan bila tanpa pembulatan."
		}
	case "down", "nearest":
		if s.CashRoundingUnit != 100 && s.CashRoundingUnit != 500 && s.CashRoundingUnit != 1000 {
			f["cashRoundingUnit"] = "Pilih Rp100, Rp500, atau Rp1.000."
		}
	default:
		f["cashRoundingMode"] = "Pilih tanpa pembulatan, ke bawah, atau terdekat."
	}
	if len(f) > 0 {
		return s, &ValidationError{Fields: f}
	}
	return s, nil
}

// Outlets lists the context merchant's outlets.
func (s *Service) Outlets(ctx context.Context) ([]dbq.Outlet, error) {
	var out []dbq.Outlet
	err := db.InMerchantTx(ctx, s.pool, func(q *dbq.Queries) error {
		var err error
		out, err = q.ListOutlets(ctx)
		return err
	})
	if err != nil {
		return nil, fmt.Errorf("tenant: outlets: %w", err)
	}
	return out, nil
}

// UpdateSettings validates and saves outlet settings; devices receive them on their next pull.
func (s *Service) UpdateSettings(ctx context.Context, id uuid.UUID, in Settings) (dbq.Outlet, error) {
	in, err := in.Normalize()
	if err != nil {
		return dbq.Outlet{}, err
	}
	var o dbq.Outlet
	err = db.InMerchantTx(ctx, s.pool, func(q *dbq.Queries) error {
		var err error
		o, err = q.UpdateOutletSettings(ctx, dbq.UpdateOutletSettingsParams{
			ID: id, Name: in.Name, Address: in.Address, Timezone: in.Timezone,
			BusinessDayStartsAt: ParseClock(in.BusinessDayStartsAt),
			TaxRateBp:           int32(in.TaxRateBp), TaxLabel: in.TaxLabel, TaxInclusive: in.TaxInclusive, //nolint:gosec // bounded by Normalize
			ServiceRateBp: int32(in.ServiceRateBp), ServiceTaxable: in.ServiceTaxable, //nolint:gosec // bounded by Normalize
			CashRoundingUnit: int32(in.CashRoundingUnit), CashRoundingMode: in.CashRoundingMode, //nolint:gosec // bounded by Normalize
			ManualDiscountLimitBp: int32(in.ManualDiscountLimitBp), //nolint:gosec // bounded by Normalize
			ReceiptHeader:         in.ReceiptHeader, ReceiptFooter: in.ReceiptFooter, TaxNumber: in.TaxNumber,
		})
		return err
	})
	if errors.Is(err, pgx.ErrNoRows) {
		return dbq.Outlet{}, ErrNotFound
	}
	if err != nil {
		return dbq.Outlet{}, fmt.Errorf("tenant: update settings: %w", err)
	}
	return o, nil
}

// ParseClock turns a validated "HH:MM" into a Postgres time.
func ParseClock(hhmm string) pgtype.Time {
	h := int64(hhmm[0]-'0')*10 + int64(hhmm[1]-'0')
	m := int64(hhmm[3]-'0')*10 + int64(hhmm[4]-'0')
	return pgtype.Time{Microseconds: (h*60 + m) * 60_000_000, Valid: true}
}

// FormatClock renders a Postgres time as "HH:MM".
func FormatClock(t pgtype.Time) string {
	mins := t.Microseconds / 60_000_000
	return fmt.Sprintf("%02d:%02d", mins/60, mins%60)
}
