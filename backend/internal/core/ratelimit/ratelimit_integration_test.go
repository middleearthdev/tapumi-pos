//go:build integration

package ratelimit_test

import (
	"context"
	"testing"
	"time"

	"github.com/middleearthdev/tapumi-pos/internal/core/ratelimit"
	"github.com/middleearthdev/tapumi-pos/internal/core/testenv"
)

func TestAllow(t *testing.T) {
	l := ratelimit.New(testenv.Redis(t))
	ctx := context.Background()
	rule := ratelimit.Rule{Scope: "login_challenge_device", Limit: 5, Window: 10 * time.Minute}

	for i := range 5 {
		res, err := l.Allow(ctx, rule, "device-a")
		if err != nil || !res.Allowed || res.Remaining != 4-i {
			t.Fatalf("hit %d: %+v, %v", i+1, res, err)
		}
	}
	res, err := l.Allow(ctx, rule, "device-a")
	if err != nil || res.Allowed || res.RetryAfter <= 0 || res.RetryAfter > rule.Window {
		t.Fatalf("6th hit: %+v, %v", res, err)
	}
	if res, _ := l.Allow(ctx, rule, "device-b"); !res.Allowed {
		t.Fatal("other device on the same cafe IP must not be limited")
	}
}

func TestWindowExpires(t *testing.T) {
	l := ratelimit.New(testenv.Redis(t))
	ctx := context.Background()
	rule := ratelimit.Rule{Scope: "short", Limit: 1, Window: 200 * time.Millisecond}

	if res, _ := l.Allow(ctx, rule, "x"); !res.Allowed {
		t.Fatal("first hit denied")
	}
	if res, _ := l.Allow(ctx, rule, "x"); res.Allowed {
		t.Fatal("second hit allowed")
	}
	time.Sleep(300 * time.Millisecond)
	if res, _ := l.Allow(ctx, rule, "x"); !res.Allowed {
		t.Fatal("hit after window denied")
	}
}
