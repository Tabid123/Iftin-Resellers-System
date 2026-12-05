alter table public.tenants add column if not exists market text not null default 'muqdisho'
  check (market in ('muqdisho', 'hargeisa'));

update public.tenants set market = 'hargeisa' where slug = 'kaafiye-market' and market <> 'hargeisa';

create or replace function public.get_storefront_tenant(p_slug text)
returns jsonb language sql stable security definer set search_path = ''
as $$
  select to_jsonb(visible) || jsonb_build_object('market', tenant.market)
  from public.get_tenant_by_slug(p_slug) visible
  join public.tenants tenant on tenant.id = visible.id;
$$;

revoke all on function public.get_storefront_tenant(text) from public;
grant execute on function public.get_storefront_tenant(text) to anon, authenticated, service_role;

create or replace function public.get_kaafiye_preview_packages(p_provider_id uuid)
returns jsonb language sql stable security definer set search_path = ''
as $$
  select coalesce(jsonb_agg(jsonb_build_object(
    'id', p.id, 'provider_id', p.provider_id, 'category_id', p.category_id,
    'package_name', p.package_name, 'data_amount', p.data_amount,
    'selling_price', p.selling_price, 'original_price_sh', p.original_price_sh,
    'validity_days', p.validity_days, 'display_order', p.display_order,
    'connection_type_label', p.connection_type_label
  ) order by p.display_order, p.id), '[]'::jsonb)
  from public.data_packages_config p
  join public.tenants t on t.id = p.tenant_id
  join public.providers_config v on v.id = p.provider_id and v.tenant_id = t.id
  join public.package_categories c on c.id = p.category_id and c.tenant_id = t.id
  where t.market = 'hargeisa' and t.id = public.current_request_tenant_id()
    and p.provider_id = p_provider_id and v.is_active and c.is_active
    and (p.is_active or (t.slug = 'kaafiye-market' and p.cost_price = 0 and p.original_price_sh is not null));
$$;
