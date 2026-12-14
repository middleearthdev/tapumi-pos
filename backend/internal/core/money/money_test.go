package money

import (
	"encoding/json"
	"os"
	"reflect"
	"testing"
)

type vectors struct {
	Pricing []struct {
		Name string `json:"name"`
		Order
		Expect Result `json:"expect"`
	} `json:"pricing"`
	CashRounding []struct {
		Due    int64  `json:"due"`
		Unit   int64  `json:"unit"`
		Mode   string `json:"mode"`
		Expect int64  `json:"expect"`
	} `json:"cashRounding"`
}

func load(t *testing.T) vectors {
	t.Helper()
	raw, err := os.ReadFile("../../../../testdata/pricing_vectors.json")
	if err != nil {
		t.Fatal(err)
	}
	var v vectors
	if err := json.Unmarshal(raw, &v); err != nil {
		t.Fatal(err)
	}
	return v
}

func TestPricingVectors(t *testing.T) {
	v := load(t)
	if len(v.Pricing) == 0 {
		t.Fatal("no vectors")
	}
	for _, c := range v.Pricing {
		t.Run(c.Name, func(t *testing.T) {
			got := Price(c.Order)
			if !reflect.DeepEqual(got, c.Expect) {
				t.Fatalf("got %+v\nwant %+v", got, c.Expect)
			}
		})
	}
}

func TestCashRoundingVectors(t *testing.T) {
	for _, c := range load(t).CashRounding {
		if got := CashRound(c.Due, c.Unit, c.Mode); got != c.Expect {
			t.Errorf("CashRound(%d, %d, %s) = %d, want %d", c.Due, c.Unit, c.Mode, got, c.Expect)
		}
	}
}

func TestCashRoundingNeverChangesTax(t *testing.T) {
	r := Price(Order{Settings: Settings{TaxRateBP: 1000}, Lines: []Line{{UnitPrice: 45500, Qty: 1, Taxable: true}}})
	if CashRound(r.Total, 1000, "down") == r.Total || r.Tax != 4550 {
		t.Fatalf("rounding must be separate from tax: %+v", r)
	}
}

func TestExpectedCashVectors(t *testing.T) {
	raw, err := os.ReadFile("../../../../testdata/cash_vectors.json")
	if err != nil {
		t.Fatal(err)
	}
	var cases []struct {
		Name string `json:"name"`
		Drawer
		Counted    int64 `json:"counted"`
		Expected   int64 `json:"expected"`
		Difference int64 `json:"difference"`
	}
	if err := json.Unmarshal(raw, &cases); err != nil {
		t.Fatal(err)
	}
	for _, c := range cases {
		got := ExpectedCash(c.Drawer)
		if got != c.Expected || c.Counted-got != c.Difference {
			t.Errorf("%s: expected %d (want %d), difference %d (want %d)", c.Name, got, c.Expected, c.Counted-got, c.Difference)
		}
	}
}
