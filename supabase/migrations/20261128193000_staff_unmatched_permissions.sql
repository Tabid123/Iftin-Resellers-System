create function public.tenant_staff_can(p_tenant uuid, p_permission text)
returns boolean language sql stable security definer set search_path = '' as $$
  select auth.uid() is not null
    and p_tenant = public.effective_tenant_id()
    and (
      public.has_role(auth.uid(), 'super_admin')
      or exists (
        select 1 from public.tenant_members m
        where m.tenant_id = p_tenant and m.user_id = auth.uid()
          and (m.role = 'owner' or (m.role = 'admin' and exists (
            select 1 from public.admin_permissions a
            where a.tenant_id = p_tenant and a.user_id = auth.uid() and a.permission_key = p_permission
          )))

      )
    );
$$;
revoke execute on function public.tenant_staff_can(uuid,text) from public, anon;
grant execute on function public.tenant_staff_can(uuid,text) to authenticated;

create function public.tenant_staff_is_owner(p_tenant uuid)
returns boolean language sql stable security definer set search_path = '' as $$
  select auth.uid() is not null and p_tenant = public.effective_tenant_id() and (
    public.has_role(auth.uid(), 'super_admin') or exists (
      select 1 from public.tenant_members where tenant_id = p_tenant and user_id = auth.uid() and role = 'owner'
    )
  );
$$;
revoke execute on function public.tenant_staff_is_owner(uuid) from public, anon;
grant execute on function public.tenant_staff_is_owner(uuid) to authenticated;

create policy staff_permissions_owner_insert on public.admin_permissions as restrictive
for insert to authenticated with check (public.tenant_staff_is_owner(tenant_id));
create policy staff_permissions_owner_update on public.admin_permissions as restrictive
for update to authenticated using (public.tenant_staff_is_owner(tenant_id))
with check (public.tenant_staff_is_owner(tenant_id));
create policy staff_permissions_owner_delete on public.admin_permissions as restrictive
for delete to authenticated using (public.tenant_staff_is_owner(tenant_id));

create function public.staff_resolve_unmatched(
  p_tenant uuid, p_receipt uuid, p_provider uuid, p_receiver text, p_package uuid
)
returns uuid language plpgsql security definer set search_path = '' as $$
declare
  receipt public.payment_receipts%rowtype;
  pkg public.data_packages_config%rowtype;
  provider public.providers_config%rowtype;
  instruction public.delivery_instructions%rowtype;
  sender text;
  receiver text := regexp_replace(coalesce(p_receiver, ''), '[^0-9]', '', 'g');
  price_code text;
  dial text;
  result_id uuid;
begin
  if not coalesce(public.tenant_staff_can(p_tenant, 'manage_orders'), false)
    or (p_package is null and not coalesce(public.tenant_staff_can(p_tenant, 'manage_users'), false))
  then raise exception 'Staff permission required' using errcode = '42501'; end if;

  if not exists (select 1 from public.tenants where id = p_tenant and delivery_mode = 'android_device')
    or public.is_demo_tenant(p_tenant)
  then raise exception 'Action unavailable for this workspace'; end if;

  select * into receipt from public.payment_receipts
  where id = p_receipt and tenant_id = p_tenant for update;
  if not found or receipt.status is distinct from 'unmatched' or receipt.matched_order_id is not null
  then raise exception 'Lacagtan hadda unmatched ma aha'; end if;

  sender := regexp_replace(coalesce(receipt.sender_phone, ''), '[^0-9]', '', 'g');
  if sender !~ '^(252|0)?[0-9]{9}$' or receiver !~ '^(252|0)?[0-9]{9}$'
  then raise exception 'Lambarka sax ma aha'; end if;
  sender := right(sender, 9);
  receiver := right(receiver, 9);
  select * into provider from public.providers_config where tenant_id = p_tenant and id = p_provider and is_active;
  if not found then raise exception 'Shirkadda lama helin'; end if;

  if p_package is null then
    perform pg_advisory_xact_lock(hashtextextended(p_tenant::text || ':' || sender, 0));
    if exists (select 1 from public.offline_registrations where tenant_id = p_tenant
      and sender_phone in (sender, '0' || sender, '252' || sender, '+252' || sender))
    then raise exception 'Lambarka hore ayaa loo diiwaangeliyay'; end if;
    insert into public.offline_registrations (tenant_id, sender_phone, receiver_phone, provider_id, provider_name, is_active)
    values (p_tenant, sender, receiver, provider.id, provider.provider_name, true) returning id into result_id;
    insert into public.audit_logs (tenant_id, user_id, action, table_name, record_id, new_data)
    values (p_tenant, auth.uid(), 'offline_registration_create', 'offline_registrations', result_id, jsonb_build_object('receipt_id', p_receipt));
    return result_id;
  end if;

  select * into pkg from public.data_packages_config
  where tenant_id = p_tenant and id = p_package and provider_id = p_provider and is_active;
  if not found or receipt.amount is null or receipt.amount <= 0 or pkg.selling_price is distinct from receipt.amount
  then raise exception 'Qiimaha xirmadu waa inuu la mid yahay lacagta SMS-ka'; end if;

  select * into instruction from public.delivery_instructions d
  where d.tenant_id = p_tenant and d.provider_id = p_provider and d.order_id is null
    and (d.package_id = p_package or (d.package_id is null and (d.category_id = pkg.category_id or d.category_id is null)))
    and coalesce(nullif(btrim(d.code_template), ''), nullif(btrim(d.ussd_code), '')) is not null
  order by (d.package_id is not null) desc, (d.category_id is not null) desc, d.execution_order, d.id limit 1;
  dial := coalesce(nullif(btrim(instruction.code_template), ''), nullif(btrim(instruction.ussd_code), ''), nullif(btrim(pkg.ussd_code), ''));
  price_code := case when pkg.cost_price = trunc(pkg.cost_price) then trunc(pkg.cost_price)::text
    when pkg.cost_price < 1 then replace(to_char(pkg.cost_price, 'FM999999990.00'), '.', '')
    else replace(to_char(pkg.cost_price, 'FM999999990.00'), '.', '*') end;
  dial := replace(replace(replace(replace(replace(dial, '{package_code}', coalesce(pkg.ussd_code, '{package_code}')),
    '{receiver_phone}', receiver), '{cost_price}', coalesce(price_code, '{cost_price}')),
    '{selling_price}', pkg.selling_price::text), '{sim_password}', coalesce(nullif(instruction.sim_password, ''), '{sim_password}'));
  if dial is null or dial ~ '[{}]' then raise exception 'Delivery instructions lama buuxin'; end if;

  insert into public.orders (tenant_id, provider_id, package_id, package_name, data_amount, selling_price, cost_price,
    receiver_phone, sender_phone, customer_phone, payment_number, payment_source, status, delivery_status, delivery_notes)
  values (p_tenant, p_provider, p_package, pkg.package_name, pkg.data_amount, pkg.selling_price, pkg.cost_price,
    receiver, sender, sender, coalesce(receipt.receiver_sim, 'UNMATCHED'), 'offline', 'paid', 'pending', 'Unmatched payment ' || p_receipt)
  returning id into result_id;
  insert into public.delivery_queue (tenant_id, order_id, receiver_phone, provider_name, ussd_code, status)
  values (p_tenant, result_id, receiver, provider.provider_name, dial, 'pending');
  update public.payment_receipts set status = 'matched', matched_order_id = result_id
    where tenant_id = p_tenant and id = p_receipt;
  insert into public.audit_logs (tenant_id, user_id, action, table_name, record_id, new_data)
  values (p_tenant, auth.uid(), 'unmatched_resend', 'orders', result_id, jsonb_build_object('receipt_id', p_receipt));
  return result_id;
end;
$$;
revoke execute on function public.staff_resolve_unmatched(uuid,uuid,uuid,text,uuid) from public, anon;
grant execute on function public.staff_resolve_unmatched(uuid,uuid,uuid,text,uuid) to authenticated;

create function public.replace_tenant_staff_permissions(p_tenant uuid, p_user uuid, p_keys text[])
returns void language plpgsql security definer set search_path = '' as $$
begin
  if not coalesce(public.tenant_staff_can(p_tenant, 'manage_admins'), false)
  then raise exception 'Tenant owner required' using errcode = '42501'; end if;
  perform 1 from public.tenant_members where tenant_id = p_tenant and user_id = p_user and role = 'admin' for update;
  if not found then raise exception 'Staff account not found'; end if;
  if p_keys is null or not ('restricted_access' = any(p_keys)) then raise exception 'Explicit permissions required'; end if;
  if not public.tenant_staff_is_owner(p_tenant) and (
    p_user = auth.uid() or exists (
      select 1 from (
        select unnest(p_keys) as key
        union
        select permission_key from public.admin_permissions where tenant_id = p_tenant and user_id = p_user
      ) keys where key not in ('restricted_access','no_access') and not public.tenant_staff_can(p_tenant, key)
    )
  ) then raise exception 'You can only manage staff within your permissions' using errcode = '42501'; end if;
  delete from public.admin_permissions where tenant_id = p_tenant and user_id = p_user;
  insert into public.admin_permissions (tenant_id, user_id, permission_key)
  select distinct p_tenant, p_user, key from unnest(p_keys) as keys(key);
end;
$$;
revoke execute on function public.replace_tenant_staff_permissions(uuid,uuid,text[]) from public, anon;
grant execute on function public.replace_tenant_staff_permissions(uuid,uuid,text[]) to authenticated;

-- Keep customer storefront paths separate from staff administration.
create function public.tenant_staff_write_allowed(p_tenant uuid, p_permissions text[])
returns boolean language sql stable security definer set search_path = '' as $$
  select not exists (
    select 1 from public.tenant_members m
    where m.tenant_id = p_tenant and m.user_id = auth.uid() and m.role = 'admin'
  ) or exists (
    select 1 from unnest(p_permissions) as permissions(permission)
    where public.tenant_staff_can(p_tenant, permission)
  );
$$;
revoke execute on function public.tenant_staff_write_allowed(uuid,text[]) from public, anon;
grant execute on function public.tenant_staff_write_allowed(uuid,text[]) to authenticated;

create policy staff_offline_insert on public.offline_registrations as restrictive
for insert to authenticated with check (public.tenant_staff_write_allowed(tenant_id, array['manage_users']));
create policy staff_offline_update on public.offline_registrations as restrictive
for update to authenticated using (public.tenant_staff_write_allowed(tenant_id, array['manage_users']))
with check (public.tenant_staff_write_allowed(tenant_id, array['manage_users']));
create policy staff_offline_delete on public.offline_registrations as restrictive
for delete to authenticated using (public.tenant_staff_write_allowed(tenant_id, array['manage_users']));

create policy staff_payment_receipt_update on public.payment_receipts as restrictive
for update to authenticated using (public.tenant_staff_write_allowed(tenant_id, array['manage_orders']))
with check (public.tenant_staff_write_allowed(tenant_id, array['manage_orders']));

create policy staff_delivery_queue_insert on public.delivery_queue as restrictive
for insert to authenticated with check (public.tenant_staff_write_allowed(tenant_id, array['manage_orders','manual_transactions']));
