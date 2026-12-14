package auth

import (
	"context"
	"crypto/rand"
	"crypto/subtle"
	"encoding/base64"
	"encoding/json"
	"errors"
	"net/http"
	"net/url"
	"sync"
	"time"

	"github.com/coreos/go-oidc/v3/oidc"
	"github.com/go-chi/chi/v5"
	"github.com/redis/go-redis/v9"
	"golang.org/x/oauth2"

	"github.com/middleearthdev/tapumi-pos/internal/core/problem"
)

// CookieName holds the owner session token; HttpOnly, never readable by page scripts.
const CookieName = "psid"

const (
	oidcStateTTL    = 10 * time.Minute
	oidcStateCookie = "poidc"
	oidcStatePath   = "/v1/auth/google/"
)

// WebConfig is the backoffice sign-in configuration.
type WebConfig struct {
	GoogleClientID     string
	GoogleClientSecret string
	// BackofficeURL is the backoffice origin; the Google callback goes through its /v1 proxy so the cookie stays first-party.
	BackofficeURL string
	CookieSecure  bool
	// DevLogin enables POST /v1/auth/dev-login (development only).
	DevLogin bool
}

// WebLogin serves /v1/auth/google/* and the dev login, outside the OpenAPI contract because they redirect or only set cookies.
type WebLogin struct {
	Svc   *Service
	Redis *redis.Client
	Cfg   WebConfig

	mu       sync.Mutex
	provider *oidc.Provider
}

// Routes mounts the sign-in endpoints.
func (l *WebLogin) Routes(r chi.Router) {
	r.Get("/v1/auth/google/login", l.start)
	r.Get("/v1/auth/google/callback", l.callback)
	if l.Cfg.DevLogin {
		r.Post("/v1/auth/dev-login", l.devLogin)
	}
}

func (l *WebLogin) oauth(ctx context.Context) (*oauth2.Config, *oidc.IDTokenVerifier, error) {
	l.mu.Lock()
	defer l.mu.Unlock()
	// discovery is lazy so the API starts without Google; a failure is retried on the next sign-in
	if l.provider == nil {
		p, err := oidc.NewProvider(context.WithoutCancel(ctx), "https://accounts.google.com")
		if err != nil {
			return nil, nil, err
		}
		l.provider = p
	}
	cfg := &oauth2.Config{
		ClientID: l.Cfg.GoogleClientID, ClientSecret: l.Cfg.GoogleClientSecret, Endpoint: l.provider.Endpoint(),
		RedirectURL: l.Cfg.BackofficeURL + "/v1/auth/google/callback", Scopes: []string{oidc.ScopeOpenID, "email"},
	}
	return cfg, l.provider.Verifier(&oidc.Config{ClientID: l.Cfg.GoogleClientID}), nil
}

func (l *WebLogin) start(w http.ResponseWriter, r *http.Request) {
	if l.Cfg.GoogleClientID == "" {
		l.fail(w, r, "sso_not_configured")
		return
	}
	cfg, _, err := l.oauth(r.Context())
	if err != nil {
		l.Svc.Log.ErrorContext(r.Context(), "owner login: oidc discovery", "err", err)
		l.fail(w, r, "sso_unavailable")
		return
	}
	state, nonce := random(), random()
	if err := l.Redis.Set(r.Context(), "auth:oidc:"+state, nonce, oidcStateTTL).Err(); err != nil {
		l.fail(w, r, "sso_unavailable")
		return
	}
	http.SetCookie(w, &http.Cookie{ //nolint:gosec // Secure is false only in development (http://localhost)
		Name: oidcStateCookie, Value: state, Path: oidcStatePath, MaxAge: int(oidcStateTTL.Seconds()),
		HttpOnly: true, Secure: l.Cfg.CookieSecure, SameSite: http.SameSiteLaxMode,
	})
	http.Redirect(w, r, cfg.AuthCodeURL(state, oidc.Nonce(nonce), oauth2.SetAuthURLParam("prompt", "select_account")), http.StatusFound)
}

func (l *WebLogin) callback(w http.ResponseWriter, r *http.Request) {
	ctx := r.Context()
	state := r.URL.Query().Get("state")
	if !l.checkState(w, r, state) {
		l.fail(w, r, "login_expired")
		return
	}
	nonce, err := l.Redis.GetDel(ctx, "auth:oidc:"+state).Result()
	if err != nil {
		l.fail(w, r, "login_expired")
		return
	}
	cfg, verifier, err := l.oauth(ctx)
	if err != nil {
		l.fail(w, r, "sso_unavailable")
		return
	}
	tok, err := cfg.Exchange(ctx, r.URL.Query().Get("code"))
	if err != nil {
		l.fail(w, r, "login_failed")
		return
	}
	raw, _ := tok.Extra("id_token").(string)
	idTok, err := verifier.Verify(ctx, raw)
	if err != nil || idTok.Nonce != nonce {
		l.fail(w, r, "login_failed")
		return
	}
	var claims struct {
		Email         string `json:"email"`
		EmailVerified bool   `json:"email_verified"`
	}
	if err := idTok.Claims(&claims); err != nil || !claims.EmailVerified {
		l.fail(w, r, "login_failed")
		return
	}
	login, err := l.Svc.OwnerLogin(ctx, claims.Email, idTok.Subject, MethodGoogle)
	if err != nil {
		if !errors.Is(err, ErrLoginFailed) {
			l.Svc.Log.ErrorContext(ctx, "owner login: session", "err", err)
		}
		l.fail(w, r, "login_failed")
		return
	}
	http.SetCookie(w, SessionCookie(login.Token, SessionTTL, l.Cfg.CookieSecure))
	http.Redirect(w, r, l.Cfg.BackofficeURL+"/", http.StatusFound)
}

// devLogin signs in an owner by email without Google; development only.
func (l *WebLogin) devLogin(w http.ResponseWriter, r *http.Request) {
	var body struct {
		Email string `json:"email"`
	}
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 4096)).Decode(&body); err != nil {
		problem.Write(w, r, problem.BadRequest("Email wajib diisi."))
		return
	}
	login, err := l.Svc.OwnerLogin(r.Context(), body.Email, "dev:"+body.Email, MethodDev)
	if errors.Is(err, ErrLoginFailed) {
		problem.Write(w, r, problem.New(http.StatusUnauthorized, problem.CodeLoginFailed, "Email ini tidak terdaftar sebagai owner."))
		return
	}
	if err != nil {
		l.Svc.Log.ErrorContext(r.Context(), "dev login", "err", err)
		problem.Write(w, r, problem.Internal())
		return
	}
	http.SetCookie(w, SessionCookie(login.Token, SessionTTL, l.Cfg.CookieSecure))
	w.WriteHeader(http.StatusNoContent)
}

func (l *WebLogin) checkState(w http.ResponseWriter, r *http.Request, state string) bool {
	http.SetCookie(w, &http.Cookie{ //nolint:gosec // Secure is false only in development (http://localhost)
		Name: oidcStateCookie, Path: oidcStatePath, MaxAge: -1, HttpOnly: true, Secure: l.Cfg.CookieSecure, SameSite: http.SameSiteLaxMode,
	})
	c, err := r.Cookie(oidcStateCookie)
	return err == nil && state != "" && subtle.ConstantTimeCompare([]byte(c.Value), []byte(state)) == 1
}

func (l *WebLogin) fail(w http.ResponseWriter, r *http.Request, code string) {
	http.Redirect(w, r, l.Cfg.BackofficeURL+"/login/?error="+url.QueryEscape(code), http.StatusFound)
}

// SessionCookie sets (maxAge > 0) or clears (maxAge < 0) the owner session cookie.
func SessionCookie(value string, maxAge time.Duration, secure bool) *http.Cookie {
	c := &http.Cookie{ //nolint:gosec // Secure is false only in development (http://localhost)
		Name: CookieName, Value: value, Path: "/", MaxAge: int(maxAge.Seconds()),
		HttpOnly: true, Secure: secure, SameSite: http.SameSiteLaxMode,
	}
	if maxAge < 0 {
		c.MaxAge = -1
	}
	return c
}

func random() string {
	b := make([]byte, 24)
	if _, err := rand.Read(b); err != nil {
		panic("auth: crypto/rand failed: " + err.Error())
	}
	return base64.RawURLEncoding.EncodeToString(b)
}
