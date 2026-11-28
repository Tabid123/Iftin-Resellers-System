create function public.manual_delivery_tenant()
returns uuid language plpgsql stable security definer set search_path = '' as $$
declare tenant uuid := public.effective_tenant_id();
begin
  if auth.uid() is null or tenant is null or not (
    public.is_super_admin() or exists (
      select 1 from public.tenant_members m where m.tenant_id = tenant and m.user_id = auth.uid()
      and (m.role = 'owner' or (m.role = 'admin' and exists (
        select 1 from public.admin_permissions a where a.tenant_id = tenant and a.user_id = auth.uid()
        and a.permission_key = 'manual_transactions'
      )))
    )
  ) then raise exception 'Fasaxa Dalab Manual Samee ayaa loo baahan yahay' using errcode = '42501'; end if;
  return tenant;
end;
$$;
revoke execute on function public.manual_delivery_tenant() from public, anon, authenticated;

create function public.manual_delivery_catalog(p_provider uuid)
returns jsonb language plpgsql stable security definer set search_path = '' as $$
declare tenant uuid := public.manual_delivery_tenant();
begin
  return jsonb_build_object(
    'providers', coalesce((select jsonb_agg(jsonb_build_object('id', id, 'provider_name', provider_name) order by display_order)
      from public.providers_config where tenant_id=tenant and is_active), '[]'),
    'categories', coalesce((select jsonb_agg(jsonb_build_object('id', id, 'provider_id', provider_id, 'category_name', category_name) order by display_order)
      from public.package_categories where tenant_id=tenant and provider_id=p_provider), '[]'),
    'packages', coalesce((select jsonb_agg(jsonb_build_object('id', p.id, 'provider_id', p.provider_id, 'category_id', p.category_id,
        'package_name', p.package_name, 'data_amount', p.data_amount, 'selling_price', p.selling_price,
        'bundles', coalesce((select jsonb_agg(jsonb_build_object('id', r.id, 'delivery_count', r.delivery_count,
          'delay_minutes', r.delay_minutes, 'target_package', jsonb_build_object('package_name', d.package_name)) order by r.execution_order)
          from public.package_delivery_rules r join public.data_packages_config d on d.id=r.target_package_id and d.tenant_id=tenant
          where r.tenant_id=tenant and r.source_package_id=p.id and r.is_active), '[]')) order by p.selling_price, p.id)
      from public.data_packages_config p where p.tenant_id=tenant and p.provider_id=p_provider and p.is_active), '[]')
  );
end;
$$;

create function public.submit_manual_device_delivery(p_provider uuid, p_package uuid, p_device text, p_sim integer,
  p_receiver text, p_sender text, p_notes text, p_delivered_at timestamptz)
returns uuid language plpgsql security definer set search_path = '' as $$
declare
  tenant uuid := public.manual_delivery_tenant();
  selected_package public.data_packages_config%rowtype;
  provider text;
  receiver text := regexp_replace(coalesce(p_receiver,''), '[^0-9]', '', 'g');
  stored_phone text;
  instruction public.delivery_instructions%rowtype;
  target record;
  order_id uuid;
  dial text;
  price_code text;
begin
  if not exists (select 1 from public.tenants where id=tenant and delivery_mode='android_device')
    or public.is_demo_tenant(tenant)
  then raise exception 'Workspace cannot create manual device deliveries'; end if;
  if p_sim is null or p_sim not in (0,1) or not exists (
    select 1 from public.android_devices where tenant_id=tenant and device_id=p_device
  ) then raise exception 'Device-ka lama helin'; end if;
  select provider_name into provider from public.providers_config where tenant_id=tenant and id=p_provider and is_active;
  select * into selected_package from public.data_packages_config where tenant_id=tenant and id=p_package and provider_id=p_provider and is_active;
  if not found or provider is null then raise exception 'Xirmada lama helin'; end if;
  if receiver ~ '^(252|0)[0-9]{9}$' then receiver := right(receiver,9); end if;
  if receiver = '' then raise exception 'Lambarka qaataha sax ma aha'; end if;
  stored_phone := case when length(receiver)=9 then '252'||receiver else receiver end;
  insert into public.orders (tenant_id,provider_id,package_id,package_name,data_amount,selling_price,receiver_phone,sender_phone,
    customer_phone,payment_number,payment_provider_id,status,delivery_status,payment_source,is_manual,delivery_notes,delivered_at,created_at,updated_at)
  values (tenant,p_provider,p_package,selected_package.package_name,selected_package.data_amount,selected_package.selling_price,stored_phone,
    nullif(p_sender,''),coalesce(nullif(p_sender,''),stored_phone),'MANUAL',
    (select id from public.payment_providers_config where tenant_id=tenant order by is_active desc nulls last,id limit 1),
    'completed',case when p_delivered_at is null then 'pending' else 'delivered' end,'manual',true,left(p_notes,2000),
    p_delivered_at,coalesce(p_delivered_at,now()),coalesce(p_delivered_at,now()))
  returning id into order_id;

  for target in
    with rules as (
      select r.target_package_id, r.delivery_count, r.delay_minutes, r.execution_order
      from public.package_delivery_rules r where r.tenant_id=tenant and r.source_package_id=p_package and r.is_active
    )
    select d.id,d.category_id,d.ussd_code,d.cost_price,q.delivery_count,q.delay_minutes
    from (select * from rules union all select p_package,1,0,0 where not exists(select 1 from rules)) q
    left join public.data_packages_config d on d.id=q.target_package_id and d.tenant_id=tenant
    order by q.execution_order
  loop
    if target.id is null or coalesce(target.delivery_count,0)<1 then raise exception 'Xirmada delivery-ga lama helin'; end if;
    dial := 'MANUAL';
    if p_delivered_at is null then
      select * into instruction from public.delivery_instructions i where i.tenant_id=tenant and i.provider_id=p_provider
        and i.order_id is null and nullif(btrim(i.code_template),'') is not null
        and (i.package_id=target.id or (i.package_id is null and (i.category_id=target.category_id or i.category_id is null)))
        order by (i.package_id is not null) desc,(i.category_id is not null) desc,i.execution_order,i.id limit 1;
      dial := coalesce(instruction.code_template,nullif(target.ussd_code,''));
      price_code := case when target.cost_price=trunc(target.cost_price) then trunc(target.cost_price)::text
        when target.cost_price<1 then replace(to_char(target.cost_price,'FM999999990.00'),'.','')
        else replace(to_char(target.cost_price,'FM999999990.00'),'.','*') end;
      dial := replace(replace(replace(replace(dial,'{receiver_phone}',receiver),'{package_code}',coalesce(target.ussd_code,'')),
        '{cost_price}',coalesce(price_code,'{cost_price}')),'{sim_password}',coalesce(nullif(instruction.sim_password,''),'{sim_password}'));
      if dial is null or dial ~ '[{}]' then raise exception 'USSD delivery instruction-ka xirmada lama helin'; end if;
    end if;
    insert into public.delivery_queue (tenant_id,order_id,receiver_phone,provider_name,ussd_code,android_device_id,sim_slot,status,
      scheduled_at,completed_at,created_at)
    select tenant,order_id,stored_phone,split_part(lower(btrim(provider)),' ',1),dial,p_device,p_sim,
      case when p_delivered_at is null then 'pending' else 'completed' end,
      case when p_delivered_at is null and target.delay_minutes>0 then now()+make_interval(mins=>target.delay_minutes) end,
      p_delivered_at,coalesce(p_delivered_at,now())
    from generate_series(1,target.delivery_count);
  end loop;
  return order_id;
end;
$$;

revoke execute on function public.manual_delivery_catalog(uuid), public.submit_manual_device_delivery(uuid,uuid,text,integer,text,text,text,timestamptz) from public, anon;
grant execute on function public.manual_delivery_catalog(uuid), public.submit_manual_device_delivery(uuid,uuid,text,integer,text,text,text,timestamptz) to authenticated;
