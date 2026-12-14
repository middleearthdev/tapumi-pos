// Package validate collects field errors with Indonesian messages for problem details.
package validate

import (
	"fmt"
	"sort"
	"strings"
	"unicode/utf8"
)

// Error lists invalid fields; keys are API field names, nested ones like variants[1].price.
type Error struct {
	Fields map[string]string
}

func (e *Error) Error() string { return "validation failed: " + e.Detail() }

// Detail is "field: message" lines in a stable order, the format the backoffice maps to inputs.
func (e *Error) Detail() string {
	keys := make([]string, 0, len(e.Fields))
	for k := range e.Fields {
		keys = append(keys, k)
	}
	sort.Strings(keys)
	parts := make([]string, len(keys))
	for i, k := range keys {
		parts[i] = k + ": " + e.Fields[k]
	}
	return strings.Join(parts, "\n")
}

// Collector accumulates the first error per field.
type Collector struct{ fields map[string]string }

// Add records msg for field unless the field already has one.
func (c *Collector) Add(field, msg string) {
	if c.fields == nil {
		c.fields = map[string]string{}
	}
	if _, ok := c.fields[field]; !ok {
		c.fields[field] = msg
	}
}

// Text checks a trimmed text length; min 0 means optional.
func (c *Collector) Text(field, v string, minLen, maxLen int) {
	n := utf8.RuneCountInString(v)
	switch {
	case minLen > 0 && n == 0:
		c.Add(field, "Wajib diisi.")
	case n > maxLen:
		c.Add(field, fmt.Sprintf("Maksimal %d karakter.", maxLen))
	}
}

// Err returns nil when nothing was added.
func (c *Collector) Err() error {
	if len(c.fields) == 0 {
		return nil
	}
	return &Error{Fields: c.fields}
}
