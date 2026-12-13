package ratelimit

import (
	"testing"
	"time"
)

func TestKey(t *testing.T) {
	r := Rule{Scope: "login_challenge_device", Limit: 5, Window: 10 * time.Minute}
	if got := Key(r, "0192d7a0-0000-7000-8000-000000000000"); got != "rl:login_challenge_device:0192d7a0-0000-7000-8000-000000000000" {
		t.Fatalf("Key = %q", got)
	}
}
