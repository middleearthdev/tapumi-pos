package tenantctx

import (
	"context"
	"testing"

	"github.com/google/uuid"
)

func TestMerchantID(t *testing.T) {
	if _, ok := MerchantID(context.Background()); ok {
		t.Fatal("empty context must not have a merchant")
	}
	if _, ok := MerchantID(WithMerchant(context.Background(), uuid.Nil)); ok {
		t.Fatal("nil merchant must not count as selected")
	}
	id := uuid.New()
	got, ok := MerchantID(WithMerchant(context.Background(), id))
	if !ok || got != id {
		t.Fatalf("MerchantID = %v, %v; want %v", got, ok, id)
	}
}
