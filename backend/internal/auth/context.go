package auth

import "context"

type ctxKey struct{}

// WithOwner must only be called by the owner session middleware.
func WithOwner(ctx context.Context, o Owner) context.Context {
	return context.WithValue(ctx, ctxKey{}, o)
}

// OwnerFrom returns the signed-in owner, if any.
func OwnerFrom(ctx context.Context) (Owner, bool) {
	o, ok := ctx.Value(ctxKey{}).(Owner)
	return o, ok
}
