package device

import (
	"bytes"
	"testing"
)

func TestNewToken(t *testing.T) {
	a, ha := NewToken()
	b, _ := NewToken()
	if a == b || len(a) < 40 {
		t.Fatalf("tokens must be long and random: %q %q", a, b)
	}
	if !bytes.Equal(ha, HashToken(a)) || len(ha) != 32 {
		t.Fatal("hash must be sha256 of the token")
	}
}
