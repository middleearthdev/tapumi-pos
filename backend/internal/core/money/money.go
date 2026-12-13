// Package money prices an order exactly as docs/ORDERS.md → Urutan perhitungan; Kotlin core/money mirrors it.
package money

import (
	"math/big"
)

// DiscountKind is percent (value in basis points) or a fixed rupiah amount.
type DiscountKind string

// Discount kinds, matching ORDERS.md.
const (
	DiscountPercent DiscountKind = "percent"
	DiscountAmount  DiscountKind = "amount"
)

// Discount is optional; a nil pointer means none.
type Discount struct {
	Kind  DiscountKind `json:"kind"`
	Value int64        `json:"value"`
}

// Settings are the outlet's tax and service rules, rates in basis points (1000 = 10%).
type Settings struct {
	TaxRateBP      int64 `json:"taxRateBp"`
	TaxInclusive   bool  `json:"taxInclusive"`
	ServiceRateBP  int64 `json:"serviceRateBp"`
	ServiceTaxable bool  `json:"serviceTaxable"`
}

// Line is one order line; UnitPrice is the Varian price plus its Tambahan.
type Line struct {
	UnitPrice      int64     `json:"unitPrice"`
	Qty            int64     `json:"qty"`
	Taxable        bool      `json:"taxable"`
	ServiceApplies bool      `json:"serviceApplies"`
	Discount       *Discount `json:"discount,omitempty"`
}

// Order is the input to Price.
type Order struct {
	Settings      Settings  `json:"settings"`
	Lines         []Line    `json:"lines"`
	OrderDiscount *Discount `json:"orderDiscount,omitempty"`
}

// LineResult splits a line's money for receipts and reports.
type LineResult struct {
	Gross         int64 `json:"gross"`
	Discount      int64 `json:"discount"`
	OrderDiscount int64 `json:"orderDiscount"`
	Net           int64 `json:"net"`
}

// Result is the priced order; Total is what the customer owes before cash rounding.
type Result struct {
	Lines         []LineResult `json:"lines"`
	Gross         int64        `json:"gross"`
	DiscountTotal int64        `json:"discountTotal"`
	Subtotal      int64        `json:"subtotal"`
	Service       int64        `json:"service"`
	Tax           int64        `json:"tax"`
	Total         int64        `json:"total"`
}

// MulDivRound returns round_half_up(a*b/c) for a, b ≥ 0 and c > 0 without overflow.
func MulDivRound(a, b, c int64) int64 {
	n := new(big.Int).Mul(big.NewInt(a), big.NewInt(b))
	n.Mul(n, big.NewInt(2)).Add(n, big.NewInt(c))
	return n.Quo(n, big.NewInt(2*c)).Int64()
}

func mulDivFloor(a, b, c int64) int64 {
	n := new(big.Int).Mul(big.NewInt(a), big.NewInt(b))
	return n.Quo(n, big.NewInt(c)).Int64()
}

func discountOf(base int64, d *Discount) int64 {
	if d == nil || base <= 0 || d.Value <= 0 {
		return 0
	}
	v := d.Value
	if d.Kind == DiscountPercent {
		v = MulDivRound(base, d.Value, 10000)
	}
	return min(v, base)
}

// Price applies line discounts, spreads the order discount by line net (remainder to the largest line), then service and tax once per order.
func Price(o Order) Result {
	res := Result{Lines: make([]LineResult, len(o.Lines))}
	var sumNet int64
	for i, l := range o.Lines {
		gross := l.UnitPrice * l.Qty
		d := discountOf(gross, l.Discount)
		res.Lines[i] = LineResult{Gross: gross, Discount: d, Net: gross - d}
		sumNet += gross - d
		res.Gross += gross
	}
	if od := discountOf(sumNet, o.OrderDiscount); od > 0 {
		var given int64
		largest := 0
		for i := range res.Lines {
			share := mulDivFloor(od, res.Lines[i].Net, sumNet)
			res.Lines[i].OrderDiscount = share
			given += share
			if res.Lines[i].Net > res.Lines[largest].Net {
				largest = i
			}
		}
		res.Lines[largest].OrderDiscount += od - given
		for i := range res.Lines {
			res.Lines[i].Net -= res.Lines[i].OrderDiscount
		}
	}
	var serviceBase, taxBase int64
	for i, l := range o.Lines {
		net := res.Lines[i].Net
		res.Subtotal += net
		if l.ServiceApplies {
			serviceBase += net
		}
		if l.Taxable {
			taxBase += net
		}
	}
	s := o.Settings
	res.Service = MulDivRound(serviceBase, s.ServiceRateBP, 10000)
	if s.ServiceTaxable {
		taxBase += res.Service
	}
	if s.TaxInclusive {
		if s.TaxRateBP > 0 {
			res.Tax = taxBase - MulDivRound(taxBase, 10000, 10000+s.TaxRateBP)
		}
		res.Total = res.Subtotal + res.Service
	} else {
		res.Tax = MulDivRound(taxBase, s.TaxRateBP, 10000)
		res.Total = res.Subtotal + res.Service + res.Tax
	}
	res.DiscountTotal = res.Gross - res.Subtotal
	return res
}

// CashRound rounds an amount due paid in cash (docs/ORDERS.md step 7); it never rounds a positive amount down to zero.
func CashRound(due, unit int64, mode string) int64 {
	if unit <= 0 || mode == "none" || due <= 0 {
		return due
	}
	r := MulDivRound(due, 1, unit) * unit
	if mode == "down" {
		r = due / unit * unit
	}
	if r == 0 {
		return due
	}
	return r
}
