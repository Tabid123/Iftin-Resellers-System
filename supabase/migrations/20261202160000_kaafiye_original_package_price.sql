ALTER TABLE public.data_packages_config
  ADD COLUMN IF NOT EXISTS original_price_sh numeric
  CHECK (original_price_sh IS NULL OR (original_price_sh > selling_price AND original_price_sh = trunc(original_price_sh)));

CREATE OR REPLACE FUNCTION public.get_kaafiye_package_original_prices()
RETURNS TABLE(package_id uuid, original_price_sh numeric)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public AS $$
  SELECT p.id, p.original_price_sh
  FROM public.data_packages_config p
  JOIN public.tenants t ON t.id = p.tenant_id
  JOIN public.providers_config provider ON provider.id = p.provider_id AND provider.tenant_id = t.id
  WHERE t.slug = 'kaafiye-market' AND t.id = public.current_request_tenant_id()
    AND p.is_active AND provider.is_active AND p.original_price_sh IS NOT NULL;
$$;
REVOKE ALL ON FUNCTION public.get_kaafiye_package_original_prices() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.get_kaafiye_package_original_prices() TO anon, authenticated;
