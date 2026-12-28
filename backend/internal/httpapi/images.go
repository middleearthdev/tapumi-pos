package httpapi

import (
	"context"
	"encoding/base64"
	"net/http"

	"github.com/google/uuid"

	"github.com/middleearthdev/tapumi-pos/internal/apigen"
	"github.com/middleearthdev/tapumi-pos/internal/core/problem"
	"github.com/middleearthdev/tapumi-pos/internal/device"
	"github.com/middleearthdev/tapumi-pos/internal/tenant"
)

func (s *Server) outletImage(ctx context.Context, outletID uuid.UUID, kind apigen.OutletImageKind) (apigen.OutletImage, error) {
	if !kind.Valid() {
		return apigen.OutletImage{}, problem.NotFound()
	}
	img, err := s.d.Tenants.Image(ctx, outletID, string(kind))
	if err != nil {
		return apigen.OutletImage{}, mapErr(err)
	}
	return apigen.OutletImage{ContentType: img.ContentType, Hash: img.Hash, Data: base64.StdEncoding.EncodeToString(img.Data)}, nil
}

// GetOutletImage returns an image for the backoffice preview.
func (s *Server) GetOutletImage(ctx context.Context, req apigen.GetOutletImageRequestObject) (apigen.GetOutletImageResponseObject, error) {
	img, err := s.outletImage(ctx, req.OutletId, req.Kind)
	if err != nil {
		return nil, err
	}
	return apigen.GetOutletImage200JSONResponse(img), nil
}

// PutOutletImage stores an uploaded image.
func (s *Server) PutOutletImage(ctx context.Context, req apigen.PutOutletImageRequestObject) (apigen.PutOutletImageResponseObject, error) {
	if !req.Kind.Valid() {
		return nil, problem.NotFound()
	}
	if req.Body == nil {
		return nil, errNoBody
	}
	if len(req.Body.Data) > base64.StdEncoding.EncodedLen(tenant.MaxImageBytes) {
		return nil, problem.New(http.StatusBadRequest, problem.CodeValidation, "data: Ukuran gambar maksimal 1 MB.")
	}
	data, err := base64.StdEncoding.DecodeString(req.Body.Data)
	if err != nil {
		return nil, problem.New(http.StatusBadRequest, problem.CodeValidation, "data: Pakai gambar PNG atau JPG.")
	}
	o, err := s.d.Tenants.PutImage(ctx, req.OutletId, string(req.Kind), data)
	if err != nil {
		return nil, mapErr(err)
	}
	return apigen.PutOutletImage200JSONResponse(outletSettings(o)), nil
}

// DeleteOutletImage removes an image.
func (s *Server) DeleteOutletImage(ctx context.Context, req apigen.DeleteOutletImageRequestObject) (apigen.DeleteOutletImageResponseObject, error) {
	if !req.Kind.Valid() {
		return nil, problem.NotFound()
	}
	o, err := s.d.Tenants.DeleteImage(ctx, req.OutletId, string(req.Kind))
	if err != nil {
		return nil, mapErr(err)
	}
	return apigen.DeleteOutletImage200JSONResponse(outletSettings(o)), nil
}

// GetDeviceOutletImage returns an image of the device's own outlet.
func (s *Server) GetDeviceOutletImage(ctx context.Context, req apigen.GetDeviceOutletImageRequestObject) (apigen.GetDeviceOutletImageResponseObject, error) {
	d, ok := device.From(ctx)
	if !ok {
		return nil, problem.Unauthorized()
	}
	img, err := s.outletImage(ctx, d.OutletID, req.Kind)
	if err != nil {
		return nil, err
	}
	return apigen.GetDeviceOutletImage200JSONResponse(img), nil
}
