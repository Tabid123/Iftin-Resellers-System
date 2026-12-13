create table public.native_market_payment_profiles (
 market text primary key,
 currency_code text not null check(currency_code in ('USD','SHS')),
 receiver_routes jsonb not null check(jsonb_typeof(receiver_routes)='object')
);
alter table public.native_market_payment_profiles enable row level security;
revoke all on public.native_market_payment_profiles from public,anon,authenticated;
grant select on public.native_market_payment_profiles to anon,authenticated;
create policy native_payment_profile_public_read on public.native_market_payment_profiles for select to anon,authenticated using (true);
insert into public.native_market_payment_profiles(market,currency_code,receiver_routes) values
 ('hargeisa','SHS','{"65":"Somtel"}'),
 ('muqdisho','USD','{"61":"Hormuud","77":"Hormuud","62":"Somtel","68":"Somnet","71":"Amtel","64":"Somlink"}');
alter table public.tenant_native_app_config add column currency_code text check(currency_code in ('USD','SHS')), add column receiver_prefixes text[];
create or replace function native_catalog_internal.validate_native_payment_config() returns trigger
 language plpgsql security invoker set search_path='' as $$
 declare m text; profile public.native_market_payment_profiles%rowtype;
 begin
  select coalesce(nullif(lower(t.market),''),case when t.slug='kaafiye-market' then 'hargeisa' else 'muqdisho' end) into m from public.tenants t where t.id=new.tenant_id;
  if new.currency_code is null and new.receiver_prefixes is null then return new; end if;
  select * into profile from public.native_market_payment_profiles where market=m;
  if not found then raise exception 'Market payment profile not configured'; end if;
  if new.currency_code is not null and new.currency_code<>profile.currency_code then raise exception 'Currency does not match the verified payment profile'; end if;
  if new.receiver_prefixes is not null then
    if cardinality(new.receiver_prefixes)=0 or exists(select 1 from unnest(new.receiver_prefixes) x where x is null or x !~ '^[0-9]{2}$' or not(profile.receiver_routes ? x)) then
      raise exception 'Receiver prefix not supported by the verified delivery profile';
    end if;
  end if;
  return new;
 end $$;
revoke all on function native_catalog_internal.validate_native_payment_config() from public,anon,authenticated;
create trigger native_payment_config_guard before insert or update on public.tenant_native_app_config for each row execute function native_catalog_internal.validate_native_payment_config();
notify pgrst,'reload schema';
