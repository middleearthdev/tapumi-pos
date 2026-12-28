-- +goose Up
-- contact only, never a sign-in (docs/ADMIN.md)
alter table merchants add column owner_phone text not null default '' check (owner_phone = '' or owner_phone ~ '^\+[1-9][0-9]{7,14}$');

-- the log cannot be erased, so it names admins by reference and never holds owner names or emails
alter table admin_audit_log
  add column reason text not null default '',
  add column target_admin_id uuid references platform_admins(id);
alter table admin_audit_log disable trigger admin_audit_log_append_only;
update admin_audit_log l set
  target_admin_id = (select a.id from platform_admins a where l.action like 'admin.%' and right(l.detail, length(a.email) + 2) = '(' || a.email || ')'),
  detail = case
    when l.action = 'merchant.created' then regexp_replace(l.detail, ', owner [^,]*$', '')
    when l.action = 'owner.updated' then 'Data owner'
    when l.action like 'admin.%' then ''
    else l.detail end;
alter table admin_audit_log enable trigger admin_audit_log_append_only;
create index admin_audit_log_merchant_idx on admin_audit_log (merchant_id, created_at desc);

-- +goose Down
drop index admin_audit_log_merchant_idx;
alter table admin_audit_log drop column target_admin_id, drop column reason;
alter table merchants drop column owner_phone;
