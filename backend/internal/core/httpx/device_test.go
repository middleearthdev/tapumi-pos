package httpx

import (
	"context"
	"errors"
	"io"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"testing"

	"github.com/google/uuid"

	"github.com/middleearthdev/tapumi-pos/internal/core/tenantctx"
	"github.com/middleearthdev/tapumi-pos/internal/device"
)

type fakeAuth struct {
	d   device.Device
	err error
}

func (f fakeAuth) Authenticate(_ context.Context, token, _ string) (device.Device, error) {
	if token != "good" && f.err == nil {
		return device.Device{}, device.ErrUnknownToken
	}
	return f.d, f.err
}

func TestRequireDevice(t *testing.T) {
	d := device.Device{ID: uuid.New(), MerchantID: uuid.New()}
	ok := http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		got, _ := device.From(r.Context())
		m, _ := tenantctx.MerchantID(r.Context())
		if got.ID != d.ID || m != d.MerchantID {
			t.Errorf("context not scoped: %+v %v", got, m)
		}
		w.WriteHeader(http.StatusNoContent)
	})
	log := slog.New(slog.NewTextHandler(io.Discard, nil))
	tests := []struct {
		name   string
		header string
		err    error
		want   int
	}{
		{"no header", "", nil, http.StatusUnauthorized},
		{"wrong scheme", "Basic good", nil, http.StatusUnauthorized},
		{"unknown", "Bearer nope", nil, http.StatusUnauthorized},
		{"revoked", "Bearer good", device.ErrRevoked, http.StatusForbidden},
		{"db down", "Bearer good", errors.New("boom"), http.StatusInternalServerError},
		{"ok", "Bearer good", nil, http.StatusNoContent},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			rec := httptest.NewRecorder()
			req := httptest.NewRequest(http.MethodGet, "/v1/device/me", nil)
			if tt.header != "" {
				req.Header.Set("Authorization", tt.header)
			}
			RequireDevice(fakeAuth{d: d, err: tt.err}, log)(ok).ServeHTTP(rec, req)
			if rec.Code != tt.want {
				t.Fatalf("status = %d, want %d", rec.Code, tt.want)
			}
		})
	}
}
