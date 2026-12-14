package device

import "testing"

func TestFreeDeviceCode(t *testing.T) {
	if c, _ := FreeDeviceCode(nil); c != "A1" {
		t.Fatalf("first = %s", c)
	}
	if c, _ := FreeDeviceCode([]string{"A1", "A2", "A4"}); c != "A3" {
		t.Fatalf("gap = %s", c)
	}
	var all []string
	for l := 'A'; l <= 'Z'; l++ {
		for d := '1'; d <= '9'; d++ {
			all = append(all, string([]rune{l, d}))
		}
	}
	if c, _ := FreeDeviceCode(all[:9]); c != "B1" {
		t.Fatalf("after A9 = %s", c)
	}
	if _, ok := FreeDeviceCode(all); ok {
		t.Fatal("all 234 codes used must fail")
	}
}

func TestNormalizeCode(t *testing.T) {
	for in, want := range map[string]string{
		"abc234": "ABC234", " ABC 234 ": "ABC234", "tapumipos-pair:ABC234": "ABC234", "TAPUMIPOS-PAIR:abc-234": "ABC234",
	} {
		if got := NormalizeCode(in); got != want {
			t.Errorf("%q = %q, want %q", in, got, want)
		}
	}
}

func TestRandomCodeAlphabet(t *testing.T) {
	for range 200 {
		c, err := randomCode(6)
		if err != nil || len(c) != 6 {
			t.Fatal(c, err)
		}
		for _, r := range c {
			if r == '0' || r == 'O' || r == '1' || r == 'I' || r == 'L' {
				t.Fatalf("ambiguous char in %s", c)
			}
		}
	}
}
