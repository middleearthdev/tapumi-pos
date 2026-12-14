-- +goose Up
-- transactions pushed by devices (docs/OFFLINE_SYNC.md → Push); ids come from the device, rows are immutable once final
create table shifts (
  id uuid primary key,
  merchant_id uuid not null references merchants(id),
  outlet_id uuid not null references outlets(id),
  device_id uuid not null references devices(id),
  opened_by uuid not null,
  opened_at timestamptz not null,
  opening_cash bigint not null check (opening_cash >= 0),
  business_date date not null,
  closed_by uuid,
  closed_at timestamptz,
  counted_cash bigint,
  expected_cash bigint,
  difference bigint,
  close_note text not null default '',
  flags text[] not null default '{}',
  received_at timestamptz not null,
  updated_at timestamptz not null default now()
);
create index shifts_outlet_date_idx on shifts (outlet_id, business_date);

-- staff and shift ids are kept without foreign keys: a sale that happened is never refused for a missing reference
create table orders (
  id uuid primary key,
  merchant_id uuid not null references merchants(id),
  outlet_id uuid not null references outlets(id),
  device_id uuid not null references devices(id),
  shift_id uuid not null,
  staff_id uuid not null,
  status text not null check (status in ('open', 'paid', 'voided')),
  order_type text not null,
  customer_name text not null default '',
  receipt_no text not null,
  queue_no int,
  business_date date not null,
  opened_at timestamptz not null,
  closed_at timestamptz,
  order_discount_kind text check (order_discount_kind in ('percent', 'amount')),
  order_discount_value bigint not null default 0,
  order_discount_approved_by uuid,
  tax_rate_bp int not null,
  tax_label text not null default '',
  tax_inclusive boolean not null,
  service_rate_bp int not null,
  service_taxable boolean not null,
  gross bigint not null,
  discount_total bigint not null,
  subtotal bigint not null,
  service bigint not null,
  tax bigint not null,
  total bigint not null,
  rounding_amount bigint not null default 0,
  void_reason text not null default '',
  voided_by uuid,
  void_approved_by uuid,
  flags text[] not null default '{}',
  received_at timestamptz not null,
  updated_at timestamptz not null default now(),
  unique (outlet_id, receipt_no)
);
create index orders_outlet_date_idx on orders (outlet_id, business_date);
create index orders_shift_idx on orders (shift_id);

create table order_lines (
  id uuid primary key,
  merchant_id uuid not null references merchants(id),
  order_id uuid not null references orders(id),
  position int not null,
  item_id uuid not null,
  variant_id uuid not null,
  item_name text not null,
  variant_name text not null default '',
  category_name text not null default '',
  unit_price bigint not null check (unit_price >= 0),
  quantity bigint not null check (quantity >= 1),
  note text not null default '',
  taxable boolean not null,
  service_applies boolean not null,
  discount_kind text check (discount_kind in ('percent', 'amount')),
  discount_value bigint not null default 0,
  discount_approved_by uuid,
  gross bigint not null,
  line_discount bigint not null,
  order_discount bigint not null,
  line_net bigint not null,
  modifiers jsonb not null default '[]'
);
create index order_lines_order_idx on order_lines (order_id);

create table payments (
  id uuid primary key,
  merchant_id uuid not null references merchants(id),
  order_id uuid not null references orders(id),
  shift_id uuid not null,
  method_code text not null,
  amount bigint not null check (amount >= 0),
  tendered bigint not null check (tendered >= 0),
  change bigint not null check (change >= 0),
  reference text not null default '',
  staff_id uuid not null,
  occurred_at timestamptz not null
);
create index payments_order_idx on payments (order_id);
create index payments_shift_idx on payments (shift_id);

create table cash_movements (
  id uuid primary key,
  merchant_id uuid not null references merchants(id),
  outlet_id uuid not null references outlets(id),
  device_id uuid not null references devices(id),
  shift_id uuid not null,
  kind text not null check (kind in ('in', 'out', 'no_sale')),
  amount bigint not null check (amount >= 0),
  reason text not null default '',
  staff_id uuid not null,
  approved_by uuid,
  occurred_at timestamptz not null,
  received_at timestamptz not null
);
create index cash_movements_shift_idx on cash_movements (shift_id);

create table overrides (
  id uuid primary key,
  merchant_id uuid not null references merchants(id),
  outlet_id uuid not null references outlets(id),
  device_id uuid not null references devices(id),
  action text not null,
  entity_id uuid not null,
  requested_by uuid not null,
  approver_staff_id uuid not null,
  reason text not null default '',
  occurred_at timestamptz not null,
  received_at timestamptz not null
);
create index overrides_entity_idx on overrides (entity_id);

-- the push writes every order as open first, then lines and payments, then its final status (internal/sync/push.go)
-- +goose StatementBegin
create function orders_final_guard() returns trigger
  language plpgsql
  as $$
begin
  if old.status <> 'open' then
    raise exception 'order % is final', old.id using errcode = 'P0001';
  end if;
  new.updated_at := now();
  return new;
end
$$;

create function order_children_guard() returns trigger
  language plpgsql
  as $$
declare
  oid uuid;
  s text;
begin
  if tg_op = 'DELETE' then
    oid := old.order_id;
  else
    oid := new.order_id;
  end if;
  select status into s from orders where id = oid;
  if s is distinct from 'open' then
    raise exception 'order % is final', oid using errcode = 'P0001';
  end if;
  if tg_op = 'DELETE' then
    return old;
  end if;
  return new;
end
$$;

create function shifts_closed_guard() returns trigger
  language plpgsql
  as $$
begin
  if old.closed_at is not null then
    raise exception 'shift % is closed', old.id using errcode = 'P0001';
  end if;
  new.updated_at := now();
  return new;
end
$$;
-- +goose StatementEnd

create trigger orders_final before update on orders for each row execute function orders_final_guard();
create trigger order_lines_final before insert or update or delete on order_lines for each row execute function order_children_guard();
create trigger payments_final before insert on payments for each row execute function order_children_guard();
create trigger shifts_closed before update on shifts for each row execute function shifts_closed_guard();

-- report rollups, rebuilt by the worker per outlet and business date (docs/REPORTS.md)
create table daily_sales (
  merchant_id uuid not null references merchants(id),
  outlet_id uuid not null references outlets(id),
  business_date date not null,
  orders int not null,
  voids int not null,
  gross bigint not null,
  discounts bigint not null,
  subtotal bigint not null,
  service bigint not null,
  tax bigint not null,
  total bigint not null,
  rounding bigint not null,
  updated_at timestamptz not null default now(),
  primary key (outlet_id, business_date)
);

create table daily_item_sales (
  merchant_id uuid not null references merchants(id),
  outlet_id uuid not null references outlets(id),
  business_date date not null,
  item_id uuid not null,
  variant_id uuid not null,
  item_name text not null,
  variant_name text not null,
  quantity bigint not null,
  gross bigint not null,
  net bigint not null,
  primary key (outlet_id, business_date, item_id, variant_id)
);

create table daily_payment_totals (
  merchant_id uuid not null references merchants(id),
  outlet_id uuid not null references outlets(id),
  business_date date not null,
  method_code text not null,
  payments int not null,
  amount bigint not null,
  primary key (outlet_id, business_date, method_code)
);

-- +goose StatementBegin
do $$
declare t text;
begin
  foreach t in array array['shifts', 'orders', 'order_lines', 'payments', 'cash_movements', 'overrides',
                           'daily_sales', 'daily_item_sales', 'daily_payment_totals'] loop
    execute format('alter table %I enable row level security', t);
    execute format('create policy %I on %I using (merchant_id = app_merchant_id()) with check (merchant_id = app_merchant_id())', t || '_tenant', t);
  end loop;
end
$$;
-- +goose StatementEnd
grant select, insert, update on shifts, orders to tapumipos_merchant;
grant select, insert, update, delete on order_lines to tapumipos_merchant;
grant select, insert on payments, cash_movements, overrides to tapumipos_merchant;
grant select on daily_sales, daily_item_sales, daily_payment_totals to tapumipos_merchant;

-- +goose Down
drop table daily_payment_totals;
drop table daily_item_sales;
drop table daily_sales;
drop table overrides;
drop table cash_movements;
drop table payments;
drop table order_lines;
drop table orders;
drop table shifts;
drop function shifts_closed_guard();
drop function order_children_guard();
drop function orders_final_guard();
