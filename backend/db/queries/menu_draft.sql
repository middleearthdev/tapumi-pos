-- name: LockOutletMenu :exec
SELECT pg_advisory_xact_lock(hashtextextended('menu:' || sqlc.arg(outlet_id)::uuid::text, 0));

-- name: GetOutletMenu :one
SELECT * FROM outlet_menus WHERE outlet_id = @outlet_id;

-- name: SaveMenuDraft :exec
INSERT INTO outlet_menus (outlet_id, merchant_id, draft) VALUES (@outlet_id, app_merchant_id(), sqlc.narg(draft))
ON CONFLICT (outlet_id) DO UPDATE SET draft = EXCLUDED.draft, updated_at = now();

-- name: MarkMenuPublished :exec
INSERT INTO outlet_menus (outlet_id, merchant_id, published_at) VALUES (@outlet_id, app_merchant_id(), now())
ON CONFLICT (outlet_id) DO UPDATE SET draft = NULL, published_at = now(), updated_at = now();
