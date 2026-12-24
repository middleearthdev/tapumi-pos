package auth

import (
	"context"
	"errors"
	"fmt"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/middleearthdev/tapumi-pos/internal/core/clock"
	"github.com/middleearthdev/tapumi-pos/internal/core/db"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
	"github.com/middleearthdev/tapumi-pos/internal/core/ids"
)

// AdminCookieName differs from the owner's cookie so one browser can hold both sessions.
const AdminCookieName = "pasid"

// AdminSessionTTL is one working day because an admin can change every merchant.
const AdminSessionTTL = 12 * time.Hour

// Admin is the resolved platform admin session for a request.
type Admin struct {
	SessionID uuid.UUID
	ID        uuid.UUID
	Name      string
	Email     string
}

// AdminService owns platform admin sign-in and sessions (docs/ADMIN.md).
type AdminService struct {
	Pool  *pgxpool.Pool
	Clock clock.Clock
}

// Login opens a session for an active platform admin; the first Google sign-in binds its subject.
func (s *AdminService) Login(ctx context.Context, email, subject, method string) (string, error) {
	email, err := NormalizeEmail(email)
	if err != nil {
		return "", ErrLoginFailed
	}
	token, hash := newToken()
	err = db.InTx(ctx, s.Pool, func(q *dbq.Queries) error {
		a, err := q.GetActiveAdminByEmail(ctx, email)
		if errors.Is(err, pgx.ErrNoRows) {
			return ErrLoginFailed
		}
		if err != nil {
			return err
		}
		n, err := q.BindAdminGoogle(ctx, dbq.BindAdminGoogleParams{ID: a.ID, GoogleSub: &subject})
		if err != nil {
			return err
		}
		if n == 0 {
			return ErrLoginFailed
		}
		return q.CreateAdminSession(ctx, dbq.CreateAdminSessionParams{
			ID: ids.New(), TokenHash: hash, AdminID: a.ID, AuthMethod: method, ExpiresAt: s.Clock.Now().Add(AdminSessionTTL),
		})
	})
	if err != nil {
		return "", err
	}
	return token, nil
}

// Resolve returns the admin of a session token; revoked, expired or deactivated sessions fail.
func (s *AdminService) Resolve(ctx context.Context, token string) (Admin, error) {
	if token == "" {
		return Admin{}, ErrNoSession
	}
	r, err := dbq.New(s.Pool).GetAdminSessionByTokenHash(ctx, hashToken(token))
	if errors.Is(err, pgx.ErrNoRows) {
		return Admin{}, ErrNoSession
	}
	if err != nil {
		return Admin{}, fmt.Errorf("auth: resolve admin: %w", err)
	}
	if r.RevokedAt != nil || !s.Clock.Now().Before(r.ExpiresAt) || !r.Active {
		return Admin{}, ErrNoSession
	}
	return Admin{SessionID: r.ID, ID: r.AdminID, Name: r.Name, Email: r.Email}, nil
}

// Logout revokes one session.
func (s *AdminService) Logout(ctx context.Context, sessionID uuid.UUID) error {
	return dbq.New(s.Pool).RevokeAdminSession(ctx, dbq.RevokeAdminSessionParams{RevokedAt: s.Clock.Now(), ID: sessionID})
}
