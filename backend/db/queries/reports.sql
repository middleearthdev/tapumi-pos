-- every report is filtered by RLS to the merchant; a null outlet means all of its outlets

-- name: ReportDays :many
SELECT business_date, sum(orders)::int AS orders, sum(voids)::int AS voids, sum(gross)::bigint AS gross,
  sum(discounts)::bigint AS discounts, sum(subtotal)::bigint AS subtotal, sum(service)::bigint AS service,
  sum(tax)::bigint AS tax, sum(total)::bigint AS total, sum(rounding)::bigint AS rounding,
  sum(refunds)::int AS refunds, sum(refund_amount)::bigint AS refund_amount
FROM daily_sales
WHERE merchant_id = app_merchant_id() AND business_date BETWEEN @from_date::date AND @to_date::date
  AND (sqlc.narg(outlet_id)::uuid IS NULL OR outlet_id = sqlc.narg(outlet_id)::uuid)
GROUP BY business_date ORDER BY business_date;

-- name: ReportItems :many
SELECT item_id, variant_id, (array_agg(item_name ORDER BY business_date DESC))[1]::text AS item_name,
  (array_agg(variant_name ORDER BY business_date DESC))[1]::text AS variant_name,
  (array_agg(category_name ORDER BY business_date DESC))[1]::text AS category_name,
  sum(quantity)::bigint AS quantity, sum(gross)::bigint AS gross, sum(net)::bigint AS net
FROM daily_item_sales
WHERE merchant_id = app_merchant_id() AND business_date BETWEEN @from_date::date AND @to_date::date
  AND (sqlc.narg(outlet_id)::uuid IS NULL OR outlet_id = sqlc.narg(outlet_id)::uuid)
GROUP BY item_id, variant_id ORDER BY sum(net) DESC, 3, 4;

-- name: ReportPayments :many
SELECT method_code, sum(payments)::int AS payments, sum(amount)::bigint AS amount, sum(refunds)::int AS refunds,
  sum(refund_amount)::bigint AS refund_amount
FROM daily_payment_totals
WHERE merchant_id = app_merchant_id() AND business_date BETWEEN @from_date::date AND @to_date::date
  AND (sqlc.narg(outlet_id)::uuid IS NULL OR outlet_id = sqlc.narg(outlet_id)::uuid)
GROUP BY method_code ORDER BY sum(amount) DESC, method_code;

-- name: ReportShifts :many
SELECT s.id, s.business_date, o.name AS outlet_name, d.device_code, coalesce(ob.name, '')::text AS opened_by_name,
  s.opened_at, coalesce(cb.name, '')::text AS closed_by_name, s.closed_at, s.opening_cash, s.expected_cash,
  s.counted_cash, s.difference, s.close_note, coalesce(a.amount, 0)::bigint AS adjustment, coalesce(a.note, '')::text AS adjustment_note
FROM shifts s
LEFT JOIN LATERAL (
  SELECT sum(x.amount) AS amount, string_agg(x.reason || coalesce(' (' || ap.name || ')', ''), '; ' ORDER BY x.occurred_at, x.id) AS note
  FROM shift_adjustments x LEFT JOIN staff ap ON ap.id = x.approved_by WHERE x.shift_id = s.id
) a ON true
JOIN outlets o ON o.id = s.outlet_id
JOIN devices d ON d.id = s.device_id
LEFT JOIN staff ob ON ob.id = s.opened_by
LEFT JOIN staff cb ON cb.id = s.closed_by
WHERE s.merchant_id = app_merchant_id() AND s.business_date BETWEEN @from_date::date AND @to_date::date
  AND (sqlc.narg(outlet_id)::uuid IS NULL OR s.outlet_id = sqlc.narg(outlet_id)::uuid)
ORDER BY s.opened_at DESC;

-- name: ReportVoidedOrders :many
SELECT v.id, v.business_date, coalesce(v.closed_at, v.opened_at)::timestamptz AS occurred_at, o.name AS outlet_name,
  v.receipt_no, v.total, v.void_reason, coalesce(st.name, '')::text AS staff_name, coalesce(ap.name, '')::text AS approved_by_name
FROM orders v
JOIN outlets o ON o.id = v.outlet_id
LEFT JOIN staff st ON st.id = v.voided_by
LEFT JOIN staff ap ON ap.id = v.void_approved_by
WHERE v.merchant_id = app_merchant_id() AND v.status = 'voided'
  AND v.business_date BETWEEN @from_date::date AND @to_date::date
  AND (sqlc.narg(outlet_id)::uuid IS NULL OR v.outlet_id = sqlc.narg(outlet_id)::uuid);

-- name: ReportVoidedItems :many
SELECT v.id, ((v.occurred_at AT TIME ZONE o.timezone) - o.business_day_starts_at::interval)::date AS business_date,
  v.occurred_at, o.name AS outlet_name, v.reason, coalesce(st.name, '')::text AS staff_name,
  coalesce(ap.name, '')::text AS approved_by_name
FROM overrides v
JOIN outlets o ON o.id = v.outlet_id
LEFT JOIN staff st ON st.id = v.requested_by
LEFT JOIN staff ap ON ap.id = v.approver_staff_id
WHERE v.merchant_id = app_merchant_id() AND v.action = 'void_item'
  AND ((v.occurred_at AT TIME ZONE o.timezone) - o.business_day_starts_at::interval)::date
    BETWEEN @from_date::date AND @to_date::date
  AND (sqlc.narg(outlet_id)::uuid IS NULL OR v.outlet_id = sqlc.narg(outlet_id)::uuid);

-- name: ReportRefunds :many
SELECT r.id, r.business_date, r.occurred_at, o.name AS outlet_name, coalesce(sale.receipt_no, '')::text AS receipt_no,
  r.amount, r.method_code, r.reason, coalesce(st.name, '')::text AS staff_name, coalesce(ap.name, '')::text AS approved_by_name
FROM refunds r
JOIN outlets o ON o.id = r.outlet_id
LEFT JOIN orders sale ON sale.id = r.order_id
LEFT JOIN staff st ON st.id = r.staff_id
LEFT JOIN staff ap ON ap.id = r.approved_by
WHERE r.merchant_id = app_merchant_id() AND r.business_date BETWEEN @from_date::date AND @to_date::date
  AND (sqlc.narg(outlet_id)::uuid IS NULL OR r.outlet_id = sqlc.narg(outlet_id)::uuid);

-- name: ReportHours :many
SELECT extract(hour FROM s.closed_at AT TIME ZONE o.timezone)::int AS hour, count(*)::int AS orders,
  sum(s.total + s.rounding_amount)::bigint AS total
FROM orders s JOIN outlets o ON o.id = s.outlet_id
WHERE s.merchant_id = app_merchant_id() AND s.status = 'paid' AND s.closed_at IS NOT NULL
  AND s.business_date BETWEEN @from_date::date AND @to_date::date
  AND (sqlc.narg(outlet_id)::uuid IS NULL OR s.outlet_id = sqlc.narg(outlet_id)::uuid)
GROUP BY 1 ORDER BY 1;

-- name: ReportTax :many
SELECT to_char(d.business_date, 'YYYY-MM')::text AS month, d.outlet_id, o.name AS outlet_name,
  sum(d.tax_base)::bigint AS tax_base, sum(d.tax)::bigint AS tax, sum(d.refund_amount)::bigint AS refund_amount
FROM daily_sales d JOIN outlets o ON o.id = d.outlet_id
WHERE d.merchant_id = app_merchant_id() AND d.business_date BETWEEN @from_date::date AND @to_date::date
  AND (sqlc.narg(outlet_id)::uuid IS NULL OR d.outlet_id = sqlc.narg(outlet_id)::uuid)
GROUP BY 1, d.outlet_id, o.name ORDER BY 1, o.name;

-- name: ReportSyncIssues :many
SELECT d.id, d.name, d.device_code, o.name AS outlet_name, d.last_sync_at,
  (d.revoked_at IS NULL AND coalesce(d.last_sync_at, d.created_at) < @stale_before::timestamptz)::boolean AS stale,
  (SELECT count(*) FROM push_rejections p WHERE p.device_id = d.id)::int AS rejected
FROM devices d JOIN outlets o ON o.id = d.outlet_id
WHERE d.merchant_id = app_merchant_id()
  AND (sqlc.narg(outlet_id)::uuid IS NULL OR d.outlet_id = sqlc.narg(outlet_id)::uuid)
  AND ((d.revoked_at IS NULL AND coalesce(d.last_sync_at, d.created_at) < @stale_before::timestamptz)
    OR EXISTS (SELECT 1 FROM push_rejections p WHERE p.device_id = d.id))
ORDER BY o.name, d.device_code;
