// Package tenant owns merchants, outlets and outlet settings.
package tenant

import (
	"context"
	"errors"
	"fmt"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/middleearthdev/tapumi-pos/internal/core/db"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
)

// ErrNotFound means the outlet does not exist or belongs to another merchant.
var ErrNotFound = errors.New("tenant: not found")

// Service reads tenant data inside the caller's merchant scope.
type Service struct {
	pool *pgxpool.Pool
}

// NewService returns a Service.
func NewService(pool *pgxpool.Pool) *Service { return &Service{pool: pool} }

// Outlet returns one outlet of the context merchant; RLS hides other merchants' outlets.
func (s *Service) Outlet(ctx context.Context, id uuid.UUID) (dbq.Outlet, error) {
	var o dbq.Outlet
	err := db.InMerchantTx(ctx, s.pool, func(q *dbq.Queries) error {
		var err error
		o, err = q.GetOutlet(ctx, id)
		return err
	})
	if errors.Is(err, pgx.ErrNoRows) {
		return dbq.Outlet{}, ErrNotFound
	}
	if err != nil {
		return dbq.Outlet{}, fmt.Errorf("tenant: outlet: %w", err)
	}
	return o, nil
}
