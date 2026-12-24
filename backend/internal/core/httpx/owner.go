package httpx

import (
	"context"
	"errors"
	"log/slog"
	"net/http"

	"github.com/middleearthdev/tapumi-pos/internal/auth"
	"github.com/middleearthdev/tapumi-pos/internal/core/problem"
	"github.com/middleearthdev/tapumi-pos/internal/core/tenantctx"
)

// ClientHeader must be "web" on cookie writes: pos.tapumi.app shares a site with other tapumi.app apps, so SameSite=Lax alone does not stop CSRF.
const ClientHeader = "X-Pos-Client"

// OwnerResolver is implemented by auth.Service.
type OwnerResolver interface {
	Resolve(ctx context.Context, token string) (auth.Owner, error)
}

// AdminResolver is implemented by auth.AdminService.
type AdminResolver interface {
	Resolve(ctx context.Context, token string) (auth.Admin, error)
}

// RequireOwner resolves the psid cookie, enforces the CSRF header on writes and scopes the request to the owner's merchant.
func RequireOwner(res OwnerResolver, log *slog.Logger) func(http.Handler) http.Handler {
	return requireCookie(auth.CookieName, log, func(ctx context.Context, token string) (context.Context, error) {
		o, err := res.Resolve(ctx, token)
		if err != nil {
			return nil, err
		}
		return tenantctx.WithMerchant(auth.WithOwner(ctx, o), o.MerchantID), nil
	})
}

// RequireAdmin resolves the pasid cookie and enforces the CSRF header on writes; it never sets a merchant.
func RequireAdmin(res AdminResolver, log *slog.Logger) func(http.Handler) http.Handler {
	return requireCookie(auth.AdminCookieName, log, func(ctx context.Context, token string) (context.Context, error) {
		a, err := res.Resolve(ctx, token)
		if err != nil {
			return nil, err
		}
		return auth.WithAdmin(ctx, a), nil
	})
}

func requireCookie(name string, log *slog.Logger, resolve func(context.Context, string) (context.Context, error)) func(http.Handler) http.Handler {
	return func(next http.Handler) http.Handler {
		return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			c, err := r.Cookie(name)
			if err != nil {
				problem.Write(w, r, problem.Unauthorized())
				return
			}
			if !safeMethod(r.Method) && r.Header.Get(ClientHeader) != "web" {
				problem.Write(w, r, problem.New(http.StatusForbidden, problem.CodeCSRF, ""))
				return
			}
			ctx, err := resolve(r.Context(), c.Value)
			switch {
			case errors.Is(err, auth.ErrNoSession):
				problem.Write(w, r, problem.Unauthorized())
				return
			case err != nil:
				log.ErrorContext(r.Context(), "web session", "cookie", name, "request_id", RequestIDFrom(r.Context()), "err", err)
				problem.Write(w, r, problem.Internal())
				return
			}
			next.ServeHTTP(w, r.WithContext(ctx))
		})
	}
}

func safeMethod(m string) bool {
	return m == http.MethodGet || m == http.MethodHead || m == http.MethodOptions
}
