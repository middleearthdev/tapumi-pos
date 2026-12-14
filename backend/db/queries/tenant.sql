-- name: UpsertMerchant :exec
INSERT INTO merchants (id, name) VALUES (@id, @name)
ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, updated_at = now();

-- name: UpsertOutlet :exec
INSERT INTO outlets (id, merchant_id, name, edition, timezone, tax_rate_bp, service_rate_bp)
VALUES (@id, @merchant_id, @name, @edition, @timezone, @tax_rate_bp, @service_rate_bp)
ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, edition = EXCLUDED.edition, timezone = EXCLUDED.timezone,
  tax_rate_bp = EXCLUDED.tax_rate_bp, service_rate_bp = EXCLUDED.service_rate_bp, updated_at = now();

-- name: GetOutlet :one
SELECT * FROM outlets WHERE id = @id;

-- name: ListOutlets :many
SELECT * FROM outlets ORDER BY name, id;

-- name: UpdateOutletSettings :one
UPDATE outlets SET
  name = @name, address = @address, timezone = @timezone, business_day_starts_at = @business_day_starts_at,
  tax_rate_bp = @tax_rate_bp, tax_label = @tax_label, tax_inclusive = @tax_inclusive,
  service_rate_bp = @service_rate_bp, service_taxable = @service_taxable,
  cash_rounding_unit = @cash_rounding_unit, cash_rounding_mode = @cash_rounding_mode,
  manual_discount_limit_bp = @manual_discount_limit_bp,
  receipt_header = @receipt_header, receipt_footer = @receipt_footer, tax_number = @tax_number,
  counter_preset = @counter_preset, order_types = @order_types::text[], order_name = @order_name,
  payment_methods = @payment_methods::text[], cash_out_limit = @cash_out_limit, blind_close = @blind_close,
  idle_lock_minutes = @idle_lock_minutes,
  updated_at = now()
WHERE id = @id
RETURNING *;

-- name: GetOutletIfChanged :many
SELECT * FROM outlets WHERE id = @id AND change_seq > @after;
