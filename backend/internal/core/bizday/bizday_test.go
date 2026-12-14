package bizday

import (
	"encoding/json"
	"os"
	"testing"
	"time"
)

func TestDate(t *testing.T) {
	jkt, _ := time.LoadLocation("Asia/Jakarta")
	four := 4 * time.Hour
	tests := []struct {
		name  string
		local time.Time
		want  string
	}{
		{"after rollover", time.Date(2026, 10, 16, 23, 30, 0, 0, jkt), "2026-10-16"},
		{"01:15 saturday is friday", time.Date(2026, 10, 17, 1, 15, 0, 0, jkt), "2026-10-16"},
		{"exactly at rollover", time.Date(2026, 10, 17, 4, 0, 0, 0, jkt), "2026-10-17"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			if got := Date(tt.local.UTC(), jkt, four).Format(time.DateOnly); got != tt.want {
				t.Fatalf("got %s want %s", got, tt.want)
			}
		})
	}
}

func TestNextStart(t *testing.T) {
	mks, _ := time.LoadLocation("Asia/Makassar")
	four := 4 * time.Hour
	before := time.Date(2026, 10, 17, 2, 0, 0, 0, mks)
	if got := NextStart(before, mks, four); !got.Equal(time.Date(2026, 10, 17, 4, 0, 0, 0, mks)) {
		t.Fatalf("before rollover: %s", got)
	}
	at := time.Date(2026, 10, 17, 4, 0, 0, 0, mks)
	if got := NextStart(at, mks, four); !got.Equal(time.Date(2026, 10, 18, 4, 0, 0, 0, mks)) {
		t.Fatalf("at rollover must move a full day: %s", got)
	}
}

func TestSwitchAt(t *testing.T) {
	jkt, _ := time.LoadLocation("Asia/Jakarta")
	wit, _ := time.LoadLocation("Asia/Jayapura")
	at := func(loc *time.Location, d, h, m int) time.Time { return time.Date(2026, 11, d, h, m, 0, 0, loc) }
	tests := []struct {
		name     string
		now      time.Time
		from, to Rule
		want     time.Time
	}{
		{"earlier rollover waits for the next new boundary", at(jkt, 15, 9, 6), Rule{jkt, 10 * time.Hour}, Rule{jkt, 4 * time.Hour}, at(jkt, 16, 4, 0)},
		{"later rollover keeps today running until it", at(jkt, 15, 9, 6), Rule{jkt, 4 * time.Hour}, Rule{jkt, 6 * time.Hour}, at(jkt, 16, 6, 0)},
		{"before today's old rollover", at(jkt, 15, 2, 0), Rule{jkt, 4 * time.Hour}, Rule{jkt, 3 * time.Hour}, at(jkt, 15, 3, 0)},
		{"time zone move", at(jkt, 15, 9, 0), Rule{jkt, 4 * time.Hour}, Rule{wit, 4 * time.Hour}, at(wit, 16, 4, 0)},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			got, ok := SwitchAt(tt.now.UTC(), tt.from, tt.to)
			if !ok || !got.Equal(tt.want) {
				t.Fatalf("got %s %v want %s", got, ok, tt.want)
			}
			before := Date(got.Add(-time.Nanosecond), tt.from.Loc, tt.from.StartsAt)
			after := Date(got, tt.to.Loc, tt.to.StartsAt)
			if after.Before(before) || after.Sub(before) > 24*time.Hour {
				t.Fatalf("business date %s → %s", before, after)
			}
		})
	}
}

func TestSwitchAtNeverRepeatsADate(t *testing.T) {
	zones := []string{"Asia/Jakarta", "Asia/Makassar", "Asia/Jayapura"}
	start := time.Date(2026, 11, 15, 0, 0, 0, 0, time.UTC)
	for _, fz := range zones {
		for _, tz := range zones {
			fl, _ := time.LoadLocation(fz)
			tl, _ := time.LoadLocation(tz)
			for fh := 0; fh < 12; fh++ {
				for th := 0; th < 12; th++ {
					for m := 0; m < 24*60; m += 37 {
						now := start.Add(time.Duration(m) * time.Minute)
						from, to := Rule{fl, time.Duration(fh) * time.Hour}, Rule{tl, time.Duration(th) * time.Hour}
						got, ok := SwitchAt(now, from, to)
						if !ok {
							t.Fatalf("%s %dh → %s %dh at %s: no switch", fz, fh, tz, th, now)
						}
						old := Date(got.Add(SwitchLag), from.Loc, from.StartsAt)
						if !got.After(now) || Date(got, to.Loc, to.StartsAt).Before(old) || Date(now, from.Loc, from.StartsAt).After(Date(got, to.Loc, to.StartsAt)) {
							t.Fatalf("%s %dh → %s %dh at %s: switch %s", fz, fh, tz, th, now, got)
						}
					}
				}
			}
		}
	}
}

func TestSharedVectors(t *testing.T) {
	raw, err := os.ReadFile("../../../../testdata/bizday_vectors.json")
	if err != nil {
		t.Fatal(err)
	}
	var cases []struct{ Note, UTC, Zone, StartsAt, Want string }
	if err := json.Unmarshal(raw, &cases); err != nil {
		t.Fatal(err)
	}
	for _, c := range cases {
		loc, _ := time.LoadLocation(c.Zone)
		at, _ := time.Parse(time.RFC3339, c.UTC)
		clock, _ := time.Parse("15:04", c.StartsAt)
		starts := time.Duration(clock.Hour())*time.Hour + time.Duration(clock.Minute())*time.Minute
		if got := Date(at, loc, starts).Format(time.DateOnly); got != c.Want {
			t.Errorf("%s: got %s want %s", c.Note, got, c.Want)
		}
	}
}
