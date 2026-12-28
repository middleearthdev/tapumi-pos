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
  received_at, order_discount_name)
VALUES (@id, app_merchant_id(), @outlet_id, @device_id, @shift_id, @staff_id, 'open', @order_type, @customer_name,
  @receipt_no, sqlc.narg(queue_no), @business_date, @opened_at, sqlc.narg(closed_at), sqlc.narg(order_discount_kind),
  @order_discount_value, sqlc.narg(order_discount_approved_by), @tax_rate_bp, @tax_label, @tax_inclusive,
  @service_rate_bp, @service_taxable, @gross, @discount_total, @subtotal, @service, @tax, @total, @rounding_amount,
  @void_reason, sqlc.narg(voided_by), sqlc.narg(void_approved_by), @flags, @received_at, @order_discount_name);

-- name: UpdateOpenOrder :exec
UPDATE orders SET shift_id = @shift_id, staff_id = @staff_id, order_type = @order_type, customer_name = @customer_name,
  receipt_no = @receipt_no, queue_no = sqlc.narg(queue_no), business_date = @business_date, opened_at = @opened_at,
  closed_at = sqlc.narg(closed_at), order_discount_kind = sqlc.narg(order_discount_kind),
  order_discount_value = @order_discount_value, order_discount_approved_by = sqlc.narg(order_discount_approved_by),
  tax_rate_bp = @tax_rate_bp, tax_label = @tax_label, tax_inclusive = @tax_inclusive,
  service_rate_bp = @service_rate_bp, service_taxable = @service_taxable, gross = @gross,
  discount_total = @discount_total, subtotal = @subtotal, service = @service, tax = @tax, total = @total,
  rounding_amount = @rounding_amount, void_reason = @void_reason, voided_by = sqlc.narg(voided_by),
  void_approved_by = sqlc.narg(void_approved_by), flags = @flags, received_at = @received_at,
  order_discount_name = @order_discount_name
WHERE id = @id;

-- name: SetOrderStatus :exec
UPDATE orders SET status = @status WHERE id = @id;

-- name: DeleteOrderLines :exec
DELETE FROM order_lines WHERE order_id = @order_id;

-- name: InsertOrderLine :exec
INSERT INTO order_lines (id, merchant_id, order_id, position, item_id, variant_id, item_name, variant_name,
  category_name, unit_price, quantity, note, taxable, service_applies, discount_kind, discount_value,
  discount_approved_by, gross, line_discount, order_discount, line_net, modifiers, discount_name)
VALUES (@id, app_merchant_id(), @order_id, @position, @item_id, @variant_id, @item_name, @variant_name,
  @category_name, @unit_price, @quantity, @note, @taxable, @service_applies, sqlc.narg(discount_kind), @discount_value,
  sqlc.narg(discount_approved_by), @gross, @line_discount, @order_discount, @line_net, @modifiers, @discount_name);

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

-- name: InsertRefund :execrows
INSERT INTO refunds (id, merchant_id, outlet_id, device_id, order_id, shift_id, business_date, method_code, amount,
  reference, reason, staff_id, approved_by, flags, occurred_at, received_at)
VALUES (@id, app_merchant_id(), @outlet_id, @device_id, @order_id, @shift_id, @business_date, @method_code, @amount,
  @reference, @reason, @staff_id, @approved_by, @flags, @occurred_at, @received_at)
ON CONFLICT (id) DO NOTHING;

-- name: InsertRefundLine :exec
INSERT INTO refund_lines (refund_id, merchant_id, order_line_id, quantity, amount)
VALUES (@refund_id, app_merchant_id(), @order_line_id, @quantity, @amount);

-- name: GetOrderForRefund :one
SELECT o.status, (o.total + o.rounding_amount)::bigint AS paid,
  (SELECT coalesce(sum(r.amount), 0) FROM refunds r WHERE r.order_id = o.id)::bigint AS refunded
FROM orders o WHERE o.id = @id AND o.outlet_id = @outlet_id
FOR UPDATE OF o;

-- name: InsertShiftAdjustment :execrows
INSERT INTO shift_adjustments (id, merchant_id, outlet_id, device_id, shift_id, amount, reason, staff_id, approved_by,
  occurred_at, received_at)
VALUES (@id, app_merchant_id(), @outlet_id, @device_id, @shift_id, @amount, @reason, @staff_id, @approved_by,
  @occurred_at, @received_at)
ON CONFLICT (id) DO NOTHING;

-- name: FindPaidOrder :one
SELECT * FROM orders WHERE outlet_id = @outlet_id AND receipt_no = upper(@receipt_no::text) AND status = 'paid';

-- name: ListOrderLines :many
SELECT * FROM order_lines WHERE order_id = @order_id ORDER BY position, id;

-- name: ListOrderPayments :many
SELECT * FROM payments WHERE order_id = @order_id ORDER BY occurred_at, id;

-- name: ListOrderRefunds :many
SELECT * FROM refunds WHERE order_id = @order_id AND outlet_id = @outlet_id ORDER BY occurred_at, id;

-- name: ListOrderRefundLines :many
SELECT l.* FROM refund_lines l JOIN refunds r ON r.id = l.refund_id
WHERE r.order_id = @order_id AND r.outlet_id = @outlet_id ORDER BY l.refund_id, l.order_line_id;

-- name: UpsertPushRejection :exec
INSERT INTO push_rejections (outbox_id, merchant_id, outlet_id, device_id, entity, code, received_at)
VALUES (@outbox_id, app_merchant_id(), @outlet_id, @device_id, @entity, @code, @received_at)
ON CONFLICT (outbox_id) DO UPDATE SET code = EXCLUDED.code, received_at = EXCLUDED.received_at;

-- name: DeletePushRejections :exec
DELETE FROM push_rejections WHERE device_id = @device_id AND outbox_id = ANY(@outbox_ids::uuid[]);

-- name: RollupDailySales :exec
INSERT INTO daily_sales (merchant_id, outlet_id, business_date, orders, voids, gross, discounts, subtotal, service,
  tax, total, rounding, tax_base, refunds, refund_amount, updated_at)
SELECT @merchant_id, @outlet_id, @business_date::date,
  count(*) FILTER (WHERE o.status = 'paid'), count(*) FILTER (WHERE o.status = 'voided'),
  coalesce(sum(o.gross) FILTER (WHERE o.status = 'paid'), 0)::bigint,
  coalesce(sum(o.discount_total) FILTER (WHERE o.status = 'paid'), 0)::bigint,
  coalesce(sum(o.subtotal) FILTER (WHERE o.status = 'paid'), 0)::bigint,
  coalesce(sum(o.service) FILTER (WHERE o.status = 'paid'), 0)::bigint,
  coalesce(sum(o.tax) FILTER (WHERE o.status = 'paid'), 0)::bigint,
  coalesce(sum(o.total) FILTER (WHERE o.status = 'paid'), 0)::bigint,
  coalesce(sum(o.rounding_amount) FILTER (WHERE o.status = 'paid'), 0)::bigint,
  coalesce(sum(coalesce(l.taxable_net, 0) + CASE WHEN o.service_taxable THEN o.service ELSE 0 END
    - CASE WHEN o.tax_inclusive THEN o.tax ELSE 0 END) FILTER (WHERE o.status = 'paid' AND o.tax_rate_bp > 0), 0)::bigint,
  (SELECT count(*) FROM refunds r WHERE r.outlet_id = @outlet_id AND r.business_date = @business_date::date),
  (SELECT coalesce(sum(r.amount), 0) FROM refunds r
    WHERE r.outlet_id = @outlet_id AND r.business_date = @business_date::date)::bigint,
  now()
FROM orders o
LEFT JOIN LATERAL (SELECT sum(ol.line_net) AS taxable_net FROM order_lines ol WHERE ol.order_id = o.id AND ol.taxable) l ON true
WHERE o.outlet_id = @outlet_id AND o.business_date = @business_date::date
ON CONFLICT (outlet_id, business_date) DO UPDATE SET orders = EXCLUDED.orders, voids = EXCLUDED.voids,
  gross = EXCLUDED.gross, discounts = EXCLUDED.discounts, subtotal = EXCLUDED.subtotal, service = EXCLUDED.service,
  tax = EXCLUDED.tax, total = EXCLUDED.total, rounding = EXCLUDED.rounding, tax_base = EXCLUDED.tax_base,
  refunds = EXCLUDED.refunds, refund_amount = EXCLUDED.refund_amount, updated_at = now();

-- name: DeleteDailyItemSales :exec
DELETE FROM daily_item_sales WHERE outlet_id = @outlet_id AND business_date = @business_date::date;

-- name: RollupDailyItemSales :exec
INSERT INTO daily_item_sales (merchant_id, outlet_id, business_date, item_id, variant_id, item_name, variant_name,
  category_name, quantity, gross, net)
SELECT @merchant_id, @outlet_id, @business_date::date, l.item_id, l.variant_id,
  (array_agg(l.item_name ORDER BY o.closed_at DESC))[1], (array_agg(l.variant_name ORDER BY o.closed_at DESC))[1],
  (array_agg(l.category_name ORDER BY o.closed_at DESC))[1],
  sum(l.quantity)::bigint, sum(l.gross)::bigint, sum(l.line_net)::bigint
FROM order_lines l JOIN orders o ON o.id = l.order_id
WHERE o.outlet_id = @outlet_id AND o.business_date = @business_date::date AND o.status = 'paid'
GROUP BY l.item_id, l.variant_id;

-- name: DeleteDailyPaymentTotals :exec
DELETE FROM daily_payment_totals WHERE outlet_id = @outlet_id AND business_date = @business_date::date;

-- name: RollupDailyPaymentTotals :exec
INSERT INTO daily_payment_totals (merchant_id, outlet_id, business_date, method_code, payments, amount, refunds, refund_amount)
SELECT @merchant_id, @outlet_id, @business_date::date, m.method_code,
  sum(m.payments)::int, sum(m.amount)::bigint, sum(m.refunds)::int, sum(m.refund_amount)::bigint
FROM (
  SELECT p.method_code, 1 AS payments, p.amount, 0 AS refunds, 0::bigint AS refund_amount
  FROM payments p JOIN orders o ON o.id = p.order_id
  WHERE o.outlet_id = @outlet_id AND o.business_date = @business_date::date AND o.status = 'paid'
  UNION ALL
  SELECT r.method_code, 0, 0::bigint, 1, r.amount
  FROM refunds r WHERE r.outlet_id = @outlet_id AND r.business_date = @business_date::date
) m
GROUP BY m.method_code;

-- name: GetDailySales :one
SELECT * FROM daily_sales WHERE outlet_id = @outlet_id AND business_date = @business_date::date;

-- name: InsertPinLockout :execrows
INSERT INTO pin_lockouts (id, merchant_id, outlet_id, device_id, staff_id, occurred_at, locked_until, received_at)
VALUES (@id, app_merchant_id(), @outlet_id, @device_id, @staff_id, @occurred_at, @locked_until, @received_at)
ON CONFLICT (id) DO NOTHING;
