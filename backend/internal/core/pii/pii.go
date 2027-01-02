// Package pii encrypts personal data at the application level and derives lookup hashes (docs/ARCHITECTURE.md).
package pii

import (
	"crypto/aes"
	"crypto/cipher"
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha256"
	"errors"
	"fmt"
)

// Keys holds the AES-256-GCM key and the HMAC pepper.
type Keys struct {
	aead   cipher.AEAD
	pepper []byte
}

// New validates key sizes; encKey must be 32 bytes and pepper at least 32 bytes.
func New(encKey, pepper []byte) (*Keys, error) {
	if len(encKey) != 32 {
		return nil, fmt.Errorf("pii: encryption key must be 32 bytes, got %d", len(encKey))
	}
	if len(pepper) < 32 {
		return nil, fmt.Errorf("pii: pepper must be at least 32 bytes, got %d", len(pepper))
	}
	block, err := aes.NewCipher(encKey)
	if err != nil {
		return nil, fmt.Errorf("pii: cipher: %w", err)
	}
	aead, err := cipher.NewGCM(block)
	if err != nil {
		return nil, fmt.Errorf("pii: gcm: %w", err)
	}
	return &Keys{aead: aead, pepper: append([]byte(nil), pepper...)}, nil
}

// Seal returns nonce || ciphertext.
func (k *Keys) Seal(plain []byte) ([]byte, error) {
	nonce := make([]byte, k.aead.NonceSize())
	if _, err := rand.Read(nonce); err != nil {
		return nil, fmt.Errorf("pii: nonce: %w", err)
	}
	return k.aead.Seal(nonce, nonce, plain, nil), nil
}

// Open reverses Seal.
func (k *Keys) Open(sealed []byte) ([]byte, error) {
	n := k.aead.NonceSize()
	if len(sealed) < n {
		return nil, errors.New("pii: sealed value too short")
	}
	plain, err := k.aead.Open(nil, sealed[:n], sealed[n:], nil)
	if err != nil {
		return nil, fmt.Errorf("pii: open: %w", err)
	}
	return plain, nil
}

// Hash is the deterministic lookup key; the pepper keeps it useless without the secret.
func (k *Keys) Hash(value string) []byte {
	m := hmac.New(sha256.New, k.pepper)
	m.Write([]byte(value))
	return m.Sum(nil)
}

// SealPhone returns the ciphertext and lookup hash of an E.164 number; empty gives nil for both.
func (k *Keys) SealPhone(e164 string) (enc, hash []byte, err error) {
	if e164 == "" {
		return nil, nil, nil
	}
	if enc, err = k.Seal([]byte(e164)); err != nil {
		return nil, nil, err
	}
	return enc, k.Hash(e164), nil
}

// OpenPhone decrypts a *_phone_enc column; nil gives an empty string.
func (k *Keys) OpenPhone(enc []byte) (string, error) {
	if enc == nil {
		return "", nil
	}
	b, err := k.Open(enc)
	return string(b), err
}
