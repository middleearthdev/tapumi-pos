// Command support makes the support key pair and opens encrypted tablet exports.
package main

import (
	"errors"
	"flag"
	"fmt"
	"os"
	"path/filepath"

	"github.com/middleearthdev/tapumi-pos/internal/support"
)

const usage = "usage: support keygen -private FILE -public FILE | support open -private FILE -out FILE EXPORT"

func main() {
	if err := run(os.Args[1:]); err != nil {
		fmt.Fprintln(os.Stderr, err)
		os.Exit(1)
	}
}

func run(args []string) error {
	if len(args) == 0 {
		return errors.New(usage)
	}
	fs := flag.NewFlagSet(args[0], flag.ContinueOnError)
	private := fs.String("private", "", "private key PEM")
	public := fs.String("public", "", "public key PEM (keygen)")
	out := fs.String("out", "", "decrypted JSON (open)")
	if err := fs.Parse(args[1:]); err != nil {
		return err
	}
	switch {
	case args[0] == "keygen" && *private != "" && *public != "":
		priv, pub, err := support.NewKeyPair()
		if err != nil {
			return err
		}
		if err := os.MkdirAll(filepath.Dir(*private), 0o700); err != nil { //nolint:gosec // paths come from the operator
			return err
		}
		// an existing key is never overwritten: exports sealed for it could not be opened any more
		if err := create(*private, priv); err != nil {
			return err
		}
		return os.WriteFile(*public, pub, 0o644) //nolint:gosec // a public key
	case args[0] == "open" && *private != "" && *out != "" && fs.NArg() == 1:
		pemFile, err := os.ReadFile(*private) //nolint:gosec // paths come from the operator
		if err != nil {
			return err
		}
		key, err := support.ParsePrivateKey(pemFile)
		if err != nil {
			return err
		}
		file, err := os.ReadFile(fs.Arg(0)) //nolint:gosec // paths come from the operator
		if err != nil {
			return err
		}
		plain, err := support.Open(file, key)
		if err != nil {
			return err
		}
		return create(*out, plain)
	}
	return errors.New(usage)
}

// create writes a file only its owner can read and refuses to replace one.
func create(path string, data []byte) error {
	f, err := os.OpenFile(path, os.O_WRONLY|os.O_CREATE|os.O_EXCL, 0o600) //nolint:gosec // paths come from the operator
	if err != nil {
		return err
	}
	if _, err := f.Write(data); err != nil {
		_ = f.Close()
		return err
	}
	return f.Close()
}
