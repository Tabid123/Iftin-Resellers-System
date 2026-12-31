alter table public.payment_providers_config add column if not exists checkout_order integer;

update public.payment_providers_config p set checkout_order=0
from public.tenants t where t.id=p.tenant_id and t.slug='hurdaaye'
and lower(trim(p.provider_name))='evc' and p.checkout_order is null;

CREATE OR REPLACE FUNCTION public.get_active_payment_providers()
 RETURNS TABLE(id uuid, provider_name text, provider_logo text, commission_rate numeric, is_active boolean, created_at timestamp with time zone, updated_at timestamp with time zone, prefix_code text, ussd_code_template text, payment_number text, is_waafipay boolean)
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
  SELECT
    p.id,
    p.provider_name,
    p.provider_logo,
    p.commission_rate,
    p.is_active,
    p.created_at,
    p.updated_at,
    p.prefix_code,
    p.ussd_code_template,
    p.payment_number,
    COALESCE(p.is_waafipay, false)
  FROM public.payment_providers_config p
  WHERE p.tenant_id = public.current_request_tenant_id()
    AND COALESCE(p.is_active, true) = true
  ORDER BY p.checkout_order NULLS LAST, p.provider_name, p.id;
$function$
;

create or replace function public.save_payment_order(p_ids uuid[])
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare
  tid uuid := public.current_request_tenant_id();
  n integer;
begin
  if tid is null or auth.uid() is null or not (
    coalesce(public.is_super_admin(), false) or exists (
      select 1 from public.tenant_members where user_id=auth.uid()
      and tenant_id=tid and role::text in ('owner','admin')
    )
  ) then raise insufficient_privilege; end if;
  perform id from public.payment_providers_config where tenant_id=tid order by id for update;
  get diagnostics n = row_count;
  if n=0 or cardinality(p_ids) is distinct from n or
    (select count(*) from public.payment_providers_config where tenant_id=tid and id=any(p_ids)) <> n
  then raise exception 'Invalid or stale payment list'; end if;
  update public.payment_providers_config p set checkout_order=o.pos::integer
    from unnest(p_ids) with ordinality as o(id,pos)
    where p.tenant_id=tid and p.id=o.id;
end;
$$;
revoke all on function public.save_payment_order(uuid[]) from public, anon;
grant execute on function public.save_payment_order(uuid[]) to authenticated;
