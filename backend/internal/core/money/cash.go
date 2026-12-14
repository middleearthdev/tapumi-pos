package money

// Drawer is the cash flow of one shift; CashSales is cash applied to orders (tendered minus change).
type Drawer struct {
	OpeningCash int64 `json:"openingCash"`
	CashSales   int64 `json:"cashSales"`
	CashRefunds int64 `json:"cashRefunds"`
	CashIn      int64 `json:"cashIn"`
	CashOut     int64 `json:"cashOut"`
}

// ExpectedCash is docs/PAYMENTS.md → Close shift step 2.
func ExpectedCash(d Drawer) int64 {
	return d.OpeningCash + d.CashSales - d.CashRefunds + d.CashIn - d.CashOut
}
