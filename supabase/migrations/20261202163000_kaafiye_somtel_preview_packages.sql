CREATE OR REPLACE FUNCTION public.get_kaafiye_preview_packages(p_provider_id uuid)
RETURNS jsonb LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public AS $$
  SELECT coalesce(jsonb_agg(jsonb_build_object(
    'id', p.id, 'provider_id', p.provider_id, 'category_id', p.category_id,
    'package_name', p.package_name, 'data_amount', p.data_amount,
    'selling_price', p.selling_price, 'original_price_sh', p.original_price_sh,
    'validity_days', p.validity_days, 'display_order', p.display_order
  ) ORDER BY p.display_order, p.id), '[]'::jsonb)
  FROM public.data_packages_config p
  JOIN public.tenants t ON t.id = p.tenant_id
  JOIN public.providers_config v ON v.id = p.provider_id AND v.tenant_id = t.id
  JOIN public.package_categories c ON c.id = p.category_id AND c.tenant_id = t.id
  WHERE t.slug = 'kaafiye-market' AND t.id = public.current_request_tenant_id()
    AND p.provider_id = p_provider_id AND v.is_active AND c.is_active
    AND (p.is_active OR (p.cost_price = 0 AND p.original_price_sh IS NOT NULL));
$$;
REVOKE ALL ON FUNCTION public.get_kaafiye_preview_packages(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.get_kaafiye_preview_packages(uuid) TO anon, authenticated;

WITH source(category,name,amount,validity,sale,original,position) AS (VALUES
 ('Unlimited Data & Voice','Unlimited','Unlimited','24 Day',5900,6000,1),
 ('Unlimited Data & Voice','Unlimited','Unlimited','48 Days',11800,12000,2),
 ('Unlimited Data & Voice','Unlimited','Unlimited','1 Week',34200,35500,3),
 ('Unlimited Data & Voice','Unlimited','Unlimited','1 Month',170000,175000,4),
 ('Casri Bundle','500MB','500MB','1 Week',1418,1500,1),
 ('Casri Bundle','1GB','1GB','1 Week',2800,3000,2),
 ('Casri Bundle','2GB','2GB','1 Week',5845,6000,3),
 ('Casri Bundle','4GB','4GB','1 Week',11480,11900,4),
 ('Casri Bundle','25GB','25GB','1 Month',55500,57500,5),
 ('Muraad','Unlimited Voice','Unlimited Voice','1 Day',3000,3500,1),
 ('Muraad','Unlimited Voice','Unlimited Voice','1 Month',37000,39000,2),
 ('VIP bundle','600MB','600MB','1 Day',1420,1500,1),
 ('VIP bundle','1.3GB','1.3GB','1 Day',2950,3000,2)
)
INSERT INTO public.data_packages_config
(tenant_id,provider_id,category_id,package_name,data_amount,validity_days,selling_price,original_price_sh,display_order,is_active,hide_cost_price)
SELECT t.id,v.id,c.id,s.name,s.amount,s.validity,s.sale,s.original,s.position,false,true
FROM source s JOIN public.tenants t ON t.slug='kaafiye-market'
JOIN public.providers_config v ON v.tenant_id=t.id AND lower(v.provider_name)='somtel'
JOIN public.package_categories c ON c.tenant_id=t.id AND c.provider_id=v.id AND c.category_name=s.category
WHERE NOT EXISTS (SELECT 1 FROM public.data_packages_config p WHERE p.tenant_id=t.id AND p.provider_id=v.id
  AND p.category_id=c.id AND p.package_name=s.name AND p.validity_days=s.validity);
