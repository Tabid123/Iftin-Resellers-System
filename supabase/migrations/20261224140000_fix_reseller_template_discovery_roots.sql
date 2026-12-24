-- Fix new-reseller creation failing with:
--   new row for relation "data_packages_config" violates check constraint
--   "no_active_live_discovery_roots"
--
-- Cause: 20261221160248 retired Maamuus live discovery and added that
-- constraint, deactivating discovery roots in data_packages_config. But the
-- master template (xog-dhameystiran-iftin) still holds its three *212*
-- Maamuus discovery roots as is_active = true, and
-- apply_master_template_to_tenant copies is_active/is_discovery_root
-- verbatim, so cloning the template into a new tenant always violated the
-- constraint and the whole reseller creation rolled back.
--
-- Fix, keeping live discovery retired:
-- 1. Deactivate discovery roots in the master template, so new tenants get
--    them inactive (prepared Maamuus packages are unaffected).
-- 2. Mirror the constraint on the template table so a root cannot be
--    re-activated there and silently break tenant creation again.
-- 3. Guard trigger on data_packages_config: any insert/update that would
--    activate a discovery root (template clone, tenant-to-tenant seed, admin
--    toggle) stores it inactive instead of failing the whole operation.
--    The existing check constraint remains as a backstop.

UPDATE private.master_template_packages
SET is_active = false
WHERE is_discovery_root IS TRUE AND is_active IS DISTINCT FROM false;

DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conname = 'master_template_no_active_discovery_roots'
      AND conrelid = 'private.master_template_packages'::regclass
  ) THEN
    ALTER TABLE private.master_template_packages
    ADD CONSTRAINT master_template_no_active_discovery_roots
    CHECK (is_discovery_root IS DISTINCT FROM true OR is_active IS FALSE);
  END IF;
END $$;

CREATE OR REPLACE FUNCTION public.force_discovery_root_inactive()
RETURNS trigger LANGUAGE plpgsql SECURITY INVOKER SET search_path TO '' AS $$
BEGIN
  IF NEW.is_discovery_root IS TRUE THEN
    NEW.is_active := false;
  END IF;
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS force_discovery_root_inactive ON public.data_packages_config;
CREATE TRIGGER force_discovery_root_inactive
BEFORE INSERT OR UPDATE OF is_active, is_discovery_root
ON public.data_packages_config
FOR EACH ROW EXECUTE FUNCTION public.force_discovery_root_inactive();
