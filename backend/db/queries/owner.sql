-- name: UpsertOwner :exec
INSERT INTO staff (id, merchant_id, name, role, email)
VALUES (@id, @merchant_id, @name, 'owner', @email)
ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, email = EXCLUDED.email, updated_at = now();

-- name: ListActiveOwnersByEmail :many
SELECT s.*, m.name AS merchant_name FROM staff s
JOIN merchants m ON m.id = s.merchant_id
WHERE s.email = @email AND s.role = 'owner' AND s.active AND m.disabled_at IS NULL
ORDER BY s.created_at, s.id;

-- name: BindOwnerGoogle :execrows
UPDATE staff SET google_sub = @google_sub, updated_at = now()
WHERE id = @id AND role = 'owner' AND (google_sub IS NULL OR google_sub = @google_sub);

-- name: CreateOwnerSession :exec
INSERT INTO owner_sessions (id, token_hash, staff_id, merchant_id, auth_method, expires_at, last_seen_at)
VALUES (@id, @token_hash, @staff_id, @merchant_id, @auth_method, @expires_at, @last_seen_at);

-- name: GetOwnerSessionByTokenHash :one
SELECT os.id, os.staff_id, os.merchant_id, os.expires_at, os.revoked_at, os.last_seen_at,
  s.name AS owner_name, s.email AS owner_email, s.active AS owner_active, s.role AS owner_role,
  m.name AS merchant_name, m.disabled_at AS merchant_disabled_at
FROM owner_sessions os
JOIN staff s ON s.id = os.staff_id
JOIN merchants m ON m.id = os.merchant_id
WHERE os.token_hash = @token_hash;

-- name: TouchOwnerSession :exec
UPDATE owner_sessions SET last_seen_at = sqlc.arg(seen_at)::timestamptz WHERE id = sqlc.arg(id)::uuid;

-- name: RevokeOwnerSession :exec
UPDATE owner_sessions SET revoked_at = sqlc.arg(revoked_at)::timestamptz WHERE id = sqlc.arg(id)::uuid AND revoked_at IS NULL;
