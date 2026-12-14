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
