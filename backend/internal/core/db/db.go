// Package db opens the Postgres pool and runs transactions, scoping merchant work for RLS.
package db

import (
	"context"
	"errors"
	"fmt"
	"strings"

	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
	"github.com/middleearthdev/tapumi-pos/internal/core/tenantctx"
)

// ErrNoTenant means a merchant transaction was requested without a session or device merchant.
var ErrNoTenant = errors.New("db: no merchant in context")

// DefaultMaxConns replaces pgx's default of max(4, CPUs), which a sync burst on a 2 vCPU server exhausts.
const DefaultMaxConns = 20

// MerchantRole is the non-owner role merchant transactions switch to, so RLS cannot be bypassed.
const MerchantRole = "tapumipos_merchant"

// Open connects and pings the pool; pool_max_conns in the URL overrides DefaultMaxConns.
func Open(ctx context.Context, url string) (*pgxpool.Pool, error) {
	cfg, err := pgxpool.ParseConfig(url)
	if err != nil {
		return nil, fmt.Errorf("db: parse url: %w", err)
	}
	if !strings.Contains(url, "pool_max_conns") {
		cfg.MaxConns = DefaultMaxConns
	}
	pool, err := pgxpool.NewWithConfig(ctx, cfg)
	if err != nil {
		return nil, fmt.Errorf("db: open pool: %w", err)
	}
	if err := pool.Ping(ctx); err != nil {
		pool.Close()
		return nil, fmt.Errorf("db: ping: %w", err)
	}
	return pool, nil
}

// InTx runs fn in a transaction without a tenant scope (authentication lookups, worker, seed).
func InTx(ctx context.Context, pool *pgxpool.Pool, fn func(q *dbq.Queries) error) error {
	return pgx.BeginFunc(ctx, pool, func(tx pgx.Tx) error {
		return fn(dbq.New(tx))
	})
}

// InTxWithTx is InTx for callers that also need the raw tx, e.g. to insert River jobs atomically.
func InTxWithTx(ctx context.Context, pool *pgxpool.Pool, fn func(tx pgx.Tx, q *dbq.Queries) error) error {
	return pgx.BeginFunc(ctx, pool, func(tx pgx.Tx) error {
		return fn(tx, dbq.New(tx))
	})
}

// InMerchantTx runs fn as MerchantRole with app.merchant_id from the context so RLS policies apply.
func InMerchantTx(ctx context.Context, pool *pgxpool.Pool, fn func(q *dbq.Queries) error) error {
	return InMerchantTxWithTx(ctx, pool, func(_ pgx.Tx, q *dbq.Queries) error { return fn(q) })
}

// InMerchantTxWithTx is InMerchantTx for callers that also need the raw tx.
func InMerchantTxWithTx(ctx context.Context, pool *pgxpool.Pool, fn func(tx pgx.Tx, q *dbq.Queries) error) error {
	merchantID, ok := tenantctx.MerchantID(ctx)
	if !ok {
		return ErrNoTenant
	}
	return pgx.BeginFunc(ctx, pool, func(tx pgx.Tx) error {
		if _, err := tx.Exec(ctx, "SELECT set_config('app.merchant_id', $1, true)", merchantID.String()); err != nil {
			return fmt.Errorf("db: set tenant: %w", err)
		}
		if _, err := tx.Exec(ctx, "SET LOCAL ROLE "+MerchantRole); err != nil {
			return fmt.Errorf("db: set role: %w", err)
		}
		return fn(tx, dbq.New(tx))
	})
}
