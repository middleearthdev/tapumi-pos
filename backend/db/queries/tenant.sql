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
  pin_per_transaction = COALESCE(sqlc.narg(pin_per_transaction), pin_per_transaction),
  receipt_item_layout = COALESCE(sqlc.narg(receipt_item_layout), receipt_item_layout),
  updated_at = now()
WHERE id = @id
RETURNING *;

-- name: GetOutletIfChanged :many
SELECT * FROM outlets WHERE id = @id AND change_seq > @after;

-- name: GetOutletImage :one
SELECT content_type, hash, data FROM outlet_images WHERE outlet_id = @outlet_id AND kind = @kind;

-- name: UpsertOutletImage :exec
INSERT INTO outlet_images (outlet_id, kind, merchant_id, content_type, hash, data)
VALUES (@outlet_id, @kind, app_merchant_id(), @content_type, @hash, @data)
ON CONFLICT (outlet_id, kind) DO UPDATE SET content_type = EXCLUDED.content_type, hash = EXCLUDED.hash, data = EXCLUDED.data, updated_at = now();

-- name: DeleteOutletImage :exec
DELETE FROM outlet_images WHERE outlet_id = @outlet_id AND kind = @kind;

-- name: SetOutletImageHash :one
UPDATE outlets SET
  qris_image_hash = CASE WHEN @kind::text = 'qris' THEN @hash::text ELSE qris_image_hash END,
  logo_image_hash = CASE WHEN @kind::text = 'logo' THEN @hash::text ELSE logo_image_hash END,
  updated_at = now()
WHERE id = @id
RETURNING *;
