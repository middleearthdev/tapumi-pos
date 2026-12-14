package device

import "context"

type ctxKey struct{}

// WithDevice must only be called by the device auth middleware.
func WithDevice(ctx context.Context, d Device) context.Context {
	return context.WithValue(ctx, ctxKey{}, d)
}

// From returns the authenticated device, if any.
func From(ctx context.Context) (Device, bool) {
	d, ok := ctx.Value(ctxKey{}).(Device)
	return d, ok
}
