// Package problem writes RFC 9457 application/problem+json errors.
package problem

import (
	"encoding/json"
	"fmt"
	"net/http"
	"strconv"
	"time"
)

// ContentType is the media type for every API error.
const ContentType = "application/problem+json"

// Stable error codes that clients may branch on.
const (
	CodeBadRequest   = "bad_request"
	CodeUnauthorized = "unauthorized"
	CodeForbidden    = "forbidden"
	CodeNotFound     = "not_found"
	CodeRateLimited  = "rate_limited"
	CodeInternal     = "internal"
	// CodeDeviceRevoked tells the cashier app to stop syncing and ask for a new pairing.
	CodeDeviceRevoked = "device_revoked"
	// CodeLoginFailed never says whether the email belongs to an owner.
	CodeLoginFailed = "login_failed"
	// CodeCSRF means a cookie write came without the X-Pos-Client header.
	CodeCSRF = "client_header_required"
	// CodeValidation lists invalid fields in detail.
	CodeValidation = "validation_failed"
	// CodeUnavailable means a dependency (Postgres, Redis) is down.
	CodeUnavailable = "unavailable"
)

// Problem mirrors components.schemas.Problem in api/openapi.yaml.
type Problem struct {
	Type     string `json:"type"`
	Title    string `json:"title"`
	Status   int    `json:"status"`
	Detail   string `json:"detail,omitempty"`
	Code     string `json:"code"`
	Instance string `json:"instance,omitempty"`

	retryAfter time.Duration
}

// Error lets handlers return a Problem as an error; the router writes it as-is.
func (p Problem) Error() string { return fmt.Sprintf("problem %d %s: %s", p.Status, p.Code, p.Detail) }

// New builds a generic problem for status with a stable code.
func New(status int, code, detail string) Problem {
	return Problem{Type: "about:blank", Title: http.StatusText(status), Status: status, Code: code, Detail: detail}
}

// BadRequest is returned for malformed input.
func BadRequest(detail string) Problem { return New(http.StatusBadRequest, CodeBadRequest, detail) }

// Unauthorized is returned when a valid session is required but missing.
func Unauthorized() Problem { return New(http.StatusUnauthorized, CodeUnauthorized, "") }

// Forbidden is returned when the session lacks the required role.
func Forbidden() Problem { return New(http.StatusForbidden, CodeForbidden, "") }

// Conflict is returned when the resource is not in the state the request needs.
func Conflict(code, detail string) Problem { return New(http.StatusConflict, code, detail) }

// Gone is returned for expired or already used one-time resources.
func Gone(code, detail string) Problem { return New(http.StatusGone, code, detail) }

// NotFound is returned for unknown resources.
func NotFound() Problem { return New(http.StatusNotFound, CodeNotFound, "") }

// Internal hides error details from clients.
func Internal() Problem { return New(http.StatusInternalServerError, CodeInternal, "") }

// RateLimited sets Retry-After when written.
func RateLimited(retryAfter time.Duration) Problem {
	p := New(http.StatusTooManyRequests, CodeRateLimited, "")
	p.retryAfter = retryAfter
	return p
}

// Write sends p as the response; instance defaults to the request path.
func Write(w http.ResponseWriter, r *http.Request, p Problem) {
	if p.Instance == "" && r != nil {
		p.Instance = r.URL.Path
	}
	if p.retryAfter > 0 {
		secs := int((p.retryAfter + time.Second - 1) / time.Second)
		w.Header().Set("Retry-After", strconv.Itoa(secs))
	}
	w.Header().Set("Content-Type", ContentType)
	w.WriteHeader(p.Status)
	_ = json.NewEncoder(w).Encode(p)
}
