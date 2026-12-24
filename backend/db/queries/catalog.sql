-- name: ListCategories :many
SELECT * FROM categories WHERE outlet_id = @outlet_id AND deleted_at IS NULL ORDER BY position, name, id;

-- name: InsertCategory :one
INSERT INTO categories (id, merchant_id, outlet_id, name, position)
VALUES (@id, app_merchant_id(), @outlet_id, @name, @position)
RETURNING *;

-- name: UpdateCategory :one
UPDATE categories SET name = @name, position = @position
WHERE id = @id AND outlet_id = @outlet_id AND deleted_at IS NULL
RETURNING *;

-- name: DeleteCategory :execrows
UPDATE categories SET deleted_at = now() WHERE id = @id AND outlet_id = @outlet_id AND deleted_at IS NULL;

-- name: UncategorizeItems :exec
UPDATE items SET category_id = NULL WHERE category_id = @category_id AND deleted_at IS NULL;

-- name: CategoryInOutlet :one
SELECT EXISTS (SELECT 1 FROM categories WHERE id = @id AND outlet_id = @outlet_id AND deleted_at IS NULL);

-- name: ListItems :many
SELECT * FROM items WHERE outlet_id = @outlet_id AND deleted_at IS NULL ORDER BY position, name, id;

-- name: GetItem :one
SELECT * FROM items WHERE id = @id AND outlet_id = @outlet_id AND deleted_at IS NULL;

-- name: InsertItem :one
INSERT INTO items (id, merchant_id, outlet_id, category_id, name, description, sku, barcode, taxable, service_applies, position)
VALUES (@id, app_merchant_id(), @outlet_id, sqlc.narg(category_id), @name, @description, @sku, @barcode, @taxable, @service_applies, @position)
RETURNING *;

-- name: UpdateItem :one
UPDATE items SET category_id = sqlc.narg(category_id), name = @name, description = @description, sku = @sku, barcode = @barcode,
  taxable = @taxable, service_applies = @service_applies, position = @position
WHERE id = @id AND outlet_id = @outlet_id AND deleted_at IS NULL
RETURNING *;

-- name: SetItemAvailable :one
UPDATE items SET available = @available WHERE id = @id AND outlet_id = @outlet_id AND deleted_at IS NULL RETURNING *;

-- name: DeleteItem :execrows
UPDATE items SET deleted_at = now() WHERE id = @id AND outlet_id = @outlet_id AND deleted_at IS NULL;

-- name: TouchItems :exec
UPDATE items SET updated_at = now() WHERE id = ANY(@ids::uuid[]);

-- name: ListVariantsForItems :many
SELECT * FROM variants WHERE item_id = ANY(@item_ids::uuid[]) ORDER BY item_id, position, id;

-- name: DeleteVariantsExcept :exec
DELETE FROM variants WHERE item_id = @item_id AND NOT (id = ANY(@keep::uuid[]));

-- name: UpsertVariant :exec
INSERT INTO variants (id, merchant_id, item_id, name, price, position)
VALUES (@id, app_merchant_id(), @item_id, @name, @price, @position)
ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, price = EXCLUDED.price, position = EXCLUDED.position
WHERE variants.item_id = EXCLUDED.item_id;

-- name: ListItemGroupsForItems :many
SELECT * FROM item_modifier_groups WHERE item_id = ANY(@item_ids::uuid[]) ORDER BY item_id, position;

-- name: DeleteItemGroups :exec
DELETE FROM item_modifier_groups WHERE item_id = @item_id;

-- name: InsertItemGroup :exec
INSERT INTO item_modifier_groups (merchant_id, item_id, group_id, position) VALUES (app_merchant_id(), @item_id, @group_id, @position);

-- name: CountGroupsInOutlet :one
SELECT count(*) FROM modifier_groups WHERE id = ANY(@ids::uuid[]) AND outlet_id = @outlet_id AND deleted_at IS NULL;

-- name: ListModifierGroups :many
SELECT * FROM modifier_groups WHERE outlet_id = @outlet_id AND deleted_at IS NULL ORDER BY position, name, id;

-- name: GetModifierGroup :one
SELECT * FROM modifier_groups WHERE id = @id AND outlet_id = @outlet_id AND deleted_at IS NULL;

-- name: InsertModifierGroup :one
INSERT INTO modifier_groups (id, merchant_id, outlet_id, name, min_select, max_select, position)
VALUES (@id, app_merchant_id(), @outlet_id, @name, @min_select, @max_select, @position)
RETURNING *;

-- name: UpdateModifierGroup :one
UPDATE modifier_groups SET name = @name, min_select = @min_select, max_select = @max_select, position = @position
WHERE id = @id AND outlet_id = @outlet_id AND deleted_at IS NULL
RETURNING *;

-- name: DeleteModifierGroup :execrows
UPDATE modifier_groups SET deleted_at = now() WHERE id = @id AND outlet_id = @outlet_id AND deleted_at IS NULL;

-- name: ItemsUsingGroup :many
SELECT item_id FROM item_modifier_groups WHERE group_id = @group_id;

-- name: UnlinkGroup :exec
DELETE FROM item_modifier_groups WHERE group_id = @group_id;

-- name: ListModifiersForGroups :many
SELECT * FROM modifiers WHERE group_id = ANY(@group_ids::uuid[]) ORDER BY group_id, position, id;

-- name: DeleteModifiersExcept :exec
DELETE FROM modifiers WHERE group_id = @group_id AND NOT (id = ANY(@keep::uuid[]));

-- name: UpsertModifier :exec
INSERT INTO modifiers (id, merchant_id, group_id, name, price, available, position)
VALUES (@id, app_merchant_id(), @group_id, @name, @price, @available, @position)
ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, price = EXCLUDED.price, available = EXCLUDED.available, position = EXCLUDED.position
WHERE modifiers.group_id = EXCLUDED.group_id;

-- name: PullCategories :many
SELECT * FROM categories WHERE outlet_id = @outlet_id AND change_seq > @after ORDER BY change_seq LIMIT @lim;

-- name: PullItems :many
SELECT * FROM items WHERE outlet_id = @outlet_id AND change_seq > @after ORDER BY change_seq LIMIT @lim;

-- name: PullModifierGroups :many
SELECT * FROM modifier_groups WHERE outlet_id = @outlet_id AND change_seq > @after ORDER BY change_seq LIMIT @lim;

-- name: ListDiscountPresets :many
SELECT * FROM discount_presets WHERE outlet_id = @outlet_id AND deleted_at IS NULL ORDER BY position, name, id;

-- name: InsertDiscountPreset :one
INSERT INTO discount_presets (id, merchant_id, outlet_id, name, kind, value, scope, position)
VALUES (@id, app_merchant_id(), @outlet_id, @name, @kind, @value, @scope, @position)
RETURNING *;

-- name: UpdateDiscountPreset :one
UPDATE discount_presets SET name = @name, kind = @kind, value = @value, scope = @scope, position = @position
WHERE id = @id AND outlet_id = @outlet_id AND deleted_at IS NULL
RETURNING *;

-- name: DeleteDiscountPreset :execrows
UPDATE discount_presets SET deleted_at = now() WHERE id = @id AND outlet_id = @outlet_id AND deleted_at IS NULL;

-- name: PullDiscountPresets :many
SELECT * FROM discount_presets WHERE outlet_id = @outlet_id AND change_seq > @after ORDER BY change_seq LIMIT @lim;
