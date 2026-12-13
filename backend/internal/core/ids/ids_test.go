package ids

import (
	"strings"
	"testing"
)

func TestNewIsV7AndOrdered(t *testing.T) {
	a, b := New(), New()
	if a.Version() != 7 || b.Version() != 7 {
		t.Fatalf("versions = %d, %d; want 7", a.Version(), b.Version())
	}
	if a.String() >= b.String() {
		t.Fatalf("ids not ordered: %s >= %s", a, b)
	}
}

func TestShortCode(t *testing.T) {
	seen := map[string]bool{}
	for range 500 {
		c := ShortCode(5)
		if len(c) != 5 || strings.Trim(c, CodeAlphabet) != "" || strings.ContainsAny(c, "0O1IL") {
			t.Fatalf("bad code %q", c)
		}
		seen[c] = true
	}
	if len(seen) < 490 {
		t.Fatalf("too many collisions: %d unique of 500", len(seen))
	}
}
