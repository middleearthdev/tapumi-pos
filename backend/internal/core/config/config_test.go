package config

import (
	"bytes"
	"encoding/base64"
	"strings"
	"testing"
)

func env(m map[string]string) func(string) string { return func(k string) string { return m[k] } }

// testKey is a valid PII_ENC_KEY / PII_PEPPER value.
var testKey = base64.StdEncoding.EncodeToString(bytes.Repeat([]byte{1}, 32))

func TestLoadPIIKeys(t *testing.T) {
	base := map[string]string{"DATABASE_URL": "postgres://u@x/y", "REDIS_URL": "redis://x"}
	c, err := Load(env(base))
	if err != nil || len(c.PIIEncKey) != 32 || len(c.PIIPepper) != 32 || bytes.Equal(c.PIIEncKey, c.PIIPepper) {
		t.Fatalf("dev keys = %d, %d bytes, %v", len(c.PIIEncKey), len(c.PIIPepper), err)
	}
	base["PII_ENC_KEY"], base["PII_PEPPER"] = "not base64!", base64.StdEncoding.EncodeToString([]byte("short"))
	if _, err := Load(env(base)); err == nil || !strings.Contains(err.Error(), "PII_ENC_KEY") || !strings.Contains(err.Error(), "PII_PEPPER") {
		t.Fatalf("bad keys must fail, got %v", err)
	}
	base["APP_ENV"], base["BACKOFFICE_URL"], base["ADMIN_URL"] = "staging", "https://pos.example.test", "https://admin.example.test"
	delete(base, "PII_ENC_KEY")
	base["PII_PEPPER"] = testKey
	if _, err := Load(env(base)); err == nil || !strings.Contains(err.Error(), "PII_ENC_KEY is required") {
		t.Fatalf("missing key outside development must fail, got %v", err)
	}
	base["PII_ENC_KEY"] = testKey
	if c, err := Load(env(base)); err != nil || c.PIIEncKey[0] != 1 {
		t.Fatalf("staging keys: %v", err)
	}
}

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
	if _, err := Load(env(map[string]string{"APP_ENV": "production", "DATABASE_URL": "postgres://u@postgres:5432/x?sslmode=disable", "REDIS_URL": "redis://x", "BACKOFFICE_URL": "https://pos.tapumi.app", "ADMIN_URL": "https://admin.example.test", "PII_ENC_KEY": testKey, "PII_PEPPER": testKey})); err != nil {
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
	base["PII_ENC_KEY"], base["PII_PEPPER"] = testKey, testKey
	if c, err := Load(env(base)); err != nil || c.BackofficeURL != "https://pos.example.test" {
		t.Fatalf("https = %q, %v", c.BackofficeURL, err)
	}
}
