// Package ids creates the UUIDv7 identifiers used for every primary key.
package ids

import (
	"crypto/rand"
	"math/big"

	"github.com/google/uuid"
)

// New returns a time-ordered UUIDv7.
func New() uuid.UUID {
	return uuid.Must(uuid.NewV7())
}

// CodeAlphabet omits look-alike characters (0 O 1 I L) so codes survive being read aloud or retyped.
const CodeAlphabet = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

// ShortCode returns n uniformly random characters from CodeAlphabet.
func ShortCode(n int) string {
	b := make([]byte, n)
	for i := range b {
		b[i] = CodeAlphabet[randIndex(len(CodeAlphabet))]
	}
	return string(b)
}

func randIndex(n int) int {
	v, err := rand.Int(rand.Reader, big.NewInt(int64(n)))
	if err != nil {
		panic("ids: crypto/rand failed: " + err.Error())
	}
	return int(v.Int64())
}
