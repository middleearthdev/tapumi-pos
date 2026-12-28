-- name: ListStaff :many
SELECT s.*, COALESCE(array_agg(so.outlet_id ORDER BY so.outlet_id) FILTER (WHERE so.outlet_id IS NOT NULL), '{}')::uuid[] AS outlet_ids
FROM staff s LEFT JOIN staff_outlets so ON so.staff_id = s.id
GROUP BY s.id
ORDER BY (s.role = 'owner') DESC, s.active DESC, s.name, s.id;

-- name: GetStaff :one
SELECT s.*, COALESCE(array_agg(so.outlet_id ORDER BY so.outlet_id) FILTER (WHERE so.outlet_id IS NOT NULL), '{}')::uuid[] AS outlet_ids
FROM staff s LEFT JOIN staff_outlets so ON so.staff_id = s.id
WHERE s.id = @id
GROUP BY s.id;

-- name: InsertStaff :exec
INSERT INTO staff (id, merchant_id, name, role) VALUES (@id, app_merchant_id(), @name, @role);

-- name: UpdateStaff :exec
UPDATE staff SET name = @name, role = @role, active = @active,
  pin_hash = CASE WHEN @active::boolean THEN pin_hash END,
  activation_code_hash = CASE WHEN @active::boolean THEN activation_code_hash END,
  activation_expires_at = CASE WHEN @active::boolean THEN activation_expires_at END
WHERE id = @id;

-- name: TouchStaff :exec
UPDATE staff SET updated_at = now() WHERE id = @id;

-- name: DeleteStaffOutlets :exec
DELETE FROM staff_outlets WHERE staff_id = @staff_id;

-- name: InsertStaffOutlet :exec
INSERT INTO staff_outlets (merchant_id, staff_id, outlet_id) VALUES (app_merchant_id(), @staff_id, @outlet_id);

-- name: CountOutlets :one
SELECT count(*) FROM outlets WHERE id = ANY(@ids::uuid[]);

-- name: SetStaffActivation :exec
UPDATE staff SET pin_hash = NULL, activation_code_hash = @code_hash, activation_expires_at = @expires_at WHERE id = @id AND active;

-- name: GetStaffForActivation :one
SELECT s.id, s.activation_code_hash, s.activation_expires_at FROM staff s
JOIN staff_outlets so ON so.staff_id = s.id AND so.outlet_id = @outlet_id
WHERE s.id = @id AND s.active;

-- name: SetStaffPin :exec
UPDATE staff SET pin_hash = @pin_hash, activation_code_hash = NULL, activation_expires_at = NULL WHERE id = @id;

-- name: PullStaff :many
SELECT s.id, s.name, s.role, s.active, s.pin_hash, s.activation_expires_at, s.change_seq,
  EXISTS (SELECT 1 FROM staff_outlets so WHERE so.staff_id = s.id AND so.outlet_id = @outlet_id) AS in_outlet
FROM staff s WHERE s.change_seq > @after ORDER BY s.change_seq LIMIT @lim;

-- name: ListLatestPinLockouts :many
SELECT DISTINCT ON (l.staff_id) l.staff_id, l.occurred_at, d.name AS device_name
FROM pin_lockouts l JOIN devices d ON d.id = l.device_id
WHERE l.occurred_at > @since
ORDER BY l.staff_id, l.occurred_at DESC;
