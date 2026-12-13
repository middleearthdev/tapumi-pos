package logging

import (
	"bytes"
	"strings"
	"testing"
)

func TestMaskPhone(t *testing.T) {
	tests := []struct{ in, want string }{
		{"+6281234567890", "+62 812-••••-7890"},
		{"+628123456789", "+62 812-••••-6789"},
		{"+14155550123", "+••• ••••-0123"},
		{"+62812", "••••"},
		{"not a phone", "••••"},
		{"", "••••"},
	}
	for _, tt := range tests {
		if got := MaskPhone(tt.in); got != tt.want {
			t.Errorf("MaskPhone(%q) = %q, want %q", tt.in, got, tt.want)
		}
	}
}

func TestNewRedactsSensitiveKeys(t *testing.T) {
	var buf bytes.Buffer
	log := New(&buf, "debug")
	log.Info("login", "phone", "+6281234567890", "sessionToken", "abc", "Authorization", "Bearer x", "owner_email", "sari@example.com", "staffPin", "482913", "paymentReference", "REF-99812", "outlet", "K7Q2")

	out := buf.String()
	for _, leaked := range []string{"+6281234567890", `"abc"`, "Bearer x", "sari@example.com", "482913", "REF-99812"} {
		if strings.Contains(out, leaked) {
			t.Fatalf("log leaked %q: %s", leaked, out)
		}
	}
	if !strings.Contains(out, `"outlet":"K7Q2"`) {
		t.Fatalf("non-sensitive attr missing: %s", out)
	}
}

func TestNewLevel(t *testing.T) {
	var buf bytes.Buffer
	New(&buf, "warn").Info("hidden")
	New(&buf, "nonsense").Debug("hidden too")
	if buf.Len() != 0 {
		t.Fatalf("unexpected output: %s", buf.String())
	}
}

func TestMaskIP(t *testing.T) {
	for in, want := range map[string]string{
		"203.0.113.77":        "203.0.113.0/24",
		"2001:db8:abcd:12::1": "2001:db8:abcd::/48",
		"not-an-ip":           "invalid",
	} {
		if got := MaskIP(in); got != want {
			t.Errorf("MaskIP(%q) = %q, want %q", in, got, want)
		}
	}
}
