# syntax=docker/dockerfile:1
# One image for every backend process; compose picks the command (api, worker, migrate).
FROM golang:1.27-alpine AS build
WORKDIR /src
COPY go.mod go.sum ./
RUN --mount=type=cache,target=/go/pkg/mod go mod download
COPY . .
# timetzdata embeds the zone database so outlet time zones work without OS packages
RUN --mount=type=cache,target=/go/pkg/mod --mount=type=cache,target=/root/.cache/go-build \
    CGO_ENABLED=0 go build -trimpath -tags timetzdata -ldflags "-s -w" -o /out/ ./cmd/api ./cmd/worker ./cmd/migrate

FROM alpine:3.22
RUN apk add --no-cache ca-certificates
COPY --from=build /out/ /usr/local/bin/
ARG VERSION=dev
ENV APP_VERSION=${VERSION} HTTP_ADDR=:8080
USER 65532:65532
EXPOSE 8080
CMD ["api"]
