package catalog

import (
	"context"
	"encoding/json"
	"io"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
)

func TestSanitizePhotoMenu(t *testing.T) {
	long := strings.Repeat("a", 120)
	got, dropped := sanitizePhotoMenu(PhotoMenu{Categories: []PhotoCategory{
		{Name: "  ", Items: []PhotoItem{
			{Name: long, Variants: []PhotoVariant{{Price: 1000}}},
			{Name: "Teh", Variants: []PhotoVariant{{Name: "Panas", Price: 5000}, {Name: "panas", Price: 6000}, {Price: 7000}, {Name: "Dingin", Price: 8000}}},
			{Name: "", Variants: []PhotoVariant{{Price: 1000}}},
			{Name: "Mahal", Variants: []PhotoVariant{{Price: MaxPrice + 1}}},
		}},
		{Name: "Kosong"},
	}})
	if dropped != 2 || len(got.Categories) != 1 || got.Categories[0].Name != "Menu" {
		t.Fatalf("dropped %d, menu %+v", dropped, got)
	}
	items := got.Categories[0].Items
	if len([]rune(items[0].Name)) != 80 || len(items[1].Variants) != 2 || items[1].Variants[1].Name != "Dingin" {
		t.Fatalf("items = %+v", items)
	}
}

func TestOpenAIExtractor(t *testing.T) {
	reply, status := "", http.StatusOK
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		var req map[string]any
		raw, _ := io.ReadAll(r.Body)
		if err := json.Unmarshal(raw, &req); err != nil || req["store"] != false || r.URL.Path != "/responses" || r.Header.Get("Authorization") != "Bearer k" {
			t.Errorf("request %s %v", r.URL.Path, req["store"])
		}
		if !strings.Contains(string(raw), "data:image/jpeg;base64,eA==") {
			t.Error("photo missing")
		}
		w.WriteHeader(status)
		_, _ = io.WriteString(w, reply)
	}))
	defer srv.Close()
	o := OpenAIExtractor{APIKey: "k", Model: "m", BaseURL: srv.URL}
	read := func() (PhotoMenu, Usage, error) { return o.Extract(context.Background(), [][]byte{[]byte("x")}) }

	reply = `{"status":"completed","usage":{"input_tokens":7,"output_tokens":3},"output":[{"type":"reasoning"},{"type":"message","content":[{"type":"output_text","text":"{\"categories\":[{\"name\":\"Kopi\",\"items\":[]}]}"}]}]}`
	m, u, err := read()
	if err != nil || len(m.Categories) != 1 || u != (Usage{Model: "m", InputTokens: 7, OutputTokens: 3}) {
		t.Fatalf("%+v %+v %v", m, u, err)
	}
	reply = `{"status":"incomplete","usage":{"input_tokens":7,"output_tokens":3}}`
	if _, u, err = read(); err == nil || u.InputTokens != 7 {
		t.Fatalf("incomplete: %+v %v", u, err)
	}
	reply, status = `{"error":{"message":"slow down"}}`, http.StatusTooManyRequests
	if _, _, err = read(); err == nil || !strings.Contains(err.Error(), "slow down") {
		t.Fatalf("429: %v", err)
	}
}
