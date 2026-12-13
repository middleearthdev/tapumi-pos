-- +goose Up
create table devices (
  id uuid primary key,
  merchant_id uuid not null references merchants(id),
  outlet_id uuid not null references outlets(id),
  name text not null check (length(name) between 1 and 50),
  -- two characters in every receipt number, unique per outlet (docs/ORDERS.md)
  device_code char(2) not null check (device_code ~ '^[A-Z0-9]{2}$'),
  token_hash bytea not null unique,
  app_version text,
  last_seen_at timestamptz,
  last_sync_at timestamptz,
  revoked_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (outlet_id, device_code)
);
create index devices_merchant_id_idx on devices (merchant_id);

alter table devices enable row level security;
create policy devices_tenant on devices using (merchant_id = app_merchant_id()) with check (merchant_id = app_merchant_id());
grant select, insert, update on devices to tapumipos_merchant;

-- +goose Down
drop table devices;
