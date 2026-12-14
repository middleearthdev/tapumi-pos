-- +goose Up
-- P2 register settings per outlet (docs/PRODUCT.md, docs/PAYMENTS.md)
alter table outlets
  add column counter_preset text not null default 'kitchen' check (counter_preset in ('quick', 'kitchen')),
  add column order_types text[] not null default '{dine_in,take_away}'
    check (cardinality(order_types) >= 1 and order_types <@ array['dine_in', 'take_away']),
  add column order_name text not null default 'optional' check (order_name in ('off', 'optional', 'required')),
  add column payment_methods text[] not null default '{cash,qris_static,card_debit,card_credit,transfer}'
    check (cardinality(payment_methods) >= 1
      and payment_methods <@ array['cash', 'qris_static', 'card_debit', 'card_credit', 'transfer']),
  add column cash_out_limit bigint not null default 100000 check (cash_out_limit >= 0),
  add column blind_close boolean not null default true,
  add column idle_lock_minutes integer not null default 5 check (idle_lock_minutes between 1 and 60);

-- +goose Down
alter table outlets
  drop column idle_lock_minutes, drop column blind_close, drop column cash_out_limit,
  drop column payment_methods, drop column order_name, drop column order_types, drop column counter_preset;
