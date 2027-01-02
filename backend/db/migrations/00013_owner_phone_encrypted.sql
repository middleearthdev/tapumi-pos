-- +goose Up
-- the key lives in the app, so SQL cannot encrypt old numbers; refuse instead of dropping them
-- +goose StatementBegin
do $$
begin
  if exists (select 1 from merchants where owner_phone <> '') then
    raise exception 'merchants.owner_phone still holds plain numbers; note them, clear the column, migrate, then enter them again in the admin';
  end if;
end
$$;
-- +goose StatementEnd
alter table merchants
  drop column owner_phone,
  add column owner_phone_enc bytea,
  add column owner_phone_hash bytea,
  add constraint merchants_owner_phone_check check ((owner_phone_enc is null) = (owner_phone_hash is null));

-- +goose Down
alter table merchants
  drop constraint merchants_owner_phone_check,
  drop column owner_phone_hash,
  drop column owner_phone_enc,
  add column owner_phone text not null default '' check (owner_phone = '' or owner_phone ~ '^\+[1-9][0-9]{7,14}$');
