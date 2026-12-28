package support

import (
	"encoding/base64"
	"encoding/json"
	"encoding/pem"
	"os"
	"testing"
)

func TestSealOpenRejectsChangesAndOtherKeys(t *testing.T) {
	priv, _, err := NewKeyPair()
	if err != nil {
		t.Fatal(err)
	}
	key, err := ParsePrivateKey(priv)
	if err != nil {
		t.Fatal(err)
	}
	sealed, err := Seal([]byte("data"), &key.PublicKey)
	if err != nil {
		t.Fatal(err)
	}
	if got, err := Open(sealed, key); err != nil || string(got) != "data" {
		t.Fatalf("open = %q %v", got, err)
	}
	for _, i := range []int{0, 5, 40, len(sealed) - 1} {
		bad := append([]byte{}, sealed...)
		bad[i] ^= 1
		if _, err := Open(bad, key); err == nil {
			t.Errorf("byte %d changed but the export still opened", i)
		}
	}
	if _, err := Open(sealed[:20], key); err == nil {
		t.Error("a cut-off export opened")
	}
}

// The same vector is read by SupportEnvelopeTest in Kotlin, so tablet and tool agree on the format.
func TestSharedVector(t *testing.T) {
	raw, err := os.ReadFile("../../../testdata/support_export_vector.json")
	if err != nil {
		t.Fatal(err)
	}
	var v struct{ TestOnlyPrivateKey, Sealed, Plain string }
	if err := json.Unmarshal(raw, &v); err != nil {
		t.Fatal(err)
	}
	der, err := base64.StdEncoding.DecodeString(v.TestOnlyPrivateKey)
	if err != nil {
		t.Fatal(err)
	}
	key, err := ParsePrivateKey(pem.EncodeToMemory(&pem.Block{Type: "PRIVATE KEY", Bytes: der}))
	if err != nil {
		t.Fatal(err)
	}
	sealed, err := base64.StdEncoding.DecodeString(v.Sealed)
	if err != nil {
		t.Fatal(err)
	}
	if got, err := Open(sealed, key); err != nil || string(got) != v.Plain {
		t.Fatalf("open = %q %v", got, err)
	}
}
