package problem

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"
)

func TestWrite(t *testing.T) {
	tests := []struct {
		name        string
		p           Problem
		wantStatus  int
		wantCode    string
		wantRetryAt string
	}{
		{"bad request", BadRequest("x"), http.StatusBadRequest, CodeBadRequest, ""},
		{"internal", Internal(), http.StatusInternalServerError, CodeInternal, ""},
		{"rate limited rounds up", RateLimited(1500 * time.Millisecond), http.StatusTooManyRequests, CodeRateLimited, "2"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			rec := httptest.NewRecorder()
			Write(rec, httptest.NewRequest(http.MethodGet, "/v1/public/x", nil), tt.p)

			if rec.Code != tt.wantStatus {
				t.Fatalf("status = %d, want %d", rec.Code, tt.wantStatus)
			}
			if ct := rec.Header().Get("Content-Type"); ct != ContentType {
				t.Fatalf("content-type = %q", ct)
			}
			if got := rec.Header().Get("Retry-After"); got != tt.wantRetryAt {
				t.Fatalf("Retry-After = %q, want %q", got, tt.wantRetryAt)
			}
			var body Problem
			if err := json.Unmarshal(rec.Body.Bytes(), &body); err != nil {
				t.Fatal(err)
			}
			if body.Code != tt.wantCode || body.Status != tt.wantStatus || body.Instance != "/v1/public/x" || body.Type != "about:blank" {
				t.Fatalf("body = %+v", body)
			}
		})
	}
}
