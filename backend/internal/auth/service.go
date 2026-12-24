// Package auth signs owners in to the backoffice and resolves their sessions (docs/AUTH.md).
package auth

import (
	"context"
	"crypto/rand"
	"crypto/sha256"
	"encoding/base64"
	"errors"
	"fmt"
	"log/slog"
	"net/mail"
	"strings"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/middleearthdev/tapumi-pos/internal/core/clock"
	"github.com/middleearthdev/tapumi-pos/internal/core/db"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
	"github.com/middleearthdev/tapumi-pos/internal/core/ids"
)

// SessionTTL is how long an owner stays signed in on one browser.
const SessionTTL = 30 * 24 * time.Hour

// Errors returned by the service.
var (
	// ErrLoginFailed covers every refused sign-in so the response never tells which emails are owners.
	ErrLoginFailed = errors.New("auth: login failed")
	ErrNoSession   = errors.New("auth: no valid session")
)

// Methods recorded on owner_sessions.auth_method.
const (
	MethodGoogle = "google"
	MethodDev    = "dev"
)

// Owner is the resolved owner session for a request.
type Owner struct {
	SessionID    uuid.UUID
	StaffID      uuid.UUID
	MerchantID   uuid.UUID
	Name         string
	Email        string
	MerchantName string
}

// Login is a new session; Token goes only into the HttpOnly cookie.
type Login struct {
	Token string
	Owner Owner
}

// Service owns owner sign-in and sessions.
type Service struct {
	Pool  *pgxpool.Pool
	Clock clock.Clock
	Log   *slog.Logger
}

// NormalizeEmail lowercases and validates an address the way the platform admin stores it.
func NormalizeEmail(email string) (string, error) {
	email = strings.ToLower(strings.TrimSpace(email))
	addr, err := mail.ParseAddress(email)
	if err != nil || addr.Address != email || !strings.Contains(email, "@") {
		return "", fmt.Errorf("auth: invalid email")
	}
	return email, nil
}

// OwnerLogin opens a session for the first merchant of an owner email; the first Google sign-in binds its subject so a recycled address cannot take over.
func (s *Service) OwnerLogin(ctx context.Context, email, subject, method string) (Login, error) {
	email, err := NormalizeEmail(email)
	if err != nil {
		return Login{}, ErrLoginFailed
	}
	var out Login
	err = db.InTx(ctx, s.Pool, func(q *dbq.Queries) error {
		rows, err := q.ListActiveOwnersByEmail(ctx, &email)
		if err != nil {
			return err
		}
		for _, r := range rows {
			n, err := q.BindOwnerGoogle(ctx, dbq.BindOwnerGoogleParams{ID: r.ID, GoogleSub: &subject})
			if err != nil {
				return err
			}
			if n == 0 {
				continue
			}
			token, hash := newToken()
			now := s.Clock.Now()
			sessionID := ids.New()
			if err := q.CreateOwnerSession(ctx, dbq.CreateOwnerSessionParams{
				ID: sessionID, TokenHash: hash, StaffID: r.ID, MerchantID: r.MerchantID,
				AuthMethod: method, ExpiresAt: now.Add(SessionTTL), LastSeenAt: &now,
			}); err != nil {
				return err
			}
			out = Login{Token: token, Owner: Owner{
				SessionID: sessionID, StaffID: r.ID, MerchantID: r.MerchantID,
				Name: r.Name, Email: email, MerchantName: r.MerchantName,
			}}
			return nil
		}
		return ErrLoginFailed
	})
	if err != nil {
		return Login{}, err
	}
	return out, nil
}

// Resolve returns the owner of a session token; revoked and expired sessions fail, and so do those of a deactivated owner or merchant.
func (s *Service) Resolve(ctx context.Context, token string) (Owner, error) {
	if token == "" {
		return Owner{}, ErrNoSession
	}
	var o Owner
	err := db.InTx(ctx, s.Pool, func(q *dbq.Queries) error {
		r, err := q.GetOwnerSessionByTokenHash(ctx, hashToken(token))
		if err != nil {
			return err
		}
		now := s.Clock.Now()
		if r.RevokedAt != nil || !now.Before(r.ExpiresAt) || r.MerchantDisabledAt != nil || !r.OwnerActive || r.OwnerRole != "owner" {
			return ErrNoSession
		}
		// one write per minute at most keeps every backoffice request from updating the row
		if r.LastSeenAt == nil || now.Sub(*r.LastSeenAt) > time.Minute {
			if err := q.TouchOwnerSession(ctx, dbq.TouchOwnerSessionParams{SeenAt: now, ID: r.ID}); err != nil {
				return err
			}
		}
		email := ""
		if r.OwnerEmail != nil {
			email = *r.OwnerEmail
		}
		o = Owner{SessionID: r.ID, StaffID: r.StaffID, MerchantID: r.MerchantID, Name: r.OwnerName, Email: email, MerchantName: r.MerchantName}
		return nil
	})
	if errors.Is(err, pgx.ErrNoRows) || errors.Is(err, ErrNoSession) {
		return Owner{}, ErrNoSession
	}
	if err != nil {
		return Owner{}, fmt.Errorf("auth: resolve: %w", err)
	}
	return o, nil
}

// Logout revokes one session.
func (s *Service) Logout(ctx context.Context, sessionID uuid.UUID) error {
	return db.InTx(ctx, s.Pool, func(q *dbq.Queries) error {
		return q.RevokeOwnerSession(ctx, dbq.RevokeOwnerSessionParams{RevokedAt: s.Clock.Now(), ID: sessionID})
	})
}

func newToken() (string, []byte) {
	b := make([]byte, 32)
	if _, err := rand.Read(b); err != nil {
		panic("auth: crypto/rand failed: " + err.Error())
	}
	t := base64.RawURLEncoding.EncodeToString(b)
	return t, hashToken(t)
}

func hashToken(t string) []byte {
	h := sha256.Sum256([]byte(t))
	return h[:]
}
