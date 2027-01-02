// Package httpapi implements the generated strict server and builds the router.
package httpapi

import (
	"context"
	"errors"
	"fmt"
	"log/slog"
	"net/http"
	"strings"
	"time"

	"github.com/go-chi/chi/v5"

	"github.com/middleearthdev/tapumi-pos/internal/apigen"
	"github.com/middleearthdev/tapumi-pos/internal/auth"
	"github.com/middleearthdev/tapumi-pos/internal/catalog"
	"github.com/middleearthdev/tapumi-pos/internal/core/httpx"
	"github.com/middleearthdev/tapumi-pos/internal/core/problem"
	"github.com/middleearthdev/tapumi-pos/internal/core/ratelimit"
	"github.com/middleearthdev/tapumi-pos/internal/device"
	"github.com/middleearthdev/tapumi-pos/internal/platform"
	"github.com/middleearthdev/tapumi-pos/internal/report"
	"github.com/middleearthdev/tapumi-pos/internal/staff"
	possync "github.com/middleearthdev/tapumi-pos/internal/sync"
	"github.com/middleearthdev/tapumi-pos/internal/tenant"
)

// Pinger is satisfied by *pgxpool.Pool and a small Redis adapter.
type Pinger interface {
	Ping(ctx context.Context) error
}

// Deps are the services the handlers call.
type Deps struct {
	Log     *slog.Logger
	Version string
	DB      Pinger
	Redis   Pinger
	Devices httpx.DeviceAuthenticator
	Tenants *tenant.Service
	Auth    *auth.Service
	Catalog *catalog.Service
	// MenuImporter is nil when this server cannot read menu photos.
	MenuImporter *catalog.Importer
	Staff        *staff.Service
	DeviceSvc    *device.Service
	Pairer       *device.Pairer
	Sync         *possync.Service
	Pusher       *possync.Pusher
	Reports      *report.Service
	Limiter      *ratelimit.Limiter
	// TrustProxy reads the client IP from the last X-Forwarded-For hop (Caddy in front).
	TrustProxy bool
	AdminAuth  *auth.AdminService
	Platform   *platform.Service
	// BackofficeURL is shown to admins for the owner invitation.
	BackofficeURL string
	// WebLogins serve Google and dev sign-in for owners and platform admins.
	WebLogins    []*auth.WebLogin
	CookieSecure bool
}

// Server implements apigen.StrictServerInterface.
type Server struct{ d Deps }

var _ apigen.StrictServerInterface = (*Server)(nil)

// Router mounts every route with shared middleware; device routes need a device token, backoffice routes an owner session, admin routes an admin session.
func Router(d Deps) http.Handler {
	r := chi.NewRouter()
	r.Use(allowPhotoUpload)
	r.Use(httpx.RequestID, httpx.Recoverer(d.Log), httpx.ClientIP(d.TrustProxy), httpx.AccessLog(d.Log))
	r.NotFound(func(w http.ResponseWriter, r *http.Request) { problem.Write(w, r, problem.NotFound()) })
	r.MethodNotAllowed(func(w http.ResponseWriter, r *http.Request) {
		problem.Write(w, r, problem.New(http.StatusMethodNotAllowed, problem.CodeBadRequest, ""))
	})
	for _, l := range d.WebLogins {
		l.Routes(r)
	}
	r.Group(func(r chi.Router) {
		r.Use(guards(d))
		strict := apigen.NewStrictHandlerWithOptions(&Server{d: d}, nil, apigen.StrictHTTPServerOptions{
			RequestErrorHandlerFunc: func(w http.ResponseWriter, r *http.Request, err error) {
				problem.Write(w, r, problem.BadRequest(err.Error()))
			},
			ResponseErrorHandlerFunc: func(w http.ResponseWriter, r *http.Request, err error) {
				var p problem.Problem
				if errors.As(err, &p) {
					problem.Write(w, r, p)
					return
				}
				d.Log.ErrorContext(r.Context(), "handler", "request_id", httpx.RequestIDFrom(r.Context()), "err", err)
				problem.Write(w, r, problem.Internal())
			},
		})
		apigen.HandlerWithOptions(strict, apigen.ChiServerOptions{BaseRouter: r})
	})
	return r
}

// guards picks the authentication a contract route needs from its path.
func guards(d Deps) func(http.Handler) http.Handler {
	requireDevice := httpx.RequireDevice(d.Devices, d.Log)
	requirePushDevice := httpx.RequireDeviceForPush(d.Devices, d.Log)
	requireOwner := httpx.RequireOwner(d.Auth, d.Log)
	requireAdmin := httpx.RequireAdmin(d.AdminAuth, d.Log)
	return func(next http.Handler) http.Handler {
		device, pushDevice, owner, admin := requireDevice(next), requirePushDevice(next), requireOwner(next), requireAdmin(next)
		return http.HandlerFunc(func(w http.ResponseWriter, req *http.Request) {
			p := req.URL.Path
			switch {
			case strings.HasPrefix(p, "/v1/admin/"):
				admin.ServeHTTP(w, req)
			case p == "/v1/device/sync/push":
				pushDevice.ServeHTTP(w, req)
			// pairing is the only device route reachable without a token
			case strings.HasPrefix(p, "/v1/device/") && p != "/v1/device/pairing":
				device.ServeHTTP(w, req)
			case strings.HasPrefix(p, "/v1/backoffice/"), p == "/v1/auth/session", p == "/v1/auth/logout":
				owner.ServeHTTP(w, req)
			default:
				next.ServeHTTP(w, req)
			}
		})
	}
}

// GetHealth reports ok only when Postgres and Redis answer within two seconds.
func (s *Server) GetHealth(ctx context.Context, _ apigen.GetHealthRequestObject) (apigen.GetHealthResponseObject, error) {
	ctx, cancel := context.WithTimeout(ctx, 2*time.Second)
	defer cancel()
	for name, p := range map[string]Pinger{"postgres": s.d.DB, "redis": s.d.Redis} {
		if err := p.Ping(ctx); err != nil {
			s.d.Log.WarnContext(ctx, "health", "dependency", name, "err", err)
			return nil, problem.New(http.StatusServiceUnavailable, problem.CodeUnavailable, name+" unavailable")
		}
	}
	return apigen.GetHealth200JSONResponse{Status: apigen.Ok, Version: s.d.Version}, nil
}

// GetDeviceMe returns the device and the outlet settings the app needs before its first pull.
func (s *Server) GetDeviceMe(ctx context.Context, _ apigen.GetDeviceMeRequestObject) (apigen.GetDeviceMeResponseObject, error) {
	d, ok := device.From(ctx)
	if !ok {
		return nil, problem.Unauthorized()
	}
	o, err := s.d.Tenants.Outlet(ctx, d.OutletID)
	if err != nil {
		return nil, fmt.Errorf("device me: %w", err)
	}
	return apigen.GetDeviceMe200JSONResponse{
		Device: apigen.Device{Id: d.ID, Name: d.Name, DeviceCode: d.Code},
		Outlet: outletSettings(o),
	}, nil
}
