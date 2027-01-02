-- +goose Up
-- how items are laid out on the customer receipt (docs/PRINTING.md)
alter table outlets
  add column receipt_item_layout text not null default 'compact' check (receipt_item_layout in ('compact', 'detailed', 'itemized'));

-- +goose Down
alter table outlets drop column receipt_item_layout;
