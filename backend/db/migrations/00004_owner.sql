-- +goose Up
-- cash rounding per docs/ORDERS.md step 7: Rp100/500/1.000, down or nearest; unit 0 only without rounding
alter table outlets drop constraint outlets_cash_rounding_unit_check;
alter table outlets drop constraint outlets_cash_rounding_mode_check;
alter table outlets add constraint outlets_cash_rounding_check check (
  (cash_rounding_mode = 'none' and cash_rounding_unit = 0)
  or (cash_rounding_mode in ('down', 'nearest') and cash_rounding_unit in (100, 500, 1000)));
alter table outlets add constraint outlets_timezone_check check (timezone in ('Asia/Jakarta', 'Asia/Makassar', 'Asia/Jayapura'));

create table staff (
  id uuid primary key,
  merchant_id uuid not null references merchants(id),
  name text not null check (length(name) between 1 and 60),
  role text not null check (role in ('owner', 'manager', 'cashier')),
  -- owners sign in with Google; email is the lowercased address the platform admin entered
  email text check (email = lower(email)),
  google_sub text,
  active boolean not null default true,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  check (role <> 'owner' or email is not null)
);
create unique index staff_merchant_email_idx on staff (merchant_id, email) where email is not null;
create index staff_email_idx on staff (email) where role = 'owner';

alter table staff enable row level security;
create policy staff_tenant on staff using (merchant_id = app_merchant_id()) with check (merchant_id = app_merchant_id());
grant select, insert, update on staff to tapumipos_merchant;

-- looked up by token before any tenant is known, so no RLS and no grant to the merchant role
create table owner_sessions (
  id uuid primary key,
  token_hash bytea not null unique,
  staff_id uuid not null references staff(id),
  merchant_id uuid not null references merchants(id),
  auth_method text not null check (auth_method in ('google', 'dev')),
  expires_at timestamptz not null,
  revoked_at timestamptz,
  last_seen_at timestamptz,
  created_at timestamptz not null default now()
);
create index owner_sessions_staff_id_idx on owner_sessions (staff_id);

-- +goose Down
drop table owner_sessions;
drop table staff;
alter table outlets drop constraint outlets_timezone_check;
alter table outlets drop constraint outlets_cash_rounding_check;
alter table outlets add constraint outlets_cash_rounding_unit_check check (cash_rounding_unit >= 0);
alter table outlets add constraint outlets_cash_rounding_mode_check check (cash_rounding_mode in ('none', 'nearest', 'down', 'up'));
