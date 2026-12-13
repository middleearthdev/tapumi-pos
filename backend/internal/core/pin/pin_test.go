package pin

import (
	"encoding/json"
	"errors"
	"os"
	"strings"
	"testing"
)

func TestValid(t *testing.T) {
	for p, want := range map[string]bool{
		"123456": true, "000001": true, "111111": false, "12345": false, "1234567": false, "12a456": false, "": false, "١٢٣٤٥٦": false,
	} {
		if Valid(p) != want {
			t.Errorf("Valid(%q) = %v", p, !want)
		}
	}
}

func TestHashVerify(t *testing.T) {
	h, err := Hash("482915")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.HasPrefix(h, "$argon2id$v=19$m=65536,t=3,p=1$") {
		t.Fatalf("format = %s", h)
	}
	if !Verify("482915", h) || Verify("482916", h) {
		t.Fatal("verify mismatch")
	}
	h2, _ := Hash("482915")
	if h == h2 {
		t.Fatal("salt must differ per hash")
	}
	if _, err := Hash("111111"); !errors.Is(err, ErrInvalid) {
		t.Fatalf("all same: %v", err)
	}
}

// The Android app checks the same file, so a hash made here verifies there.
func TestSharedVectors(t *testing.T) {
	raw, err := os.ReadFile("../../../../testdata/pin_vectors.json")
	if err != nil {
		t.Fatal(err)
	}
	var vs []struct {
		Pin   string `json:"pin"`
		Hash  string `json:"hash"`
		Match bool   `json:"match"`
	}
	if err := json.Unmarshal(raw, &vs); err != nil {
		t.Fatal(err)
	}
	for _, v := range vs {
		if Verify(v.Pin, v.Hash) != v.Match {
			t.Errorf("%s vs %s: want %v", v.Pin, v.Hash, v.Match)
		}
	}
}
