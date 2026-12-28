-- +goose Up
-- discounts the owner allows without a manager PIN (docs/ORDERS.md → Diskon)
create table discount_presets (
  id uuid primary key,
  merchant_id uuid not null references merchants(id),
  outlet_id uuid not null references outlets(id),
  name text not null check (length(name) between 1 and 40),
  kind text not null check (kind in ('percent', 'amount')),
  value bigint not null check (value > 0 and (kind <> 'percent' or value <= 10000)),
  scope text not null check (scope in ('line', 'order')),
  position int not null default 0,
  change_seq bigint not null default nextval('change_seq'),
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create index discount_presets_outlet_seq_idx on discount_presets (outlet_id, change_seq);
create trigger discount_presets_change_seq before insert or update on discount_presets for each row execute function bump_change_seq();

-- the preset's name as sold; empty for a manual discount
alter table orders add column order_discount_name text not null default '';
alter table order_lines add column discount_name text not null default '';

-- corrections of a closed shift's cash count (docs/PAYMENTS.md → Tutup shift); the shift row never changes
create table shift_adjustments (
  id uuid primary key,
  merchant_id uuid not null references merchants(id),
  outlet_id uuid not null references outlets(id),
  device_id uuid not null references devices(id),
  shift_id uuid not null,
  amount bigint not null check (amount <> 0),
  reason text not null check (length(trim(reason)) > 0),
  staff_id uuid not null,
  approved_by uuid not null,
  occurred_at timestamptz not null,
  received_at timestamptz not null
);
create index shift_adjustments_shift_idx on shift_adjustments (shift_id);
-- +goose StatementBegin
create function shift_adjustments_append_only() returns trigger
  language plpgsql
  as $$
begin
  raise exception 'shift adjustments are append-only' using errcode = 'P0001';
end
$$;
-- +goose StatementEnd
create trigger shift_adjustments_final before update or delete on shift_adjustments for each row execute function shift_adjustments_append_only();

-- +goose StatementBegin
do $$
declare t text;
begin
  foreach t in array array['discount_presets', 'shift_adjustments'] loop
    execute format('alter table %I enable row level security', t);
    execute format('create policy %I on %I using (merchant_id = app_merchant_id()) with check (merchant_id = app_merchant_id())', t || '_tenant', t);
  end loop;
end
$$;
-- +goose StatementEnd
grant select, insert, update on discount_presets to tapumipos_merchant;
grant select, insert on shift_adjustments to tapumipos_merchant;

-- +goose Down
drop table shift_adjustments;
drop function shift_adjustments_append_only();
alter table order_lines drop column discount_name;
alter table orders drop column order_discount_name;
drop table discount_presets;
