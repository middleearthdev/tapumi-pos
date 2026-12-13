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

-- name: ListOutletDevices :many
SELECT * FROM devices WHERE outlet_id = @outlet_id ORDER BY revoked_at IS NOT NULL, created_at, id;

-- name: UsedDeviceCodes :many
SELECT device_code::text FROM devices WHERE outlet_id = @outlet_id;

-- name: InsertDevice :one
INSERT INTO devices (id, merchant_id, outlet_id, name, device_code, token_hash)
VALUES (@id, app_merchant_id(), @outlet_id, @name, @device_code, @token_hash)
RETURNING *;

-- name: GetOutletDevice :one
SELECT * FROM devices WHERE id = @id AND outlet_id = @outlet_id;

-- name: RevokeDevice :execrows
UPDATE devices SET revoked_at = sqlc.arg(revoked_at)::timestamptz, updated_at = now()
WHERE id = sqlc.arg(id)::uuid AND outlet_id = sqlc.arg(outlet_id)::uuid AND revoked_at IS NULL;

-- name: MarkDeviceSynced :exec
UPDATE devices SET last_sync_at = sqlc.arg(synced_at)::timestamptz WHERE id = sqlc.arg(id)::uuid;
