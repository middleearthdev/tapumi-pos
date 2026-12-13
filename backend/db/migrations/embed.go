// Package migrations embeds the goose SQL files so tests can migrate a fresh database.
package migrations

import "embed"

// FS holds every goose migration in this directory.
//
//go:embed *.sql
var FS embed.FS
