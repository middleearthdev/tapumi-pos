// Package bizday computes outlet business days, which roll over at business_day_starts_at instead of midnight.
package bizday

import "time"

// Date returns the business date of t as midnight UTC; 01:15 Saturday with a 04:00 start is Friday.
func Date(t time.Time, loc *time.Location, startsAt time.Duration) time.Time {
	local := t.In(loc).Add(-startsAt)
	return time.Date(local.Year(), local.Month(), local.Day(), 0, 0, 0, 0, time.UTC)
}

// NextStart returns the first business-day rollover strictly after t.
func NextStart(t time.Time, loc *time.Location, startsAt time.Duration) time.Time {
	local := t.In(loc)
	start := atClock(local.Year(), local.Month(), local.Day(), startsAt, loc)
	if !start.After(t) {
		start = atClock(local.Year(), local.Month(), local.Day()+1, startsAt, loc)
	}
	return start
}

func atClock(y int, m time.Month, d int, clock time.Duration, loc *time.Location) time.Time {
	return time.Date(y, m, d, 0, 0, 0, 0, loc).Add(clock)
}

// SwitchLag covers the worker applying a scheduled change a few minutes late.
const SwitchLag = 10 * time.Minute

// Rule is an outlet's time zone and rollover clock.
type Rule struct {
	Loc      *time.Location
	StartsAt time.Duration
}

// SwitchAt is the first rollover of to after now at which the business date never repeats or goes back.
func SwitchAt(now time.Time, from, to Rule) (time.Time, bool) {
	day := Date(now, from.Loc, from.StartsAt)
	for i := 1; i <= 3; i++ {
		e := day.AddDate(0, 0, i)
		at := atClock(e.Year(), e.Month(), e.Day(), to.StartsAt, to.Loc)
		if !at.After(now) {
			continue
		}
		if Date(at.Add(SwitchLag), from.Loc, from.StartsAt).After(e) {
			return time.Time{}, false
		}
		return at, true
	}
	return time.Time{}, false
}
