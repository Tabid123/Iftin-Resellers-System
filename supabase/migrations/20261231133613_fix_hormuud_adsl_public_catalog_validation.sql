-- Existing Kotlin clients select the ADSL receiver validator using connection_type_label.
-- Preserve stored descriptions and all other catalog fields; mark only Hormuud ADSL categories.
CREATE OR REPLACE FUNCTION public.get_public_packages(p_provider_id uuid)
 RETURNS TABLE(id uuid, package_name text, data_amount text, validity_days text, selling_price numeric, cost_price numeric, is_active boolean, category_id uuid, provider_id uuid, connection_type_label text, ussd_code text, display_order integer, hide_cost_price boolean)
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
  select
    p.id,
    p.package_name,
    p.data_amount,
    p.validity_days,
    p.selling_price,
    p.cost_price,
    p.is_active,
    p.category_id,
    p.provider_id,
    case
      when lower(btrim(pr.provider_name)) = 'hormuud'
        and c.category_name ~* '(^|[^a-z])adsl([^a-z]|$)'
        and coalesce(p.connection_type_label, '') not ilike '%adsl%'
      then concat_ws(' — ', 'ADSL', nullif(btrim(p.connection_type_label), ''))
      else p.connection_type_label
    end as connection_type_label,
    p.ussd_code,
    p.display_order,
    coalesce(p.hide_cost_price, false)
  from public.data_packages_config p
  join public.providers_config pr
    on pr.id = p.provider_id
   and pr.tenant_id = p.tenant_id
  left join public.package_categories c
    on c.id = p.category_id
   and c.provider_id = p.provider_id
   and c.tenant_id = p.tenant_id
  where (lower(trim(pr.provider_name)) is distinct from 'somlink' or coalesce(pr.is_active,true)) and p.tenant_id = public.current_request_tenant_id()
    and coalesce(p.is_active, true) = true
    and p.provider_id = p_provider_id
    and (
      lower(btrim(pr.provider_name)) <> 'somlink'
      or public.somlink_tenant_ready()
    )
  order by p.display_order nulls last, p.selling_price, p.package_name;
$function$
;
