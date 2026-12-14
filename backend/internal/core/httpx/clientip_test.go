package httpx

import (
	"net/http"
	"net/http/httptest"
	"testing"
)

func TestClientIP(t *testing.T) {
	tests := []struct {
		trust bool
		xff   string
		want  string
	}{
		{false, "", "203.0.113.9"},
		{false, "198.51.100.1", "203.0.113.9"},
		{true, "", "203.0.113.9"},
		{true, "1.2.3.4, 198.51.100.1", "198.51.100.1"},
		{true, "garbage", "203.0.113.9"},
	}
	for _, tt := range tests {
		var got string
		h := ClientIP(tt.trust)(http.HandlerFunc(func(_ http.ResponseWriter, r *http.Request) { got = ClientIPFrom(r.Context()) }))
		req := httptest.NewRequest(http.MethodGet, "/", nil)
		req.RemoteAddr = "203.0.113.9:5555"
		if tt.xff != "" {
			req.Header.Set("X-Forwarded-For", tt.xff)
		}
		h.ServeHTTP(httptest.NewRecorder(), req)
		if got != tt.want {
			t.Errorf("trust=%v xff=%q: got %s want %s", tt.trust, tt.xff, got, tt.want)
		}
	}
}
