-- name: GetShiftForPush :one
SELECT id, device_id, closed_at FROM shifts WHERE id = @id;

-- name: InsertShift :exec
INSERT INTO shifts (id, merchant_id, outlet_id, device_id, opened_by, opened_at, opening_cash, business_date,
  closed_by, closed_at, counted_cash, expected_cash, difference, close_note, flags, received_at)
VALUES (@id, app_merchant_id(), @outlet_id, @device_id, @opened_by, @opened_at, @opening_cash, @business_date,
  sqlc.narg(closed_by), sqlc.narg(closed_at), sqlc.narg(counted_cash), sqlc.narg(expected_cash), sqlc.narg(difference),
  @close_note, @flags, @received_at);

-- name: UpdateOpenShift :exec
UPDATE shifts SET opened_by = @opened_by, opened_at = @opened_at, opening_cash = @opening_cash,
  business_date = @business_date, closed_by = sqlc.narg(closed_by), closed_at = sqlc.narg(closed_at),
  counted_cash = sqlc.narg(counted_cash), expected_cash = sqlc.narg(expected_cash), difference = sqlc.narg(difference),
  close_note = @close_note, flags = @flags
WHERE id = @id;

-- name: GetOrderForPush :one
SELECT id, device_id, status FROM orders WHERE id = @id;

-- name: InsertOpenOrder :exec
INSERT INTO orders (id, merchant_id, outlet_id, device_id, shift_id, staff_id, status, order_type, customer_name,
  receipt_no, queue_no, business_date, opened_at, closed_at, order_discount_kind, order_discount_value,
  order_discount_approved_by, tax_rate_bp, tax_label, tax_inclusive, service_rate_bp, service_taxable, gross,
  discount_total, subtotal, service, tax, total, rounding_amount, void_reason, voided_by, void_approved_by, flags,
  received_at)
VALUES (@id, app_merchant_id(), @outlet_id, @device_id, @shift_id, @staff_id, 'open', @order_type, @customer_name,
  @receipt_no, sqlc.narg(queue_no), @business_date, @opened_at, sqlc.narg(closed_at), sqlc.narg(order_discount_kind),
  @order_discount_value, sqlc.narg(order_discount_approved_by), @tax_rate_bp, @tax_label, @tax_inclusive,
  @service_rate_bp, @service_taxable, @gross, @discount_total, @subtotal, @service, @tax, @total, @rounding_amount,
  @void_reason, sqlc.narg(voided_by), sqlc.narg(void_approved_by), @flags, @received_at);

-- name: UpdateOpenOrder :exec
UPDATE orders SET shift_id = @shift_id, staff_id = @staff_id, order_type = @order_type, customer_name = @customer_name,
  receipt_no = @receipt_no, queue_no = sqlc.narg(queue_no), business_date = @business_date, opened_at = @opened_at,
  closed_at = sqlc.narg(closed_at), order_discount_kind = sqlc.narg(order_discount_kind),
  order_discount_value = @order_discount_value, order_discount_approved_by = sqlc.narg(order_discount_approved_by),
  tax_rate_bp = @tax_rate_bp, tax_label = @tax_label, tax_inclusive = @tax_inclusive,
  service_rate_bp = @service_rate_bp, service_taxable = @service_taxable, gross = @gross,
  discount_total = @discount_total, subtotal = @subtotal, service = @service, tax = @tax, total = @total,
  rounding_amount = @rounding_amount, void_reason = @void_reason, voided_by = sqlc.narg(voided_by),
  void_approved_by = sqlc.narg(void_approved_by), flags = @flags, received_at = @received_at
WHERE id = @id;

-- name: SetOrderStatus :exec
UPDATE orders SET status = @status WHERE id = @id;

-- name: DeleteOrderLines :exec
DELETE FROM order_lines WHERE order_id = @order_id;

-- name: InsertOrderLine :exec
INSERT INTO order_lines (id, merchant_id, order_id, position, item_id, variant_id, item_name, variant_name,
  category_name, unit_price, quantity, note, taxable, service_applies, discount_kind, discount_value,
  discount_approved_by, gross, line_discount, order_discount, line_net, modifiers)
VALUES (@id, app_merchant_id(), @order_id, @position, @item_id, @variant_id, @item_name, @variant_name,
  @category_name, @unit_price, @quantity, @note, @taxable, @service_applies, sqlc.narg(discount_kind), @discount_value,
  sqlc.narg(discount_approved_by), @gross, @line_discount, @order_discount, @line_net, @modifiers);

-- name: InsertPayment :exec
INSERT INTO payments (id, merchant_id, order_id, shift_id, method_code, amount, tendered, change, reference,
  staff_id, occurred_at)
VALUES (@id, app_merchant_id(), @order_id, @shift_id, @method_code, @amount, @tendered, @change, @reference,
  @staff_id, @occurred_at)
ON CONFLICT (id) DO NOTHING;

-- name: InsertCashMovement :execrows
INSERT INTO cash_movements (id, merchant_id, outlet_id, device_id, shift_id, kind, amount, reason, staff_id,
  approved_by, occurred_at, received_at)
VALUES (@id, app_merchant_id(), @outlet_id, @device_id, @shift_id, @kind, @amount, @reason, @staff_id,
  sqlc.narg(approved_by), @occurred_at, @received_at)
ON CONFLICT (id) DO NOTHING;

-- name: InsertOverride :execrows
INSERT INTO overrides (id, merchant_id, outlet_id, device_id, action, entity_id, requested_by, approver_staff_id,
  reason, occurred_at, received_at)
VALUES (@id, app_merchant_id(), @outlet_id, @device_id, @action, @entity_id, @requested_by, @approver_staff_id,
  @reason, @occurred_at, @received_at)
ON CONFLICT (id) DO NOTHING;

-- name: RollupDailySales :exec
INSERT INTO daily_sales (merchant_id, outlet_id, business_date, orders, voids, gross, discounts, subtotal, service,
  tax, total, rounding, updated_at)
SELECT @merchant_id, @outlet_id, @business_date::date,
  count(*) FILTER (WHERE status = 'paid'), count(*) FILTER (WHERE status = 'voided'),
  coalesce(sum(gross) FILTER (WHERE status = 'paid'), 0)::bigint,
  coalesce(sum(discount_total) FILTER (WHERE status = 'paid'), 0)::bigint,
  coalesce(sum(subtotal) FILTER (WHERE status = 'paid'), 0)::bigint,
  coalesce(sum(service) FILTER (WHERE status = 'paid'), 0)::bigint,
  coalesce(sum(tax) FILTER (WHERE status = 'paid'), 0)::bigint,
  coalesce(sum(total) FILTER (WHERE status = 'paid'), 0)::bigint,
  coalesce(sum(rounding_amount) FILTER (WHERE status = 'paid'), 0)::bigint,
  now()
FROM orders WHERE outlet_id = @outlet_id AND business_date = @business_date::date
ON CONFLICT (outlet_id, business_date) DO UPDATE SET orders = EXCLUDED.orders, voids = EXCLUDED.voids,
  gross = EXCLUDED.gross, discounts = EXCLUDED.discounts, subtotal = EXCLUDED.subtotal, service = EXCLUDED.service,
  tax = EXCLUDED.tax, total = EXCLUDED.total, rounding = EXCLUDED.rounding, updated_at = now();

-- name: DeleteDailyItemSales :exec
DELETE FROM daily_item_sales WHERE outlet_id = @outlet_id AND business_date = @business_date::date;

-- name: RollupDailyItemSales :exec
INSERT INTO daily_item_sales (merchant_id, outlet_id, business_date, item_id, variant_id, item_name, variant_name,
  quantity, gross, net)
SELECT @merchant_id, @outlet_id, @business_date::date, l.item_id, l.variant_id,
  (array_agg(l.item_name ORDER BY o.closed_at DESC))[1], (array_agg(l.variant_name ORDER BY o.closed_at DESC))[1],
  sum(l.quantity)::bigint, sum(l.gross)::bigint, sum(l.line_net)::bigint
FROM order_lines l JOIN orders o ON o.id = l.order_id
WHERE o.outlet_id = @outlet_id AND o.business_date = @business_date::date AND o.status = 'paid'
GROUP BY l.item_id, l.variant_id;

-- name: DeleteDailyPaymentTotals :exec
DELETE FROM daily_payment_totals WHERE outlet_id = @outlet_id AND business_date = @business_date::date;

-- name: RollupDailyPaymentTotals :exec
INSERT INTO daily_payment_totals (merchant_id, outlet_id, business_date, method_code, payments, amount)
SELECT @merchant_id, @outlet_id, @business_date::date, p.method_code, count(*)::int, sum(p.amount)::bigint
FROM payments p JOIN orders o ON o.id = p.order_id
WHERE o.outlet_id = @outlet_id AND o.business_date = @business_date::date AND o.status = 'paid'
GROUP BY p.method_code;

-- name: GetDailySales :one
SELECT * FROM daily_sales WHERE outlet_id = @outlet_id AND business_date = @business_date::date;
