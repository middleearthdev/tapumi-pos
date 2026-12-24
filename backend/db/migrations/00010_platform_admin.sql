-- +goose Up
-- platform admin (docs/ADMIN.md); none of these tables is granted to tapumipos_merchant
alter table merchants add column disabled_at timestamptz;

create table platform_admins (
  id uuid primary key,
  email text not null unique check (email = lower(email)),
  name text not null check (length(name) between 1 and 60),
  google_sub text,
  active boolean not null default true,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table admin_sessions (
  id uuid primary key,
  token_hash bytea not null unique,
  admin_id uuid not null references platform_admins(id),
  auth_method text not null check (auth_method in ('google', 'dev')),
  expires_at timestamptz not null,
  revoked_at timestamptz,
  created_at timestamptz not null default now()
);
create index admin_sessions_admin_id_idx on admin_sessions (admin_id);

create table admin_audit_log (
  id uuid primary key,
  -- null when the change came from cmd/admin on the server
  admin_id uuid references platform_admins(id),
  action text not null,
  merchant_id uuid references merchants(id),
  detail text not null default '',
  created_at timestamptz not null
);
create index admin_audit_log_created_idx on admin_audit_log (created_at desc, id desc);

-- +goose StatementBegin
create function admin_audit_log_append_only() returns trigger
  language plpgsql
  as $$
begin
  raise exception 'admin_audit_log is append-only';
end
$$;
-- +goose StatementEnd
create trigger admin_audit_log_append_only before update or delete on admin_audit_log
  for each row execute function admin_audit_log_append_only();

-- +goose Down
drop table admin_audit_log;
drop function admin_audit_log_append_only();
drop table admin_sessions;
drop table platform_admins;
alter table merchants drop column disabled_at;
