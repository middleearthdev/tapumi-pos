-- name: InsertMenuImport :exec
INSERT INTO menu_imports (id, merchant_id, outlet_id) VALUES (@id, @merchant_id, @outlet_id);

-- name: InsertMenuImportPhoto :exec
INSERT INTO menu_import_photos (import_id, position, merchant_id, data) VALUES (@import_id, @position, @merchant_id, @data);

-- name: GetMenuImport :one
SELECT * FROM menu_imports WHERE id = @id AND outlet_id = @outlet_id;

-- name: ClaimMenuImport :one
UPDATE menu_imports SET status = 'processing', updated_at = now() WHERE id = @id AND status IN ('pending', 'processing') RETURNING *;

-- name: ListMenuImportPhotos :many
SELECT data FROM menu_import_photos WHERE import_id = @import_id ORDER BY position;

-- name: AddMenuImportUsage :exec
UPDATE menu_imports SET model = @model, input_tokens = input_tokens + @input_tokens, output_tokens = output_tokens + @output_tokens, updated_at = now()
WHERE id = @id;

-- name: FinishMenuImport :exec
UPDATE menu_imports SET status = @status, error = @error, item_count = @item_count, dropped_count = @dropped_count, skipped_count = @skipped_count, updated_at = now()
WHERE id = @id;

-- name: DeleteMenuImportPhotos :exec
DELETE FROM menu_import_photos WHERE import_id = @import_id;
