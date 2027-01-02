package httpapi

import (
	"context"
	"encoding/base64"
	"fmt"
	"net/http"
	"strings"
	"time"

	"github.com/middleearthdev/tapumi-pos/internal/apigen"
	"github.com/middleearthdev/tapumi-pos/internal/catalog"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
	"github.com/middleearthdev/tapumi-pos/internal/core/problem"
	"github.com/middleearthdev/tapumi-pos/internal/core/ratelimit"
)

// every import may cost a model call
var menuImportRule = ratelimit.Rule{Scope: "menu_import", Limit: 10, Window: time.Hour}

// allowPhotoUpload gives slow uplinks more than the server's 30 seconds to send five photos, and caps the body.
func allowPhotoUpload(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Method == http.MethodPost && strings.HasSuffix(r.URL.Path, "/menu-imports") {
			c := http.NewResponseController(w)
			// best effort: test recorders have no deadlines
			_ = c.SetReadDeadline(time.Now().Add(2 * time.Minute))
			_ = c.SetWriteDeadline(time.Now().Add(150 * time.Second))
			r.Body = http.MaxBytesReader(w, r.Body, int64(catalog.MaxPhotos*base64.StdEncoding.EncodedLen(catalog.MaxPhotoBytes)+1<<10))
		}
		next.ServeHTTP(w, r)
	})
}

func menuImportOut(m dbq.MenuImport) apigen.MenuImport {
	out := apigen.MenuImport{
		Id: m.ID, Status: apigen.MenuImportStatus(m.Status), ItemCount: int(m.ItemCount), DroppedCount: int(m.DroppedCount), SkippedCount: int(m.SkippedCount),
	}
	if m.Error != "" {
		out.Error = &m.Error
	}
	return out
}

// StartMenuImport queues menu photos for reading.
func (s *Server) StartMenuImport(ctx context.Context, req apigen.StartMenuImportRequestObject) (apigen.StartMenuImportResponseObject, error) {
	if s.d.MenuImporter == nil {
		return nil, problem.New(http.StatusForbidden, "feature_disabled", "Import dari foto belum aktif di server ini.")
	}
	if req.Body == nil {
		return nil, errNoBody
	}
	photos := make([][]byte, len(req.Body.Photos))
	for i, p := range req.Body.Photos {
		data, err := base64.StdEncoding.DecodeString(p)
		if err != nil {
			return nil, problem.New(http.StatusBadRequest, problem.CodeValidation, fmt.Sprintf("photos[%d]: Foto tidak bisa dibaca.", i))
		}
		photos[i] = data
	}
	// the outlet must exist for this merchant before it can use up the limit
	if _, err := s.d.Tenants.Outlet(ctx, req.OutletId); err != nil {
		return nil, mapErr(err)
	}
	res, err := s.d.Limiter.Allow(ctx, menuImportRule, req.OutletId.String())
	if err != nil {
		return nil, err
	}
	if !res.Allowed {
		return nil, problem.RateLimited(res.RetryAfter)
	}
	m, err := s.d.MenuImporter.Start(ctx, req.OutletId, photos)
	if err != nil {
		return nil, mapErr(err)
	}
	return apigen.StartMenuImport202JSONResponse(menuImportOut(m)), nil
}

// GetMenuImport returns the status of an import.
func (s *Server) GetMenuImport(ctx context.Context, req apigen.GetMenuImportRequestObject) (apigen.GetMenuImportResponseObject, error) {
	if s.d.MenuImporter == nil {
		return nil, problem.NotFound()
	}
	m, err := s.d.MenuImporter.Get(ctx, req.OutletId, req.ImportId)
	if err != nil {
		return nil, mapErr(err)
	}
	return apigen.GetMenuImport200JSONResponse(menuImportOut(m)), nil
}
