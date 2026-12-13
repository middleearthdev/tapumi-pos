// Package ratelimit implements fixed-window limits in Redis keyed by device, IP or session.
package ratelimit

import (
	"context"
	"fmt"
	"time"

	"github.com/redis/go-redis/v9"
)

// Rule is one limit, e.g. pairing attempts per IP: 10 per 10 minutes.
type Rule struct {
	Scope  string
	Limit  int
	Window time.Duration
}

// Result describes the outcome of one Allow call.
type Result struct {
	Allowed    bool
	Remaining  int
	RetryAfter time.Duration
}

var script = redis.NewScript(`
local n = redis.call('INCR', KEYS[1])
if n == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end
return {n, redis.call('PTTL', KEYS[1])}
`)

// Limiter counts hits in Redis; losing Redis data only resets counters.
type Limiter struct {
	rdb redis.Scripter
}

// New returns a Limiter backed by rdb.
func New(rdb redis.Scripter) *Limiter { return &Limiter{rdb: rdb} }

// Key is the Redis key for a rule and subject; subject must never contain PII.
func Key(rule Rule, subject string) string { return "rl:" + rule.Scope + ":" + subject }

// Allow records one hit for subject under rule.
func (l *Limiter) Allow(ctx context.Context, rule Rule, subject string) (Result, error) {
	res, err := script.Run(ctx, l.rdb, []string{Key(rule, subject)}, rule.Window.Milliseconds()).Int64Slice()
	if err != nil {
		return Result{}, fmt.Errorf("ratelimit: %s: %w", rule.Scope, err)
	}
	count, ttl := int(res[0]), time.Duration(res[1])*time.Millisecond
	if count > rule.Limit {
		return Result{Allowed: false, RetryAfter: max(ttl, time.Millisecond)}, nil
	}
	return Result{Allowed: true, Remaining: rule.Limit - count}, nil
}
