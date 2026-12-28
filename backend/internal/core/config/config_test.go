package config

import (
	"strings"
	"testing"
)

func env(m map[string]string) func(string) string { return func(k string) string { return m[k] } }

func TestLoadDefaults(t *testing.T) {
	c, err := Load(env(map[string]string{"DATABASE_URL": "postgres://x", "REDIS_URL": "redis://x"}))
	if err != nil {
		t.Fatal(err)
	}
	if c.Env != EnvDevelopment || c.HTTPAddr != ":8080" || c.LogLevel != "info" || c.Version != "dev" || !c.IsDev() {
		t.Fatalf("defaults = %+v", c)
	}
}

func TestLoadErrors(t *testing.T) {
	_, err := Load(env(map[string]string{"APP_ENV": "prod"}))
	if err == nil {
		t.Fatal("want error")
	}
	for _, want := range []string{"APP_ENV", "DATABASE_URL", "REDIS_URL"} {
		if !strings.Contains(err.Error(), want) {
			t.Errorf("error %q does not mention %s", err, want)
		}
	}
}

func TestLoadProductionTLS(t *testing.T) {
	_, err := Load(env(map[string]string{"APP_ENV": "production", "DATABASE_URL": "postgres://u@db.example.com/x?sslmode=disable", "REDIS_URL": "redis://x"}))
	if err == nil {
		t.Fatal("production over the internet without TLS must fail")
	}
	if _, err := Load(env(map[string]string{"APP_ENV": "production", "DATABASE_URL": "postgres://u@postgres:5432/x?sslmode=disable", "REDIS_URL": "redis://x", "BACKOFFICE_URL": "https://pos.tapumi.app", "ADMIN_URL": "https://admin.example.test"})); err != nil {
		t.Fatalf("compose network is allowed: %v", err)
	}
}

func TestLoadBackofficeURL(t *testing.T) {
	base := map[string]string{"DATABASE_URL": "postgres://u@x/y", "REDIS_URL": "redis://x"}
	c, err := Load(env(base))
	if err != nil || c.BackofficeURL != "http://localhost:3100" {
		t.Fatalf("dev default = %q, %v", c.BackofficeURL, err)
	}
	base["APP_ENV"], base["BACKOFFICE_URL"] = "staging", "http://pos.example.test/"
	if _, err := Load(env(base)); err == nil {
		t.Fatal("plain http outside development must fail")
	}
	base["BACKOFFICE_URL"] = "https://pos.example.test/"
	if _, err := Load(env(base)); err == nil || !strings.Contains(err.Error(), "ADMIN_URL") {
		t.Fatalf("missing https ADMIN_URL outside development must fail, got %v", err)
	}
	base["ADMIN_URL"] = "https://admin.example.test"
	if c, err := Load(env(base)); err != nil || c.BackofficeURL != "https://pos.example.test" {
		t.Fatalf("https = %q, %v", c.BackofficeURL, err)
	}
}
