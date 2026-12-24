-- +goose Up
-- money given back on a paid order (docs/ORDERS.md → Refund); no foreign key to orders: a refund that happened is never refused
create table refunds (
  id uuid primary key,
  merchant_id uuid not null references merchants(id),
  outlet_id uuid not null references outlets(id),
  device_id uuid not null references devices(id),
  order_id uuid not null,
  shift_id uuid not null,
  business_date date not null,
  method_code text not null,
  amount bigint not null check (amount > 0),
  reference text not null default '',
  reason text not null,
  staff_id uuid not null,
  approved_by uuid not null,
  flags text[] not null default '{}',
  occurred_at timestamptz not null,
  received_at timestamptz not null
);
create index refunds_outlet_date_idx on refunds (outlet_id, business_date);
create index refunds_order_idx on refunds (order_id);

create table refund_lines (
  refund_id uuid not null references refunds(id),
  merchant_id uuid not null references merchants(id),
  order_line_id uuid not null,
  quantity bigint not null check (quantity >= 1),
  amount bigint not null check (amount >= 0),
  primary key (refund_id, order_line_id)
);

-- +goose StatementBegin
create function refunds_append_only() returns trigger
  language plpgsql
  as $$
begin
  raise exception 'refunds are append-only' using errcode = 'P0001';
end
$$;
-- +goose StatementEnd
create trigger refunds_final before update or delete on refunds for each row execute function refunds_append_only();
create trigger refund_lines_final before update or delete on refund_lines for each row execute function refunds_append_only();

-- outbox rows the server refused and the device still holds, for the owner's report; removed once a resend is stored
create table push_rejections (
  outbox_id uuid primary key,
  merchant_id uuid not null references merchants(id),
  outlet_id uuid not null references outlets(id),
  device_id uuid not null references devices(id),
  entity text not null,
  code text not null,
  received_at timestamptz not null
);
create index push_rejections_device_idx on push_rejections (device_id);

alter table daily_sales
  add column tax_base bigint not null default 0,
  add column refunds int not null default 0,
  add column refund_amount bigint not null default 0;
alter table daily_item_sales add column category_name text not null default '';
alter table daily_payment_totals
  add column refunds int not null default 0,
  add column refund_amount bigint not null default 0;

-- days rolled up before this migration; the same formulas as RollupDailySales and RollupDailyItemSales
update daily_sales d set tax_base = t.tax_base
from (
  select o.outlet_id, o.business_date,
    sum(coalesce(l.taxable_net, 0) + case when o.service_taxable then o.service else 0 end
        - case when o.tax_inclusive then o.tax else 0 end)::bigint as tax_base
  from orders o
  left join (select order_id, sum(line_net) as taxable_net from order_lines where taxable group by order_id) l on l.order_id = o.id
  where o.status = 'paid' and o.tax_rate_bp > 0
  group by o.outlet_id, o.business_date
) t
where t.outlet_id = d.outlet_id and t.business_date = d.business_date;

update daily_item_sales d set category_name = t.category_name
from (
  select o.outlet_id, o.business_date, l.item_id, l.variant_id,
    (array_agg(l.category_name order by o.closed_at desc))[1] as category_name
  from order_lines l join orders o on o.id = l.order_id
  where o.status = 'paid'
  group by o.outlet_id, o.business_date, l.item_id, l.variant_id
) t
where t.outlet_id = d.outlet_id and t.business_date = d.business_date and t.item_id = d.item_id and t.variant_id = d.variant_id;

-- +goose StatementBegin
do $$
declare t text;
begin
  foreach t in array array['refunds', 'refund_lines', 'push_rejections'] loop
    execute format('alter table %I enable row level security', t);
    execute format('create policy %I on %I using (merchant_id = app_merchant_id()) with check (merchant_id = app_merchant_id())', t || '_tenant', t);
  end loop;
end
$$;
-- +goose StatementEnd
grant select, insert on refunds, refund_lines to tapumipos_merchant;
grant select, insert, update, delete on push_rejections to tapumipos_merchant;

-- +goose Down
alter table daily_payment_totals drop column refunds, drop column refund_amount;
alter table daily_item_sales drop column category_name;
alter table daily_sales drop column tax_base, drop column refunds, drop column refund_amount;
drop table push_rejections;
drop table refund_lines;
drop table refunds;
drop function refunds_append_only();
