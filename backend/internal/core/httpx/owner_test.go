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

	"github.com/middleearthdev/tapumi-pos/internal/auth"
	"github.com/middleearthdev/tapumi-pos/internal/core/tenantctx"
)

type fakeResolver struct {
	o   auth.Owner
	err error
}

func (f fakeResolver) Resolve(_ context.Context, token string) (auth.Owner, error) {
	if f.err != nil {
		return auth.Owner{}, f.err
	}
	if token != "good" {
		return auth.Owner{}, auth.ErrNoSession
	}
	return f.o, nil
}

func TestRequireOwner(t *testing.T) {
	o := auth.Owner{StaffID: uuid.New(), MerchantID: uuid.New()}
	ok := http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		got, _ := auth.OwnerFrom(r.Context())
		m, _ := tenantctx.MerchantID(r.Context())
		if got.StaffID != o.StaffID || m != o.MerchantID {
			t.Errorf("context not scoped: %+v %v", got, m)
		}
		w.WriteHeader(http.StatusNoContent)
	})
	log := slog.New(slog.NewTextHandler(io.Discard, nil))
	tests := []struct {
		name, method, cookie, client string
		err                          error
		want                         int
	}{
		{"no cookie", http.MethodGet, "", "", nil, http.StatusUnauthorized},
		{"unknown session", http.MethodGet, "bad", "", nil, http.StatusUnauthorized},
		{"read without header", http.MethodGet, "good", "", nil, http.StatusNoContent},
		{"write without header", http.MethodPut, "good", "", nil, http.StatusForbidden},
		{"write with wrong header", http.MethodPut, "good", "app", nil, http.StatusForbidden},
		{"write with header", http.MethodPut, "good", "web", nil, http.StatusNoContent},
		{"db down", http.MethodGet, "good", "", errors.New("boom"), http.StatusInternalServerError},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			req := httptest.NewRequest(tt.method, "/v1/backoffice/outlets", nil)
			if tt.cookie != "" {
				req.AddCookie(&http.Cookie{Name: auth.CookieName, Value: tt.cookie})
			}
			if tt.client != "" {
				req.Header.Set(ClientHeader, tt.client)
			}
			rec := httptest.NewRecorder()
			RequireOwner(fakeResolver{o: o, err: tt.err}, log)(ok).ServeHTTP(rec, req)
			if rec.Code != tt.want {
				t.Fatalf("status = %d, want %d", rec.Code, tt.want)
			}
		})
	}
}
