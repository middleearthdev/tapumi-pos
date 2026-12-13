// Package pin hashes cashier PINs with argon2id so devices can check them offline (docs/AUTH.md → Staf: PIN).
package pin

import (
	"crypto/rand"
	"crypto/subtle"
	"encoding/base64"
	"errors"
	"fmt"
	"strings"

	"golang.org/x/crypto/argon2"
)

// Params are heavy on purpose: the hash lives on devices that may be rooted.
const (
	memoryKiB = 64 * 1024
	time      = 3
	threads   = 1
	keyLen    = 32
	saltLen   = 16
)

// ErrInvalid means the PIN breaks the format rule.
var ErrInvalid = errors.New("pin: must be 6 digits, not all the same")

// Valid reports whether p is six digits that are not all the same.
func Valid(p string) bool {
	if len(p) != 6 {
		return false
	}
	same := true
	for i := range len(p) {
		if p[i] < '0' || p[i] > '9' {
			return false
		}
		if p[i] != p[0] {
			same = false
		}
	}
	return !same
}

// Hash returns the PHC string $argon2id$v=19$m=65536,t=3,p=1$salt$hash.
func Hash(p string) (string, error) {
	if !Valid(p) {
		return "", ErrInvalid
	}
	salt := make([]byte, saltLen)
	if _, err := rand.Read(salt); err != nil {
		return "", err
	}
	return encode(salt, argon2.IDKey([]byte(p), salt, time, memoryKiB, threads, keyLen)), nil
}

func encode(salt, key []byte) string {
	b64 := base64.RawStdEncoding
	return fmt.Sprintf("$argon2id$v=%d$m=%d,t=%d,p=%d$%s$%s", argon2.Version, memoryKiB, time, threads, b64.EncodeToString(salt), b64.EncodeToString(key))
}

// Verify checks p against a PHC string from Hash; used in tests and shared vectors with the app.
func Verify(p, phc string) bool {
	parts := strings.Split(phc, "$")
	if len(parts) != 6 || parts[1] != "argon2id" {
		return false
	}
	var v int
	var m, t uint32
	var th uint8
	if _, err := fmt.Sscanf(parts[2], "v=%d", &v); err != nil || v != argon2.Version {
		return false
	}
	if _, err := fmt.Sscanf(parts[3], "m=%d,t=%d,p=%d", &m, &t, &th); err != nil {
		return false
	}
	salt, err := base64.RawStdEncoding.DecodeString(parts[4])
	if err != nil {
		return false
	}
	want, err := base64.RawStdEncoding.DecodeString(parts[5])
	if err != nil {
		return false
	}
	got := argon2.IDKey([]byte(p), salt, t, m, th, uint32(len(want))) //nolint:gosec // key length comes from our own encoding
	return subtle.ConstantTimeCompare(got, want) == 1
}
