package auth

import (
	"context"
	"crypto/rand"
	"crypto/subtle"
	"encoding/base64"
	"encoding/json"
	"errors"
	"log/slog"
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

const oidcStateTTL = 10 * time.Minute

// Realm separates owner and platform admin sign-in: own paths, cookies, OAuth state and accounts.
type Realm struct {
	// Path is the route prefix, e.g. /v1/auth.
	Path        string
	Cookie      string
	StateCookie string
	StateKey    string
	TTL         time.Duration
	// Denied is the development sign-in message for an unknown email.
	Denied string
	// Login opens a session and returns its token, or ErrLoginFailed.
	Login func(ctx context.Context, email, subject, method string) (string, error)
}

// OwnerRealm signs owners in to the backoffice.
func OwnerRealm(s *Service) Realm {
	return Realm{
		Path: "/v1/auth", Cookie: CookieName, StateCookie: "poidc", StateKey: "auth:oidc:", TTL: SessionTTL,
		Denied: "Email ini tidak terdaftar sebagai owner.",
		Login: func(ctx context.Context, email, subject, method string) (string, error) {
			l, err := s.OwnerLogin(ctx, email, subject, method)
			return l.Token, err
		},
	}
}

// AdminRealm signs platform admins in to the platform admin web.
func AdminRealm(s *AdminService) Realm {
	return Realm{
		Path: "/v1/admin/auth", Cookie: AdminCookieName, StateCookie: "paoidc", StateKey: "auth:admin-oidc:", TTL: AdminSessionTTL,
		Denied: "Email ini tidak terdaftar sebagai admin.",
		Login:  s.Login,
	}
}

// WebConfig is the sign-in configuration of one web app.
type WebConfig struct {
	GoogleClientID     string
	GoogleClientSecret string
	// SiteURL is the web app origin; the Google callback goes through its /v1 proxy so the cookie stays first-party.
	SiteURL      string
	CookieSecure bool
	// DevLogin enables POST {Path}/dev-login (development only).
	DevLogin bool
}

// WebLogin serves {Path}/google/* and the dev login, outside the OpenAPI contract because they redirect or only set cookies.
type WebLogin struct {
	Realm Realm
	Log   *slog.Logger
	Redis *redis.Client
	Cfg   WebConfig

	mu       sync.Mutex
	provider *oidc.Provider
}

// Routes mounts the sign-in endpoints.
func (l *WebLogin) Routes(r chi.Router) {
	r.Get(l.Realm.Path+"/google/login", l.start)
	r.Get(l.Realm.Path+"/google/callback", l.callback)
	if l.Cfg.DevLogin {
		r.Post(l.Realm.Path+"/dev-login", l.devLogin)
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
		RedirectURL: l.Cfg.SiteURL + l.Realm.Path + "/google/callback", Scopes: []string{oidc.ScopeOpenID, "email"},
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
		l.Log.ErrorContext(r.Context(), "web login: oidc discovery", "err", err)
		l.fail(w, r, "sso_unavailable")
		return
	}
	state, nonce := random(), random()
	if err := l.Redis.Set(r.Context(), l.Realm.StateKey+state, nonce, oidcStateTTL).Err(); err != nil {
		l.fail(w, r, "sso_unavailable")
		return
	}
	http.SetCookie(w, &http.Cookie{ //nolint:gosec // Secure is false only in development (http://localhost)
		Name: l.Realm.StateCookie, Value: state, Path: l.Realm.Path + "/google/", MaxAge: int(oidcStateTTL.Seconds()),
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
	nonce, err := l.Redis.GetDel(ctx, l.Realm.StateKey+state).Result()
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
	token, err := l.Realm.Login(ctx, claims.Email, idTok.Subject, MethodGoogle)
	if err != nil {
		if !errors.Is(err, ErrLoginFailed) {
			l.Log.ErrorContext(ctx, "web login: session", "realm", l.Realm.Path, "err", err)
		}
		l.fail(w, r, "login_failed")
		return
	}
	http.SetCookie(w, sessionCookie(l.Realm.Cookie, token, l.Realm.TTL, l.Cfg.CookieSecure))
	http.Redirect(w, r, l.Cfg.SiteURL+"/", http.StatusFound)
}

// devLogin signs in by email without Google; development only.
func (l *WebLogin) devLogin(w http.ResponseWriter, r *http.Request) {
	var body struct {
		Email string `json:"email"`
	}
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 4096)).Decode(&body); err != nil {
		problem.Write(w, r, problem.BadRequest("Email wajib diisi."))
		return
	}
	token, err := l.Realm.Login(r.Context(), body.Email, "dev:"+body.Email, MethodDev)
	if errors.Is(err, ErrLoginFailed) {
		problem.Write(w, r, problem.New(http.StatusUnauthorized, problem.CodeLoginFailed, l.Realm.Denied))
		return
	}
	if err != nil {
		l.Log.ErrorContext(r.Context(), "dev login", "err", err)
		problem.Write(w, r, problem.Internal())
		return
	}
	http.SetCookie(w, sessionCookie(l.Realm.Cookie, token, l.Realm.TTL, l.Cfg.CookieSecure))
	w.WriteHeader(http.StatusNoContent)
}

func (l *WebLogin) checkState(w http.ResponseWriter, r *http.Request, state string) bool {
	http.SetCookie(w, &http.Cookie{ //nolint:gosec // Secure is false only in development (http://localhost)
		Name: l.Realm.StateCookie, Path: l.Realm.Path + "/google/", MaxAge: -1, HttpOnly: true, Secure: l.Cfg.CookieSecure, SameSite: http.SameSiteLaxMode,
	})
	c, err := r.Cookie(l.Realm.StateCookie)
	return err == nil && state != "" && subtle.ConstantTimeCompare([]byte(c.Value), []byte(state)) == 1
}

func (l *WebLogin) fail(w http.ResponseWriter, r *http.Request, code string) {
	http.Redirect(w, r, l.Cfg.SiteURL+"/login/?error="+url.QueryEscape(code), http.StatusFound)
}

// SessionCookie sets (maxAge > 0) or clears (maxAge < 0) the owner session cookie.
func SessionCookie(value string, maxAge time.Duration, secure bool) *http.Cookie {
	return sessionCookie(CookieName, value, maxAge, secure)
}

// AdminSessionCookie is SessionCookie for the platform admin.
func AdminSessionCookie(value string, maxAge time.Duration, secure bool) *http.Cookie {
	return sessionCookie(AdminCookieName, value, maxAge, secure)
}

func sessionCookie(name, value string, maxAge time.Duration, secure bool) *http.Cookie {
	c := &http.Cookie{ //nolint:gosec // Secure is false only in development (http://localhost)
		Name: name, Value: value, Path: "/", MaxAge: int(maxAge.Seconds()),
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
