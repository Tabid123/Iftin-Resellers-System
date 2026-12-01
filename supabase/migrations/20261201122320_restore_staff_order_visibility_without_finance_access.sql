-- Restore the existing Manage Orders read permission without exposing raw order cost fields.
create view ids_security.admin_order_read with (security_barrier=true) as
select o.id,o.tenant_id,o.customer_phone,o.sender_phone,o.receiver_phone,o.package_id,o.provider_id,
       o.package_name,o.data_amount,o.selling_price,
       case when ids_security.staff_has_grants(o.tenant_id,array['view_profit']) then o.cost_price else null end as cost_price,
       o.status,o.delivery_status,o.delivery_notes,o.delivered_at,o.payment_source,o.created_at,
       p.provider_name
from public.orders o
left join public.providers_config p on p.id=o.provider_id and p.tenant_id=o.tenant_id
where (select auth.uid()) is not null
  and o.tenant_id=(select public.effective_tenant_id())
  and ((select public.is_super_admin()) or o.tenant_id=(select public.authorized_tenant_id()))
  and (ids_security.staff_has_grants(o.tenant_id,array['manage_orders'])
       or ids_security.staff_has_grants(o.tenant_id,array['view_sales','view_profit'])
       or ids_security.staff_has_grants(o.tenant_id,array['view_sales_today','view_profit']));
revoke all on ids_security.admin_order_read from public,anon,authenticated;
grant select on ids_security.admin_order_read to authenticated;
create view public.admin_order_read with (security_invoker=true,security_barrier=true) as
select * from ids_security.admin_order_read;
revoke all on public.admin_order_read from public,anon,authenticated;
grant select on public.admin_order_read to authenticated;
-- Keep the deployed financial aggregate logic unchanged; add staff-authorized counts.
do $patch$
declare d text;
begin
  d := pg_get_functiondef('public.get_admin_dashboard_summary(timestamp with time zone,timestamp with time zone)'::regprocedure);
  if position('bundle_profit as (' in d)=0 or position($old$'order_count', count(*)::int$old$ in d)=0 then
    raise exception 'Unexpected dashboard summary definition';
  end if;
  d := replace(d,'bundle_profit as (',$new$staff_counts as (
  select o.delivery_status from public.admin_order_read o
  join ctx on ctx.tenant_id=o.tenant_id
  where o.created_at>=p_start and (p_end is null or o.created_at<p_end)
),
bundle_profit as ($new$);
  d := replace(d,$old$'order_count', count(*)::int$old$,$new$'order_count', greatest(count(*)::int, (select count(*)::int from staff_counts))$new$);
  d := replace(d,$old$'delivered', count(*) filter (where delivery_status='delivered')::int$old$,$new$'delivered', greatest(count(*) filter (where delivery_status='delivered')::int, (select count(*)::int from staff_counts where delivery_status='delivered'))$new$);
  d := replace(d,$old$'failed', count(*) filter (where delivery_status in ('failed','timeout'))::int$old$,$new$'failed', greatest(count(*) filter (where delivery_status in ('failed','timeout'))::int, (select count(*)::int from staff_counts where delivery_status in ('failed','timeout')))$new$);
  d := replace(d,$old$'pending', count(*) filter (where delivery_status in ('pending','processing'))::int$old$,$new$'pending', greatest(count(*) filter (where delivery_status in ('pending','processing'))::int, (select count(*)::int from staff_counts where delivery_status in ('pending','processing')))$new$);
  execute d;
end $patch$;
