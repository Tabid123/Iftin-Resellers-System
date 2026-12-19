CREATE OR REPLACE FUNCTION public.resolve_checkout_package_amount(p_tenant_id uuid,p_package_id uuid,p_provider_id uuid,p_submitted_amount numeric,p_discovery_id uuid DEFAULT NULL)
RETURNS numeric LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = '' AS $$
DECLARE pkg public.data_packages_config%ROWTYPE;
BEGIN
  IF p_package_id IS NULL THEN RETURN p_submitted_amount; END IF;
  SELECT * INTO pkg FROM public.data_packages_config WHERE id=p_package_id AND tenant_id=p_tenant_id AND is_active;
  IF NOT FOUND OR pkg.provider_id IS DISTINCT FROM p_provider_id THEN
    RAISE EXCEPTION 'Package is unavailable in this workspace';
  END IF;
  IF p_discovery_id IS NOT NULL THEN
    IF NOT COALESCE(pkg.is_discovery_root,false) OR NOT EXISTS(
      SELECT 1 FROM public.ussd_package_discoveries d WHERE d.id=p_discovery_id AND d.tenant_id=p_tenant_id AND d.root_package_id=p_package_id
    ) THEN RAISE EXCEPTION 'Invalid package discovery'; END IF;
    RETURN p_submitted_amount;
  END IF;
  IF COALESCE(pkg.is_discovery_root,false) THEN RETURN p_submitted_amount; END IF;
  IF pkg.selling_price IS NULL OR pkg.selling_price <= 0 THEN RAISE EXCEPTION 'Invalid package price'; END IF;
  IF p_submitted_amount > 0 AND p_submitted_amount = ANY(COALESCE(pkg.secret_prices,ARRAY[]::numeric[])) THEN RETURN p_submitted_amount; END IF;
  RETURN pkg.selling_price;
END;
$$;
REVOKE ALL ON FUNCTION public.resolve_checkout_package_amount(uuid,uuid,uuid,numeric,uuid) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.resolve_checkout_package_amount(uuid,uuid,uuid,numeric,uuid) TO service_role;
CREATE OR REPLACE FUNCTION public.enforce_checkout_package_amount()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
BEGIN
  IF NEW.status='pending' AND NEW.package_id IS NOT NULL THEN
    NEW.expected_amount := public.resolve_checkout_package_amount(NEW.tenant_id,NEW.package_id,NEW.provider_id,NEW.expected_amount,NEW.discovery_id);
  END IF;
  RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION public.enforce_checkout_package_amount() FROM PUBLIC,anon,authenticated;
CREATE TRIGGER zz_enforce_checkout_package_amount BEFORE INSERT OR UPDATE ON public.pending_online_payments
FOR EACH ROW EXECUTE FUNCTION public.enforce_checkout_package_amount();