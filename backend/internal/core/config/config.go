// Package config reads process configuration from the environment.
package config

import (
	"crypto/sha256"
	"encoding/base64"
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
	// PIIEncKey and PIIPepper protect owner phone numbers (docs/ARCHITECTURE.md).
	PIIEncKey []byte
	PIIPepper []byte
	// OpenAIAPIKey reads menu photos; empty turns the feature off outside development, where a sample menu stands in.
	OpenAIAPIKey    string
	MenuImportModel string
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
		OpenAIAPIKey:       getenv("OPENAI_API_KEY"),
		MenuImportModel:    or(getenv("MENU_IMPORT_MODEL"), "gpt-6-luna"),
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
	var err error
	if c.PIIEncKey, err = secret(getenv("PII_ENC_KEY"), "PII_ENC_KEY", c.IsDev()); err != nil {
		errs = append(errs, err)
	}
	if c.PIIPepper, err = secret(getenv("PII_PEPPER"), "PII_PEPPER", c.IsDev()); err != nil {
		errs = append(errs, err)
	}
	return c, errors.Join(errs...)
}

// IsDev reports whether dev-only behaviour (seed data, verbose errors) is allowed.
func (c Config) IsDev() bool { return c.Env == EnvDevelopment }

// secret decodes a base64 32-byte key; development falls back to a fixed, publicly known key.
func secret(b64, key string, dev bool) ([]byte, error) {
	if b64 == "" {
		if !dev {
			return nil, fmt.Errorf("%s is required outside development", key)
		}
		sum := sha256.Sum256([]byte("tapumipos-insecure-dev-" + key))
		return sum[:], nil
	}
	b, err := base64.StdEncoding.DecodeString(b64)
	if err != nil {
		return nil, fmt.Errorf("%s must be base64", key)
	}
	if len(b) != 32 {
		return nil, fmt.Errorf("%s must decode to 32 bytes, got %d", key, len(b))
	}
	return b, nil
}

// MenuImport reports whether menu photos can be read.
func (c Config) MenuImport() bool { return c.OpenAIAPIKey != "" || c.IsDev() }

func or(v, def string) string {
	if v == "" {
		return def
	}
	return v
}
