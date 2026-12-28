-- +goose Up
-- PIN after every sale (docs/AUTH.md → Staf: PIN) and the hashes devices compare before downloading an image
alter table outlets
  add column pin_per_transaction boolean not null default false,
  add column qris_image_hash text not null default '',
  add column logo_image_hash text not null default '';

-- static QRIS and receipt logo; small files, so they live next to the settings (docs/DATA_MODEL.md)
create table outlet_images (
  outlet_id uuid not null references outlets(id),
  kind text not null check (kind in ('qris', 'logo')),
  merchant_id uuid not null references merchants(id),
  content_type text not null check (content_type in ('image/png', 'image/jpeg')),
  hash text not null check (length(hash) = 64),
  data bytea not null check (octet_length(data) between 1 and 1048576),
  updated_at timestamptz not null default now(),
  primary key (outlet_id, kind)
);

-- five wrong PINs on a tablet, reported with the push
create table pin_lockouts (
  id uuid primary key,
  merchant_id uuid not null references merchants(id),
  outlet_id uuid not null references outlets(id),
  device_id uuid not null references devices(id),
  staff_id uuid not null,
  occurred_at timestamptz not null,
  locked_until timestamptz not null,
  received_at timestamptz not null
);
create index pin_lockouts_staff_idx on pin_lockouts (merchant_id, staff_id, occurred_at desc);

-- +goose StatementBegin
do $$
declare t text;
begin
  foreach t in array array['outlet_images', 'pin_lockouts'] loop
    execute format('alter table %I enable row level security', t);
    execute format('create policy %I on %I using (merchant_id = app_merchant_id()) with check (merchant_id = app_merchant_id())', t || '_tenant', t);
  end loop;
end
$$;
-- +goose StatementEnd
grant select, insert, update, delete on outlet_images to tapumipos_merchant;
grant select, insert on pin_lockouts to tapumipos_merchant;

-- +goose Down
drop table pin_lockouts;
drop table outlet_images;
alter table outlets drop column logo_image_hash, drop column qris_image_hash, drop column pin_per_transaction;
