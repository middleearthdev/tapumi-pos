package tenant

import (
	"bytes"
	"image"
	"image/gif"
	"image/jpeg"
	"image/png"
	"testing"
)

func TestCheckImage(t *testing.T) {
	enc := func(w, h int, f func(*bytes.Buffer, image.Image) error) []byte {
		var b bytes.Buffer
		if err := f(&b, image.NewGray(image.Rect(0, 0, w, h))); err != nil {
			t.Fatal(err)
		}
		return b.Bytes()
	}
	asPNG := func(b *bytes.Buffer, i image.Image) error { return png.Encode(b, i) }
	asJPEG := func(b *bytes.Buffer, i image.Image) error { return jpeg.Encode(b, i, nil) }
	asGIF := func(b *bytes.Buffer, i image.Image) error { return gif.Encode(b, i, nil) }
	ok := enc(300, 300, asPNG)
	cases := []struct {
		name, want string
		data       []byte
	}{
		{"png", "image/png", ok},
		{"jpeg", "image/jpeg", enc(300, 300, asJPEG)},
		{"gif", "", enc(10, 10, asGIF)},
		{"empty", "", nil},
		{"text", "", []byte("<svg/>")},
		{"cut off", "", ok[:len(ok)/2]},
		{"too wide", "", enc(MaxImageSide+1, 1, asPNG)},
		{"too big", "", append(append([]byte{}, ok...), make([]byte, MaxImageBytes)...)},
	}
	for _, c := range cases {
		got, err := checkImage(c.data)
		if got != c.want || (err == nil) != (c.want != "") {
			t.Errorf("%s: got %q, %v; want %q", c.name, got, err, c.want)
		}
	}
}
