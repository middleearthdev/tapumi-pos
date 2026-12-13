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
	"github.com/jackc/pgx/v5/pgtype"

	"github.com/middleearthdev/tapumi-pos/internal/apigen"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
	"github.com/middleearthdev/tapumi-pos/internal/core/httpx"
	"github.com/middleearthdev/tapumi-pos/internal/core/problem"
	"github.com/middleearthdev/tapumi-pos/internal/device"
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
	Outlets func(ctx context.Context, d device.Device) (dbq.Outlet, error)
}

// Server implements apigen.StrictServerInterface.
type Server struct{ d Deps }

var _ apigen.StrictServerInterface = (*Server)(nil)

// Router mounts every route with shared middleware; device routes require a device token.
func Router(d Deps) http.Handler {
	r := chi.NewRouter()
	r.Use(httpx.RequestID, httpx.Recoverer(d.Log), httpx.AccessLog(d.Log))
	r.NotFound(func(w http.ResponseWriter, r *http.Request) { problem.Write(w, r, problem.NotFound()) })
	r.MethodNotAllowed(func(w http.ResponseWriter, r *http.Request) {
		problem.Write(w, r, problem.New(http.StatusMethodNotAllowed, problem.CodeBadRequest, ""))
	})
	r.Group(func(r chi.Router) {
		requireDevice := httpx.RequireDevice(d.Devices, d.Log)
		r.Use(func(next http.Handler) http.Handler {
			guarded := requireDevice(next)
			return http.HandlerFunc(func(w http.ResponseWriter, req *http.Request) {
				// pairing is the only device route reachable without a token (P1)
				if strings.HasPrefix(req.URL.Path, "/v1/device/") && req.URL.Path != "/v1/device/pairing" {
					guarded.ServeHTTP(w, req)
					return
				}
				next.ServeHTTP(w, req)
			})
		})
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
	o, err := s.d.Outlets(ctx, d)
	if err != nil {
		return nil, fmt.Errorf("device me: %w", err)
	}
	return apigen.GetDeviceMe200JSONResponse{
		Device: apigen.Device{Id: d.ID, Name: d.Name, DeviceCode: d.Code},
		Outlet: apigen.Outlet{
			Id:                  o.ID,
			Name:                o.Name,
			Edition:             apigen.Edition(o.Edition),
			Timezone:            o.Timezone,
			BusinessDayStartsAt: clockString(o.BusinessDayStartsAt),
			TaxRateBp:           int(o.TaxRateBp),
			TaxLabel:            o.TaxLabel,
			TaxInclusive:        o.TaxInclusive,
			ServiceRateBp:       int(o.ServiceRateBp),
			ServiceTaxable:      o.ServiceTaxable,
		},
	}, nil
}

func clockString(t pgtype.Time) string {
	mins := t.Microseconds / 60_000_000
	return fmt.Sprintf("%02d:%02d", mins/60, mins%60)
}
