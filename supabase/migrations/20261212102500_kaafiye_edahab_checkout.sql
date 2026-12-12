CREATE OR REPLACE FUNCTION public.start_kaafiye_edahab_checkout(p_package uuid, p_payment uuid, p_sender text, p_receiver text, p_customer text, p_price numeric)
 RETURNS text
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
declare
  tenant uuid := public.current_request_tenant_id();
  pkg record;
  merchant text;
  sender_prefixes text;
begin
  if not exists(select 1 from public.tenants where id=tenant and slug='kaafiye-market' and market='hargeisa') then raise exception 'Tenant unavailable'; end if;
  select p.provider_id,p.selling_price into strict pkg from public.data_packages_config p
    join public.providers_config v on v.id=p.provider_id and v.tenant_id=tenant and v.is_active
    join public.package_categories c on c.id=p.category_id and c.tenant_id=tenant and c.is_active
    where p.id=p_package and p.tenant_id=tenant and p.is_active and p.cost_price>0 and lower(v.provider_name)='somtel';
  select p.payment_number, coalesce(nullif(btrim(p.prefix_code), ''), '65') into strict merchant, sender_prefixes from public.payment_providers_config p where p.tenant_id=tenant and p.id=p_payment and p.is_active and lower(trim(p.provider_name))='edahab' and not coalesce(p.is_waafipay,false) and trim(p.ussd_code_template)='*770*{number}*{amount}#';
  if coalesce(merchant,'') !~ '^[0-9]{4,12}$' or sender_prefixes !~ '^6[0-9]([[:space:],]+6[0-9])*$' or coalesce(p_sender,'') !~ '^6[0-9]{8}$' or not (left(p_sender,2) = any(regexp_split_to_array(sender_prefixes,'[[:space:],]+'))) or coalesce(p_receiver,'') !~ '^65[0-9]{7}$' or coalesce(p_customer,'') !~ '^[0-9]{9}$' then raise exception 'Hubi lambarrada lacagta iyo xirmada'; end if;
  if pkg.selling_price is distinct from p_price or coalesce(p_price,0)<=0 or trunc(p_price)<>p_price then raise exception 'Qiimaha xirmadu wuu is beddelay'; end if;
  perform pg_advisory_xact_lock(hashtextextended(tenant::text||p_package::text||p_sender||p_receiver,0));
  if not exists(select 1 from public.pending_online_payments where tenant_id=tenant and package_id=p_package and sender_phone=p_sender and receiver_phone=p_receiver and verified_phone=p_customer and lower(payment_provider)='edahab' and expected_amount=p_price and status='pending' and created_at>now()-interval '10 minutes') then
    insert into public.pending_online_payments(tenant_id,verified_phone,sender_phone,receiver_phone,provider_id,package_id,payment_provider,expected_amount,status) values(tenant,p_customer,p_sender,p_receiver,pkg.provider_id,p_package,'eDahab',pkg.selling_price,'pending');
  end if;
  return '*770*'||merchant||'*'||trunc(pkg.selling_price)::text||'#';
end $function$
;
REVOKE ALL ON FUNCTION public.start_kaafiye_edahab_checkout(uuid,uuid,text,text,text,numeric) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.start_kaafiye_edahab_checkout(uuid,uuid,text,text,text,numeric) TO anon, authenticated;