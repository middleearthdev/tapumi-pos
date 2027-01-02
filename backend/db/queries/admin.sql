-- name: UpsertPlatformAdmin :one
INSERT INTO platform_admins (id, email, name) VALUES (@id, @email, @name)
ON CONFLICT (email) DO UPDATE SET name = EXCLUDED.name, active = true, updated_at = now()
RETURNING *;

-- name: InsertPlatformAdmin :execrows
INSERT INTO platform_admins (id, email, name) VALUES (@id, @email, @name) ON CONFLICT (email) DO NOTHING;

-- name: ListPlatformAdmins :many
SELECT * FROM platform_admins ORDER BY active DESC, name, id;

-- name: LockPlatformAdmin :one
SELECT * FROM platform_admins WHERE id = @id FOR UPDATE;

-- name: SetPlatformAdminActive :exec
UPDATE platform_admins SET active = @active, updated_at = now() WHERE id = @id;

-- name: GetActiveAdminByEmail :one
SELECT * FROM platform_admins WHERE email = @email AND active;

-- name: BindAdminGoogle :execrows
UPDATE platform_admins SET google_sub = @google_sub, updated_at = now()
WHERE id = @id AND (google_sub IS NULL OR google_sub = @google_sub);

-- name: CreateAdminSession :exec
INSERT INTO admin_sessions (id, token_hash, admin_id, auth_method, expires_at)
VALUES (@id, @token_hash, @admin_id, @auth_method, @expires_at);

-- name: GetAdminSessionByTokenHash :one
SELECT s.id, s.admin_id, s.expires_at, s.revoked_at, a.name, a.email, a.active
FROM admin_sessions s JOIN platform_admins a ON a.id = s.admin_id
WHERE s.token_hash = @token_hash;

-- name: RevokeAdminSession :exec
UPDATE admin_sessions SET revoked_at = sqlc.arg(revoked_at)::timestamptz WHERE id = sqlc.arg(id)::uuid AND revoked_at IS NULL;

-- name: RevokeAdminSessions :exec
UPDATE admin_sessions SET revoked_at = sqlc.arg(revoked_at)::timestamptz
WHERE admin_id = sqlc.arg(admin_id)::uuid AND revoked_at IS NULL;

-- name: InsertAdminAudit :exec
INSERT INTO admin_audit_log (id, admin_id, action, merchant_id, target_admin_id, detail, reason, created_at)
VALUES (@id, @admin_id, @action, @merchant_id, @target_admin_id, @detail, @reason, @created_at);

-- name: ListAdminAudit :many
SELECT l.id, l.action, l.detail, l.reason, l.created_at, l.merchant_id, m.name AS merchant_name, a.name AS admin_name, t.name AS target_admin_name
FROM admin_audit_log l
LEFT JOIN merchants m ON m.id = l.merchant_id
LEFT JOIN platform_admins a ON a.id = l.admin_id
LEFT JOIN platform_admins t ON t.id = l.target_admin_id
WHERE (sqlc.narg(before)::uuid IS NULL
    OR (l.created_at, l.id) < (SELECT c.created_at, c.id FROM admin_audit_log c WHERE c.id = sqlc.narg(before)::uuid))
  AND (sqlc.narg(merchant_id)::uuid IS NULL OR l.merchant_id = sqlc.narg(merchant_id)::uuid)
  AND (sqlc.narg(admin_id)::uuid IS NULL OR l.admin_id = sqlc.narg(admin_id)::uuid)
  AND (sqlc.narg(kind)::text IS NULL OR split_part(l.action, '.', 1) = sqlc.narg(kind)::text)
ORDER BY l.created_at DESC, l.id DESC
LIMIT @lim;

-- name: AdminListMerchants :many
SELECT m.id, m.name, m.disabled_at, m.created_at,
  coalesce(o.name, '')::text AS owner_name, coalesce(o.email, '')::text AS owner_email,
  (SELECT count(*) FROM outlets t WHERE t.merchant_id = m.id)::int AS outlets,
  (SELECT count(*) FROM devices d WHERE d.merchant_id = m.id AND d.revoked_at IS NULL)::int AS devices,
  (SELECT count(*) FROM devices d WHERE d.merchant_id = m.id
    AND ((d.revoked_at IS NULL AND coalesce(d.last_sync_at, d.created_at) < @stale_before::timestamptz)
      OR EXISTS (SELECT 1 FROM push_rejections p WHERE p.device_id = d.id)))::int AS device_issues
FROM merchants m
LEFT JOIN LATERAL (
  SELECT s.name, s.email FROM staff s WHERE s.merchant_id = m.id AND s.role = 'owner' ORDER BY s.created_at, s.id LIMIT 1
) o ON true
ORDER BY m.disabled_at IS NOT NULL, m.name, m.id;

-- name: LockMerchant :one
SELECT * FROM merchants WHERE id = @id FOR UPDATE;

-- name: InsertMerchant :exec
INSERT INTO merchants (id, name, owner_phone_enc, owner_phone_hash) VALUES (@id, @name, @owner_phone_enc, @owner_phone_hash);

-- name: SetOwnerPhone :exec
UPDATE merchants SET owner_phone_enc = @owner_phone_enc, owner_phone_hash = @owner_phone_hash, updated_at = now() WHERE id = @id;

-- name: AdminUpdateMerchant :exec
UPDATE merchants SET name = @name, disabled_at = @disabled_at, updated_at = now() WHERE id = @id;

-- name: AdminInsertOutlet :exec
INSERT INTO outlets (id, merchant_id, name, edition, timezone) VALUES (@id, @merchant_id, @name, 'counter', @timezone);

-- name: AdminListOutlets :many
SELECT o.id, o.name, o.edition, o.timezone, o.created_at, o.merchant_id, m.name AS merchant_name,
  (m.disabled_at IS NULL)::boolean AS merchant_active,
  EXISTS (SELECT 1 FROM staff s WHERE s.merchant_id = m.id AND s.role = 'owner' AND s.google_sub IS NOT NULL) AS owner_signed_in,
  EXISTS (SELECT 1 FROM items i WHERE i.outlet_id = o.id AND i.deleted_at IS NULL) AS menu_filled,
  EXISTS (SELECT 1 FROM devices d WHERE d.outlet_id = o.id AND d.revoked_at IS NULL) AS device_paired,
  EXISTS (SELECT 1 FROM staff_outlets so JOIN staff s ON s.id = so.staff_id
    WHERE so.outlet_id = o.id AND s.active AND s.pin_hash IS NOT NULL) AS pin_ready,
  (SELECT max(ds.business_date) FROM daily_sales ds WHERE ds.outlet_id = o.id AND ds.orders > 0)::date AS last_sale_date
FROM outlets o JOIN merchants m ON m.id = o.merchant_id
WHERE (sqlc.narg(merchant_id)::uuid IS NULL OR o.merchant_id = sqlc.narg(merchant_id)::uuid)
ORDER BY m.name, o.name, o.id;

-- name: WorkerHealthy :one
SELECT (EXISTS (SELECT 1 FROM river_job WHERE kind = 'system.heartbeat' AND state = 'completed' AND finalized_at > sqlc.arg(heartbeat_after)::timestamptz)
  AND NOT EXISTS (SELECT 1 FROM river_job WHERE state = 'available' AND scheduled_at < sqlc.arg(waiting_before)::timestamptz))::boolean;

-- name: AssignOwnersToOutlet :exec
INSERT INTO staff_outlets (merchant_id, staff_id, outlet_id)
SELECT s.merchant_id, s.id, @outlet_id FROM staff s WHERE s.merchant_id = @merchant_id AND s.role = 'owner';

-- name: GetMerchantOwner :one
SELECT id, name, email, google_sub FROM staff WHERE merchant_id = @merchant_id AND role = 'owner'
ORDER BY created_at, id LIMIT 1;

-- name: LockOwnerEmails :exec
SELECT pg_advisory_xact_lock(hashtextextended('owner-email', 0));

-- name: OwnerEmailTaken :one
SELECT EXISTS (SELECT 1 FROM staff WHERE email = @email AND role = 'owner' AND merchant_id <> @merchant_id);

-- name: AdminUpdateOwner :exec
UPDATE staff SET name = @name, email = @email,
  google_sub = CASE WHEN email = @email THEN google_sub END
WHERE id = @id AND role = 'owner';

-- name: RevokeOwnerSessions :exec
UPDATE owner_sessions SET revoked_at = sqlc.arg(revoked_at)::timestamptz
WHERE staff_id = sqlc.arg(staff_id)::uuid AND revoked_at IS NULL;

-- name: AdminListDevices :many
SELECT d.id, d.outlet_id, d.name, d.device_code, d.app_version, d.last_seen_at, d.last_sync_at, d.revoked_at,
  o.name AS outlet_name, d.merchant_id, m.name AS merchant_name,
  (d.revoked_at IS NULL AND coalesce(d.last_sync_at, d.created_at) < @stale_before::timestamptz)::boolean AS stale,
  (SELECT count(*) FROM push_rejections p WHERE p.device_id = d.id)::int AS rejected
FROM devices d
JOIN outlets o ON o.id = d.outlet_id
JOIN merchants m ON m.id = d.merchant_id
WHERE (sqlc.narg(merchant_id)::uuid IS NULL OR d.merchant_id = sqlc.narg(merchant_id)::uuid)
ORDER BY m.name, o.name, d.device_code;
