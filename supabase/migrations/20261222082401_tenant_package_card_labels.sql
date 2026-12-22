alter table public.data_packages_config add column if not exists card_left varchar(40), add column if not exists card_right varchar(40);
CREATE OR REPLACE FUNCTION public.save_package_with_rewards(p_tenant_id uuid, p_package_id uuid, p_payload jsonb, p_points integer, p_value numeric, p_unit text)
 RETURNS data_packages_config
 LANGUAGE plpgsql
 SET search_path TO ''
AS $function$
declare v public.data_packages_config; saved public.data_packages_config;
begin
 if auth.uid() is null or p_tenant_id is null or p_tenant_id is distinct from public.current_request_tenant_id() or not private.shop_owner(p_tenant_id) or not public.rewards_is_enabled() then
  raise exception 'Rewards permission denied' using errcode='42501';
 end if;
 if p_points is null or p_points not between 0 and 1000000 or p_value is null or p_value not between 0 and 1000000 or round(p_value,4)<>p_value or p_unit is null or p_unit not in ('USD','GB') then raise exception 'Invalid reward points or value'; end if;
 v:=jsonb_populate_record(null::public.data_packages_config,p_payload);
 if not exists(select 1 from public.providers_config where id=v.provider_id and tenant_id=p_tenant_id) or (v.category_id is not null and not exists(select 1 from public.package_categories where id=v.category_id and tenant_id=p_tenant_id and provider_id=v.provider_id)) then raise exception 'Invalid provider/category'; end if;
 if p_package_id is null then
  insert into public.data_packages_config(tenant_id,package_name,data_amount,selling_price,secret_prices,cost_price,validity_days,provider_id,category_id,ussd_code,connection_type_label,card_left,card_right,hide_cost_price,original_price_sh,is_active)
  values(p_tenant_id,v.package_name,v.data_amount,v.selling_price,v.secret_prices,v.cost_price,v.validity_days,v.provider_id,v.category_id,v.ussd_code,v.connection_type_label,v.card_left,v.card_right,coalesce(v.hide_cost_price,false),v.original_price_sh,coalesce(v.is_active,true))
  returning * into saved;
 else
  update public.data_packages_config d set package_name=v.package_name,data_amount=v.data_amount,selling_price=v.selling_price,secret_prices=v.secret_prices,cost_price=v.cost_price,validity_days=v.validity_days,provider_id=v.provider_id,category_id=v.category_id,ussd_code=v.ussd_code,connection_type_label=v.connection_type_label,
  card_left=case when p_payload ? 'card_left' then v.card_left else d.card_left end,
  card_right=case when p_payload ? 'card_right' then v.card_right else d.card_right end,
  hide_cost_price=case when p_payload ? 'hide_cost_price' then v.hide_cost_price else d.hide_cost_price end,
  original_price_sh=case when p_payload ? 'original_price_sh' then v.original_price_sh else d.original_price_sh end
  where d.id=p_package_id and d.tenant_id=p_tenant_id returning * into saved;
  if not found then raise exception 'Package not found'; end if;
 end if;
 if saved.is_discovery_root and p_points>0 then raise exception 'Discovery root cannot earn reward points'; end if;
 insert into public.tenant_reward_packages(tenant_id,package_id,points,reward_value,unit) values(p_tenant_id,saved.id,p_points,case when p_points=0 then 0 else p_value end,p_unit)
 on conflict(tenant_id,package_id) do update set points=excluded.points,reward_value=excluded.reward_value,unit=excluded.unit;
 return saved;
end;
$function$;
create or replace function public.get_public_package_labels() returns table(package_id uuid,card_left text,card_right text)
language sql stable security definer set search_path='' as $$
select d.id,d.card_left::text,d.card_right::text from public.data_packages_config d
join public.providers_config p on p.id=d.provider_id and p.tenant_id=d.tenant_id
where d.tenant_id=public.current_request_tenant_id() and d.is_active and p.is_active
and (d.card_left is not null or d.card_right is not null)
and (d.category_id is null or exists(select 1 from public.package_categories c where c.id=d.category_id and c.tenant_id=d.tenant_id and c.provider_id=d.provider_id and c.is_active))
$$;
revoke all on function public.get_public_package_labels() from public;
grant execute on function public.get_public_package_labels() to anon,authenticated,service_role;