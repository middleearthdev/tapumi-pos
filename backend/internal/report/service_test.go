package report

import (
	"testing"
	"time"
)

func date(s string) time.Time {
	t, _ := time.Parse(time.DateOnly, s)
	return t
}

func TestPreviousPeriodHasTheSameLength(t *testing.T) {
	for _, c := range []struct{ from, to, prevFrom, prevTo string }{
		{"2026-12-14", "2026-12-14", "2026-12-13", "2026-12-13"},
		{"2026-12-01", "2026-12-31", "2026-10-31", "2026-11-30"},
		{"2026-03-01", "2026-03-07", "2026-02-22", "2026-02-28"},
	} {
		p := Period{From: date(c.from), To: date(c.to)}.Previous()
		if !p.From.Equal(date(c.prevFrom)) || !p.To.Equal(date(c.prevTo)) {
			t.Errorf("%s..%s: previous = %s..%s", c.from, c.to, p.From.Format(time.DateOnly), p.To.Format(time.DateOnly))
		}
	}
}

func TestPeriodValidate(t *testing.T) {
	ok := Period{From: date("2026-01-01"), To: date("2026-12-31")}
	if err := ok.Validate(); err != nil {
		t.Errorf("full year: %v", err)
	}
	if err := (Period{From: date("2026-01-02"), To: date("2026-01-01")}).Validate(); err == nil {
		t.Error("reversed range accepted")
	}
	if err := (Period{From: date("2025-01-01"), To: date("2026-12-31")}).Validate(); err == nil {
		t.Error("two years accepted")
	}
}

func TestTotals(t *testing.T) {
	x := Totals{Orders: 3, Total: 100_000, Rounding: -1, RefundAmount: 20_000}
	if x.Received() != 79_999 || x.Average() != 33_333 {
		t.Errorf("received = %d, average = %d", x.Received(), x.Average())
	}
	if (Totals{Orders: 2, Total: 5}).Average() != 3 || (Totals{}).Average() != 0 {
		t.Error("average rounds half up and is 0 without orders")
	}
}
