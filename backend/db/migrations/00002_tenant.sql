-- +goose Up
-- +goose StatementBegin
do $$
begin
  if not exists (select 1 from pg_roles where rolname = 'tapumipos_merchant') then
    create role tapumipos_merchant nologin;
  end if;
  -- the API drops to this role in merchant transactions so RLS applies even though it owns the tables
  execute format('grant tapumipos_merchant to %I', current_user);
end
$$;
-- +goose StatementEnd
grant usage on schema public to tapumipos_merchant;

create function app_merchant_id() returns uuid
  language sql stable
  as $$ select nullif(current_setting('app.merchant_id', true), '')::uuid $$;

create table merchants (
  id uuid primary key,
  name text not null check (length(name) between 1 and 100),
  tapumi_merchant_id uuid,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table outlets (
  id uuid primary key,
  merchant_id uuid not null references merchants(id),
  name text not null check (length(name) between 1 and 100),
  address text not null default '',
  -- edition decides the register flow; see docs/MARKET_RESEARCH.md §5
  edition text not null default 'counter' check (edition in ('counter', 'table', 'bakery')),
  timezone text not null default 'Asia/Jakarta',
  business_day_starts_at time not null default '04:00',
  tax_rate_bp int not null default 0 check (tax_rate_bp between 0 and 10000),
  tax_label text not null default 'PBJT',
  tax_inclusive boolean not null default false,
  service_rate_bp int not null default 0 check (service_rate_bp between 0 and 10000),
  service_taxable boolean not null default true,
  cash_rounding_unit int not null default 0 check (cash_rounding_unit >= 0),
  cash_rounding_mode text not null default 'none' check (cash_rounding_mode in ('none', 'nearest', 'down', 'up')),
  manual_discount_limit_bp int not null default 0 check (manual_discount_limit_bp between 0 and 10000),
  receipt_header text not null default '',
  receipt_footer text not null default '',
  tax_number text not null default '',
  tapumi_outlet_id uuid,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create index outlets_merchant_id_idx on outlets (merchant_id);

alter table merchants enable row level security;
create policy merchants_tenant on merchants using (id = app_merchant_id());
alter table outlets enable row level security;
create policy outlets_tenant on outlets using (merchant_id = app_merchant_id()) with check (merchant_id = app_merchant_id());
grant select, update on merchants to tapumipos_merchant;
grant select, insert, update on outlets to tapumipos_merchant;

-- +goose Down
drop table outlets;
drop table merchants;
drop function app_merchant_id();
revoke usage on schema public from tapumipos_merchant;
