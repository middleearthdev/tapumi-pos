// Command admin adds the first platform admin on a server; later ones are added in the platform admin web.
package main

import (
	"context"
	"errors"
	"fmt"
	"os"
	"time"

	"github.com/google/uuid"

	"github.com/middleearthdev/tapumi-pos/internal/core/clock"
	"github.com/middleearthdev/tapumi-pos/internal/core/config"
	"github.com/middleearthdev/tapumi-pos/internal/core/db"
	"github.com/middleearthdev/tapumi-pos/internal/platform"
)

func main() {
	if err := run(os.Args[1:]); err != nil {
		fmt.Fprintln(os.Stderr, "admin:", err)
		os.Exit(1)
	}
}

func run(args []string) error {
	if len(args) != 3 || args[0] != "add" {
		return errors.New(`usage: admin add <google-email> "<name>"`)
	}
	cfg, err := config.Load(nil)
	if err != nil {
		return err
	}
	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()
	pool, err := db.Open(ctx, cfg.DatabaseURL)
	if err != nil {
		return err
	}
	defer pool.Close()
	svc := &platform.Service{Pool: pool, Clock: clock.Real{}}
	if err := svc.AddAdmin(ctx, uuid.Nil, args[2], args[1]); err != nil {
		return err
	}
	fmt.Println("platform admin added")
	return nil
}
