// Package config reads process configuration from the environment.
package config

import (
	"errors"
	"fmt"
	"os"
	"strings"
)

// Config is shared by api, worker, migrate and seed.
type Config struct {
	Env         string
	HTTPAddr    string
	DatabaseURL string
	RedisURL    string
	LogLevel    string
	Version     string
	// BackofficeURL is the backoffice origin used for the Google redirect (docs/AUTH.md).
	BackofficeURL string
	// AdminURL is the platform admin origin (docs/ADMIN.md).
	AdminURL           string
	GoogleClientID     string
	GoogleClientSecret string
	// TrustProxy is true when Caddy sits in front and appends the client IP to X-Forwarded-For.
	TrustProxy bool
}

// Envs that a process may run in.
const (
	EnvDevelopment = "development"
	EnvStaging     = "staging"
	EnvProduction  = "production"
)

// Load reads the environment; getenv is os.Getenv outside tests.
func Load(getenv func(string) string) (Config, error) {
	if getenv == nil {
		getenv = os.Getenv
	}
	c := Config{
		Env:         or(getenv("APP_ENV"), EnvDevelopment),
		HTTPAddr:    or(getenv("HTTP_ADDR"), ":8080"),
		DatabaseURL: getenv("DATABASE_URL"),
		RedisURL:    getenv("REDIS_URL"),
		LogLevel:    or(getenv("LOG_LEVEL"), "info"),
		Version:     or(getenv("APP_VERSION"), "dev"),

		BackofficeURL:      strings.TrimRight(or(getenv("BACKOFFICE_URL"), "http://localhost:3100"), "/"),
		AdminURL:           strings.TrimRight(or(getenv("ADMIN_URL"), "http://localhost:3200"), "/"),
		GoogleClientID:     getenv("GOOGLE_CLIENT_ID"),
		GoogleClientSecret: getenv("GOOGLE_CLIENT_SECRET"),
		TrustProxy:         getenv("TRUST_PROXY") == "true",
	}
	var errs []error
	switch c.Env {
	case EnvDevelopment, EnvStaging, EnvProduction:
	default:
		errs = append(errs, fmt.Errorf("APP_ENV must be development, staging or production, got %q", c.Env))
	}
	if c.DatabaseURL == "" {
		errs = append(errs, errors.New("DATABASE_URL is required"))
	}
	if c.RedisURL == "" {
		errs = append(errs, errors.New("REDIS_URL is required"))
	}
	if c.Env == EnvProduction && strings.Contains(c.DatabaseURL, "sslmode=disable") && !strings.Contains(c.DatabaseURL, "@postgres:") {
		errs = append(errs, errors.New("DATABASE_URL must not disable TLS outside the compose network in production"))
	}
	if c.Env != EnvDevelopment && !strings.HasPrefix(c.BackofficeURL, "https://") {
		errs = append(errs, errors.New("BACKOFFICE_URL must be https outside development"))
	}
	if c.Env != EnvDevelopment && !strings.HasPrefix(c.AdminURL, "https://") {
		errs = append(errs, errors.New("ADMIN_URL must be https outside development"))
	}
	return c, errors.Join(errs...)
}

// IsDev reports whether dev-only behaviour (seed data, verbose errors) is allowed.
func (c Config) IsDev() bool { return c.Env == EnvDevelopment }

func or(v, def string) string {
	if v == "" {
		return def
	}
	return v
}
