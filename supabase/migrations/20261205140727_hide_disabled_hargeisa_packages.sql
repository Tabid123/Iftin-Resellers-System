CREATE OR REPLACE FUNCTION public.get_kaafiye_preview_packages(p_provider_id uuid)
 RETURNS jsonb
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
  select coalesce(jsonb_agg(jsonb_build_object(
    'id', p.id, 'provider_id', p.provider_id, 'category_id', p.category_id,
    'package_name', p.package_name, 'data_amount', p.data_amount,
    'selling_price', p.selling_price, 'original_price_sh', p.original_price_sh,
    'is_active', p.is_active, 'has_delivery_cost', coalesce(p.cost_price > 0, false),
    'validity_days', p.validity_days, 'display_order', p.display_order,
    'connection_type_label', p.connection_type_label
  ) order by p.display_order, p.id), '[]'::jsonb)
  from public.data_packages_config p
  join public.tenants t on t.id = p.tenant_id
  join public.providers_config v on v.id = p.provider_id and v.tenant_id = t.id
  join public.package_categories c on c.id = p.category_id and c.tenant_id = t.id
  where t.market = 'hargeisa' and t.id = public.current_request_tenant_id()
    and p.provider_id = p_provider_id and v.is_active and c.is_active
    and p.is_active;
$function$;
