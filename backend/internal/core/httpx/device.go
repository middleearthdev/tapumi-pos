package httpx

import (
	"context"
	"errors"
	"log/slog"
	"net/http"
	"strings"

	"github.com/middleearthdev/tapumi-pos/internal/core/problem"
	"github.com/middleearthdev/tapumi-pos/internal/core/tenantctx"
	"github.com/middleearthdev/tapumi-pos/internal/device"
)

// AppVersionHeader carries the cashier app version, stored on the device row.
const AppVersionHeader = "X-App-Version"

// DeviceAuthenticator is implemented by device.Service.
type DeviceAuthenticator interface {
	Authenticate(ctx context.Context, token, appVersion string) (device.Device, error)
}

// RequireDevice authenticates the bearer token and scopes the request to the device's merchant.
func RequireDevice(auth DeviceAuthenticator, log *slog.Logger) func(http.Handler) http.Handler {
	return requireDevice(auth, log, false)
}

// RequireDeviceForPush also lets a revoked device in, carrying RevokedAt, so events before the revoke still land.
func RequireDeviceForPush(auth DeviceAuthenticator, log *slog.Logger) func(http.Handler) http.Handler {
	return requireDevice(auth, log, true)
}

func requireDevice(auth DeviceAuthenticator, log *slog.Logger, allowRevoked bool) func(http.Handler) http.Handler {
	return func(next http.Handler) http.Handler {
		return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			token, ok := strings.CutPrefix(r.Header.Get("Authorization"), "Bearer ")
			if !ok {
				problem.Write(w, r, problem.Unauthorized())
				return
			}
			d, err := auth.Authenticate(r.Context(), strings.TrimSpace(token), r.Header.Get(AppVersionHeader))
			switch {
			case errors.Is(err, device.ErrUnknownToken):
				problem.Write(w, r, problem.Unauthorized())
				return
			case errors.Is(err, device.ErrRevoked) && !allowRevoked:
				problem.Write(w, r, problem.New(http.StatusForbidden, problem.CodeDeviceRevoked, ""))
				return
			case errors.Is(err, device.ErrRevoked):
			case err != nil:
				log.ErrorContext(r.Context(), "device auth", "request_id", RequestIDFrom(r.Context()), "err", err)
				problem.Write(w, r, problem.Internal())
				return
			}
			ctx := tenantctx.WithMerchant(device.WithDevice(r.Context(), d), d.MerchantID)
			next.ServeHTTP(w, r.WithContext(ctx))
		})
	}
}
