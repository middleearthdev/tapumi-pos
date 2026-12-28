// Package support opens the encrypted exports cashiers send to Tapumi (docs/OFFLINE_SYNC.md → Export untuk support).
package support

import (
	"crypto/aes"
	"crypto/cipher"
	"crypto/rand"
	"crypto/rsa"
	"crypto/sha256"
	"crypto/x509"
	"encoding/binary"
	"encoding/pem"
	"errors"
	"fmt"
)

// KeyBits is the size of the support key pair.
const KeyBits = 3072

const (
	magic    = "TPX1"
	nonceLen = 12
)

// ErrFormat means the file is not an export or was cut off.
var ErrFormat = errors.New("support: not a Tapumi POS export")

// Seal mirrors the tablet's SupportEnvelope.seal: magic, wrapped key length, RSA-OAEP key, nonce, AES-256-GCM.
func Seal(plain []byte, pub *rsa.PublicKey) ([]byte, error) {
	key, nonce := make([]byte, 32), make([]byte, nonceLen)
	_, _ = rand.Read(key)
	_, _ = rand.Read(nonce)
	wrapped, err := rsa.EncryptOAEP(sha256.New(), rand.Reader, pub, key, nil)
	if err != nil {
		return nil, fmt.Errorf("support: wrap key: %w", err)
	}
	gcm, err := newGCM(key)
	if err != nil {
		return nil, err
	}
	out := binary.BigEndian.AppendUint16([]byte(magic), uint16(len(wrapped))) //nolint:gosec // an RSA block is a few hundred bytes
	out = append(append(out, wrapped...), nonce...)
	return gcm.Seal(out, nonce, plain, []byte(magic)), nil
}

// Open decrypts an export and fails on any changed byte.
func Open(file []byte, key *rsa.PrivateKey) ([]byte, error) {
	head := len(magic) + 2
	if len(file) < head || string(file[:len(magic)]) != magic {
		return nil, ErrFormat
	}
	n := int(binary.BigEndian.Uint16(file[len(magic):]))
	if len(file) < head+n+nonceLen {
		return nil, ErrFormat
	}
	aesKey, err := rsa.DecryptOAEP(sha256.New(), nil, key, file[head:head+n], nil)
	if err != nil {
		return nil, fmt.Errorf("support: wrong key: %w", err)
	}
	gcm, err := newGCM(aesKey)
	if err != nil {
		return nil, err
	}
	rest := file[head+n:]
	plain, err := gcm.Open(nil, rest[:nonceLen], rest[nonceLen:], []byte(magic))
	if err != nil {
		return nil, fmt.Errorf("support: damaged export: %w", err)
	}
	return plain, nil
}

func newGCM(key []byte) (cipher.AEAD, error) {
	block, err := aes.NewCipher(key)
	if err != nil {
		return nil, fmt.Errorf("support: aes: %w", err)
	}
	return cipher.NewGCM(block)
}

// NewKeyPair returns PKCS#8 and SPKI PEM files; the public one ships in the app.
func NewKeyPair() (private, public []byte, err error) {
	key, err := rsa.GenerateKey(rand.Reader, KeyBits)
	if err != nil {
		return nil, nil, fmt.Errorf("support: generate key: %w", err)
	}
	priv, err := x509.MarshalPKCS8PrivateKey(key)
	if err != nil {
		return nil, nil, fmt.Errorf("support: private key: %w", err)
	}
	pub, err := x509.MarshalPKIXPublicKey(&key.PublicKey)
	if err != nil {
		return nil, nil, fmt.Errorf("support: public key: %w", err)
	}
	return pem.EncodeToMemory(&pem.Block{Type: "PRIVATE KEY", Bytes: priv}),
		pem.EncodeToMemory(&pem.Block{Type: "PUBLIC KEY", Bytes: pub}), nil
}

// ParsePrivateKey reads a PKCS#8 PEM.
func ParsePrivateKey(file []byte) (*rsa.PrivateKey, error) {
	block, _ := pem.Decode(file)
	if block == nil {
		return nil, errors.New("support: private key is not PEM")
	}
	k, err := x509.ParsePKCS8PrivateKey(block.Bytes)
	if err != nil {
		return nil, fmt.Errorf("support: private key: %w", err)
	}
	key, ok := k.(*rsa.PrivateKey)
	if !ok {
		return nil, errors.New("support: private key is not RSA")
	}
	return key, nil
}
