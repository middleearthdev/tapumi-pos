package pii

import (
	"bytes"
	"testing"
)

const number = "+6281234567890"

func TestSealPhoneRoundTrip(t *testing.T) {
	k, err := New(bytes.Repeat([]byte{1}, 32), bytes.Repeat([]byte{2}, 32))
	if err != nil {
		t.Fatal(err)
	}
	enc1, hash1, err := k.SealPhone(number)
	if err != nil {
		t.Fatal(err)
	}
	enc2, hash2, err := k.SealPhone(number)
	if err != nil {
		t.Fatal(err)
	}
	if bytes.Equal(enc1, enc2) {
		t.Fatal("ciphertexts must differ per call (random nonce)")
	}
	if !bytes.Equal(hash1, hash2) {
		t.Fatal("the same number must hash equally")
	}
	if bytes.Contains(enc1, []byte(number)) {
		t.Fatal("ciphertext holds the plain number")
	}
	if got, err := k.OpenPhone(enc1); err != nil || got != number {
		t.Fatalf("OpenPhone = %q, %v", got, err)
	}
	enc1[len(enc1)-1] ^= 0xff
	if _, err := k.OpenPhone(enc1); err == nil {
		t.Fatal("tampered ciphertext must not open")
	}
	other, err := New(bytes.Repeat([]byte{3}, 32), bytes.Repeat([]byte{4}, 32))
	if err != nil {
		t.Fatal(err)
	}
	if _, err := other.OpenPhone(enc2); err == nil {
		t.Fatal("another key must not open the number")
	}
	if bytes.Equal(other.Hash(number), hash1) {
		t.Fatal("another pepper must give another hash")
	}
}

func TestEmptyPhone(t *testing.T) {
	k, err := New(make([]byte, 32), make([]byte, 32))
	if err != nil {
		t.Fatal(err)
	}
	if enc, hash, err := k.SealPhone(""); enc != nil || hash != nil || err != nil {
		t.Fatalf("SealPhone empty = %v, %v, %v", enc, hash, err)
	}
	if got, err := k.OpenPhone(nil); got != "" || err != nil {
		t.Fatalf("OpenPhone nil = %q, %v", got, err)
	}
	if _, err := k.OpenPhone([]byte{1}); err == nil {
		t.Fatal("truncated value must not open")
	}
}

func TestNewRejectsShortKeys(t *testing.T) {
	if _, err := New(make([]byte, 16), make([]byte, 32)); err == nil {
		t.Fatal("16-byte key accepted")
	}
	if _, err := New(make([]byte, 32), make([]byte, 8)); err == nil {
		t.Fatal("short pepper accepted")
	}
}
