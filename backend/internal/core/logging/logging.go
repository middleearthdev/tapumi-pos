// Package logging builds the JSON slog logger and keeps PII out of logs.
package logging

import (
	"io"
	"log/slog"
	"net/netip"
	"strings"
)

// Redacted replaces the value of any attribute whose key looks sensitive.
const Redacted = "[REDACTED]"

var sensitiveKeys = []string{"phone", "pin", "token", "authorization", "cookie", "password", "secret", "email", "reference"}

// New returns a JSON logger; level is debug, info, warn or error.
func New(w io.Writer, level string) *slog.Logger {
	var lvl slog.Level
	if err := lvl.UnmarshalText([]byte(level)); err != nil {
		lvl = slog.LevelInfo
	}
	return slog.New(slog.NewJSONHandler(w, &slog.HandlerOptions{Level: lvl, ReplaceAttr: redact}))
}

func redact(_ []string, a slog.Attr) slog.Attr {
	key := strings.ToLower(a.Key)
	for _, s := range sensitiveKeys {
		if strings.Contains(key, s) {
			return slog.String(a.Key, Redacted)
		}
	}
	return a
}

// MaskPhone renders an E.164 number as "+62 812-••••-7890" for logs and staff UIs.
func MaskPhone(e164 string) string {
	digits := strings.TrimPrefix(e164, "+")
	if len(digits) < 8 || strings.Trim(digits, "0123456789") != "" {
		return "••••"
	}
	last4 := digits[len(digits)-4:]
	if rest, ok := strings.CutPrefix(digits, "62"); ok && len(rest) >= 7 {
		return "+62 " + rest[:3] + "-••••-" + last4
	}
	return "+••• ••••-" + last4
}

// MaskIP keeps the network (/24 for IPv4, /48 for IPv6) so logs show which proxy or cafe network hit a limit, not the visitor.
func MaskIP(ip string) string {
	addr, err := netip.ParseAddr(ip)
	if err != nil {
		return "invalid"
	}
	bits := 48
	if addr.Is4() {
		bits = 24
	}
	p, _ := addr.Prefix(bits)
	return p.String()
}
