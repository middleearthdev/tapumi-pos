-- +goose Up
-- one global sequence is monotonic per merchant as well; devices pull rows with change_seq above their cursor (docs/OFFLINE_SYNC.md)
create sequence change_seq;
grant usage on sequence change_seq to tapumipos_merchant;

-- the per-merchant lock makes change_seq order equal commit order, so a pull never skips a row committed late
-- +goose StatementBegin
create function bump_change_seq() returns trigger
  language plpgsql
  as $$
begin
  perform pg_advisory_xact_lock(hashtextextended(new.merchant_id::text, 0));
  new.change_seq := nextval('change_seq');
  new.updated_at := now();
  return new;
end
$$;
-- +goose StatementEnd

alter table outlets add column change_seq bigint not null default nextval('change_seq');
create trigger outlets_change_seq before insert or update on outlets for each row execute function bump_change_seq();

create table categories (
  id uuid primary key,
  merchant_id uuid not null references merchants(id),
  outlet_id uuid not null references outlets(id),
  name text not null check (length(name) between 1 and 50),
  position int not null default 0,
  change_seq bigint not null default nextval('change_seq'),
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create index categories_outlet_seq_idx on categories (outlet_id, change_seq);

create table items (
  id uuid primary key,
  merchant_id uuid not null references merchants(id),
  outlet_id uuid not null references outlets(id),
  category_id uuid references categories(id),
  name text not null check (length(name) between 1 and 80),
  description text not null default '' check (length(description) <= 300),
  sku text not null default '' check (length(sku) <= 40),
  barcode text not null default '' check (length(barcode) <= 40),
  taxable boolean not null default true,
  service_applies boolean not null default true,
  position int not null default 0,
  -- "Tidak tersedia" when false
  available boolean not null default true,
  change_seq bigint not null default nextval('change_seq'),
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create index items_outlet_seq_idx on items (outlet_id, change_seq);

-- children are rewritten with their item, which bumps the item's change_seq
create table variants (
  id uuid primary key,
  merchant_id uuid not null references merchants(id),
  item_id uuid not null references items(id),
  name text not null default '' check (length(name) <= 40),
  price bigint not null check (price >= 0),
  position int not null default 0
);
create index variants_item_idx on variants (item_id);

create table modifier_groups (
  id uuid primary key,
  merchant_id uuid not null references merchants(id),
  outlet_id uuid not null references outlets(id),
  name text not null check (length(name) between 1 and 50),
  min_select int not null default 0 check (min_select >= 0),
  max_select int not null default 1,
  position int not null default 0,
  change_seq bigint not null default nextval('change_seq'),
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  check (max_select >= 1 and max_select >= min_select)
);
create index modifier_groups_outlet_seq_idx on modifier_groups (outlet_id, change_seq);

create table modifiers (
  id uuid primary key,
  merchant_id uuid not null references merchants(id),
  group_id uuid not null references modifier_groups(id),
  name text not null check (length(name) between 1 and 50),
  price bigint not null default 0 check (price >= 0),
  available boolean not null default true,
  position int not null default 0
);
create index modifiers_group_idx on modifiers (group_id);

create table item_modifier_groups (
  merchant_id uuid not null references merchants(id),
  item_id uuid not null references items(id),
  group_id uuid not null references modifier_groups(id),
  position int not null default 0,
  primary key (item_id, group_id)
);
create index item_modifier_groups_group_idx on item_modifier_groups (group_id);

create trigger categories_change_seq before insert or update on categories for each row execute function bump_change_seq();
create trigger items_change_seq before insert or update on items for each row execute function bump_change_seq();
create trigger modifier_groups_change_seq before insert or update on modifier_groups for each row execute function bump_change_seq();

-- staff PIN (docs/AUTH.md → Staf: PIN); the hash goes to devices of the staff's outlets for offline checks
alter table staff add column pin_hash text;
alter table staff add column activation_code_hash bytea;
alter table staff add column activation_expires_at timestamptz;
alter table staff add column change_seq bigint not null default nextval('change_seq');
create trigger staff_change_seq before insert or update on staff for each row execute function bump_change_seq();

create table staff_outlets (
  merchant_id uuid not null references merchants(id),
  staff_id uuid not null references staff(id),
  outlet_id uuid not null references outlets(id),
  primary key (staff_id, outlet_id)
);
create index staff_outlets_outlet_idx on staff_outlets (outlet_id);

-- +goose StatementBegin
do $$
declare t text;
begin
  foreach t in array array['categories', 'items', 'variants', 'modifier_groups', 'modifiers', 'item_modifier_groups', 'staff_outlets'] loop
    execute format('alter table %I enable row level security', t);
    execute format('create policy %I on %I using (merchant_id = app_merchant_id()) with check (merchant_id = app_merchant_id())', t || '_tenant', t);
  end loop;
end
$$;
-- +goose StatementEnd
grant select, insert, update on categories, items, modifier_groups to tapumipos_merchant;
grant select, insert, update, delete on variants, modifiers, item_modifier_groups, staff_outlets to tapumipos_merchant;

-- +goose Down
drop table staff_outlets;
drop trigger staff_change_seq on staff;
alter table staff drop column change_seq, drop column activation_expires_at, drop column activation_code_hash, drop column pin_hash;
drop table item_modifier_groups;
drop table modifiers;
drop table modifier_groups;
drop table variants;
drop table items;
drop table categories;
drop trigger outlets_change_seq on outlets;
alter table outlets drop column change_seq;
drop function bump_change_seq();
drop sequence change_seq;
