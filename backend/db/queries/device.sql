-- name: UpsertDevice :exec
INSERT INTO devices (id, merchant_id, outlet_id, name, device_code, token_hash)
VALUES (@id, @merchant_id, @outlet_id, @name, @device_code, @token_hash)
ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, token_hash = EXCLUDED.token_hash, revoked_at = NULL, updated_at = now();

-- name: GetDeviceByTokenHash :one
SELECT * FROM devices WHERE token_hash = @token_hash;

-- name: TouchDevice :exec
UPDATE devices SET last_seen_at = sqlc.arg(seen_at)::timestamptz,
  app_version = COALESCE(sqlc.narg(app_version)::text, app_version)
WHERE id = sqlc.arg(id)::uuid;
