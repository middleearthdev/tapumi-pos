-- +goose Up
-- menu edits wait here until the owner publishes; categories, items and modifier_groups hold what devices pull (docs/PRODUCT.md → Draf menu)
create table outlet_menus (
  outlet_id uuid primary key references outlets(id),
  merchant_id uuid not null references merchants(id),
  -- null = nothing to publish
  draft jsonb,
  published_at timestamptz,
  updated_at timestamptz not null default now()
);

-- menu photos read in the background into the draft
create table menu_imports (
  id uuid primary key,
  merchant_id uuid not null references merchants(id),
  outlet_id uuid not null references outlets(id),
  status text not null default 'pending' check (status in ('pending', 'processing', 'succeeded', 'failed')),
  error text not null default '',
  item_count int not null default 0,
  dropped_count int not null default 0,
  skipped_count int not null default 0,
  -- usage of every model call, failed ones included, because each call is billed
  model text not null default '',
  input_tokens bigint not null default 0,
  output_tokens bigint not null default 0,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create index menu_imports_outlet_idx on menu_imports (outlet_id, created_at);

-- lives only until the worker has read it
create table menu_import_photos (
  import_id uuid not null references menu_imports(id),
  position int not null,
  merchant_id uuid not null references merchants(id),
  data bytea not null check (octet_length(data) between 1 and 2097152),
  primary key (import_id, position)
);

-- +goose StatementBegin
do $$
declare t text;
begin
  foreach t in array array['outlet_menus', 'menu_imports', 'menu_import_photos'] loop
    execute format('alter table %I enable row level security', t);
    execute format('create policy %I on %I using (merchant_id = app_merchant_id()) with check (merchant_id = app_merchant_id())', t || '_tenant', t);
  end loop;
end
$$;
-- +goose StatementEnd
grant select, insert, update on outlet_menus to tapumipos_merchant;
grant select, update on menu_imports to tapumipos_merchant;

-- +goose Down
drop table menu_import_photos;
drop table menu_imports;
drop table outlet_menus;
