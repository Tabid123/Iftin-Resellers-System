-- Retire Maamuus live discovery for every reseller tenant.
-- Historical requests and paid orders are retained. Fixed-price packages are untouched.
UPDATE public.data_packages_config
SET is_active = false
WHERE is_discovery_root IS TRUE AND is_active IS DISTINCT FROM false;

ALTER TABLE public.data_packages_config
ADD CONSTRAINT no_active_live_discovery_roots
CHECK (is_discovery_root IS DISTINCT FROM true OR is_active IS FALSE);

CREATE OR REPLACE FUNCTION public.request_package_discovery(p_tenant_id uuid, p_root_package_id uuid, p_phone text)
RETURNS jsonb LANGUAGE sql SECURITY INVOKER SET search_path TO '' AS $$
  SELECT jsonb_build_object('success', false, 'code', 'discovery_disabled', 'message', 'Adeeggan waa la joojiyay.');
$$;

CREATE OR REPLACE FUNCTION public.request_package_discovery(p_root_package_id uuid, p_phone text)
RETURNS jsonb LANGUAGE sql SECURITY INVOKER SET search_path TO '' AS $$
  SELECT jsonb_build_object('success', false, 'code', 'discovery_disabled', 'message', 'Adeeggan waa la joojiyay.');
$$;

CREATE OR REPLACE FUNCTION public.get_discovery_root_ids(p_provider_id uuid)
RETURNS TABLE(package_id uuid) LANGUAGE sql STABLE SECURITY INVOKER SET search_path TO '' AS $$
  SELECT NULL::uuid WHERE false;
$$;

CREATE OR REPLACE FUNCTION public.claim_next_discovery(p_device_id text)
RETURNS jsonb LANGUAGE sql SECURITY INVOKER SET search_path TO '' AS $$
  SELECT NULL::jsonb;
$$;
