package tenant

import (
	"errors"
	"strings"
	"testing"
)

func valid() Settings {
	return Settings{
		Name: " Senja Kemang ", Timezone: "Asia/Jakarta", BusinessDayStartsAt: "04:00",
		TaxRateBp: 1000, TaxLabel: "PBJT", ServiceRateBp: 500, ServiceTaxable: true,
		CashRoundingMode: "none", CounterPreset: "kitchen", OrderTypes: []string{"take_away", "dine_in", "dine_in"},
		OrderName: "optional", PaymentMethods: []string{"transfer", "cash"}, CashOutLimit: 100000,
		BlindClose: true, IdleLockMinutes: 5,
	}
}

func TestNormalizeValid(t *testing.T) {
	s, err := valid().Normalize()
	if err != nil {
		t.Fatal(err)
	}
	if s.Name != "Senja Kemang" {
		t.Fatalf("name not trimmed: %q", s.Name)
	}
	if strings.Join(s.OrderTypes, ",") != "dine_in,take_away" || strings.Join(s.PaymentMethods, ",") != "cash,transfer" {
		t.Fatalf("lists not canonical: %v %v", s.OrderTypes, s.PaymentMethods)
	}
	r := valid()
	r.CashRoundingMode, r.CashRoundingUnit = "nearest", 500
	if _, err := r.Normalize(); err != nil {
		t.Fatalf("rounding to 500: %v", err)
	}
}

func TestNormalizeErrors(t *testing.T) {
	tests := []struct {
		field string
		edit  func(*Settings)
	}{
		{"name", func(s *Settings) { s.Name = "  " }},
		{"name", func(s *Settings) { s.Name = strings.Repeat("a", 101) }},
		{"timezone", func(s *Settings) { s.Timezone = "Asia/Singapore" }},
		{"counterPreset", func(s *Settings) { s.CounterPreset = "express" }},
		{"orderTypes", func(s *Settings) { s.OrderTypes = nil }},
		{"orderTypes", func(s *Settings) { s.OrderTypes = []string{"delivery"} }},
		{"orderName", func(s *Settings) { s.OrderName = "maybe" }},
		{"paymentMethods", func(s *Settings) { s.PaymentMethods = []string{} }},
		{"paymentMethods", func(s *Settings) { s.PaymentMethods = []string{"cash", "card_number"} }},
		{"cashOutLimit", func(s *Settings) { s.CashOutLimit = -1 }},
		{"idleLockMinutes", func(s *Settings) { s.IdleLockMinutes = 0 }},
		{"receiptItemLayout", func(s *Settings) { l := "fancy"; s.ReceiptItemLayout = &l }},
		{"idleLockMinutes", func(s *Settings) { s.IdleLockMinutes = 61 }},
		{"businessDayStartsAt", func(s *Settings) { s.BusinessDayStartsAt = "24:00" }},
		{"businessDayStartsAt", func(s *Settings) { s.BusinessDayStartsAt = "4:00" }},
		{"taxRateBp", func(s *Settings) { s.TaxRateBp = 1100 }},
		{"taxRateBp", func(s *Settings) { s.TaxRateBp = -1 }},
		{"serviceRateBp", func(s *Settings) { s.ServiceRateBp = 10001 }},
		{"taxLabel", func(s *Settings) { s.TaxLabel = "" }},
		{"cashRoundingUnit", func(s *Settings) { s.CashRoundingUnit = 100 }},
		{"cashRoundingUnit", func(s *Settings) { s.CashRoundingMode = "down"; s.CashRoundingUnit = 250 }},
		{"cashRoundingMode", func(s *Settings) { s.CashRoundingMode = "up"; s.CashRoundingUnit = 100 }},
		{"manualDiscountLimitBp", func(s *Settings) { s.ManualDiscountLimitBp = -5 }},
	}
	for _, tt := range tests {
		s := valid()
		tt.edit(&s)
		_, err := s.Normalize()
		var ve *ValidationError
		if !errors.As(err, &ve) || ve.Fields[tt.field] == "" {
			t.Errorf("%s: want error on %s, got %v", tt.field, tt.field, err)
		}
	}
}

func TestClockRoundTrip(t *testing.T) {
	for _, c := range []string{"00:00", "04:00", "23:59", "12:30"} {
		if got := FormatClock(ParseClock(c)); got != c {
			t.Errorf("%s -> %s", c, got)
		}
	}
}
