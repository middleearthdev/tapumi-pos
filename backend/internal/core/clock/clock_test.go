package clock

import (
	"testing"
	"time"
)

func TestFake(t *testing.T) {
	jakarta := time.FixedZone("WIB", 7*3600)
	start := time.Date(2026, 10, 16, 1, 15, 0, 0, jakarta)
	f := NewFake(start)

	if got := f.Now(); !got.Equal(start) || got.Location() != time.UTC {
		t.Fatalf("Now() = %v, want %v in UTC", got, start)
	}
	f.Advance(3 * time.Hour)
	if want := start.Add(3 * time.Hour); !f.Now().Equal(want) {
		t.Fatalf("after Advance Now() = %v, want %v", f.Now(), want)
	}
	other := time.Date(2027, 1, 1, 0, 0, 0, 0, time.UTC)
	f.Set(other)
	if !f.Now().Equal(other) {
		t.Fatalf("after Set Now() = %v, want %v", f.Now(), other)
	}
}

func TestRealIsUTC(t *testing.T) {
	if loc := (Real{}).Now().Location(); loc != time.UTC {
		t.Fatalf("Real.Now() location = %v, want UTC", loc)
	}
}
