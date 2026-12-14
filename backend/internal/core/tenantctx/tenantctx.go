// Package tenantctx carries the merchant of the current owner session or device token through a request.
package tenantctx

import (
	"context"

	"github.com/google/uuid"
)

type key struct{}

// WithMerchant must only be called by auth middleware, never from request input.
func WithMerchant(ctx context.Context, merchantID uuid.UUID) context.Context {
	return context.WithValue(ctx, key{}, merchantID)
}

// MerchantID returns the session merchant, if any.
func MerchantID(ctx context.Context) (uuid.UUID, bool) {
	id, ok := ctx.Value(key{}).(uuid.UUID)
	return id, ok && id != uuid.Nil
}
