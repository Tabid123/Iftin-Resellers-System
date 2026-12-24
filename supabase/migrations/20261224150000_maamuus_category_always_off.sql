-- Maamuus category: always OFF, for every tenant and every new tenant.
--
-- Cause: 20260912123000 added the Maamuus category to the master template
-- with is_active = true, and apply_master_template_to_tenant copies
-- is_active verbatim. PR #163 / 20261224140000 deactivated the Maamuus
-- discovery-root *packages*, but the Maamuus *category* itself stayed
-- active, so every newly created reseller still got an active (empty)
-- Maamuus category.
--
-- Fix:
-- 1. Deactivate the Maamuus category in the master template, so new
--    tenants are created with it OFF.
-- 2. Deactivate the Maamuus category for all existing tenants.
-- 3. Guard triggers: any insert/update that would activate a Maamuus
--    category (template clone, tenant seed, admin toggle) stores it
--    inactive instead, so it can never come back ON by accident.
-- Prepared/fixed-price packages in other categories are untouched.

UPDATE private.master_template_categories
SET is_active = false
WHERE lower(btrim(category_name)) = 'maamuus'
  AND is_active IS DISTINCT FROM false;

UPDATE public.package_categories
SET is_active = false
WHERE lower(btrim(category_name)) = 'maamuus'
  AND is_active IS DISTINCT FROM false;

CREATE OR REPLACE FUNCTION public.force_maamuus_category_inactive()
RETURNS trigger LANGUAGE plpgsql SECURITY INVOKER SET search_path TO '' AS $$
BEGIN
  IF lower(btrim(NEW.category_name)) = 'maamuus' THEN
    NEW.is_active := false;
  END IF;
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS force_maamuus_category_inactive ON public.package_categories;
CREATE TRIGGER force_maamuus_category_inactive
BEFORE INSERT OR UPDATE OF is_active, category_name
ON public.package_categories
FOR EACH ROW EXECUTE FUNCTION public.force_maamuus_category_inactive();

DROP TRIGGER IF EXISTS force_maamuus_category_inactive ON private.master_template_categories;
CREATE TRIGGER force_maamuus_category_inactive
BEFORE INSERT OR UPDATE OF is_active, category_name
ON private.master_template_categories
FOR EACH ROW EXECUTE FUNCTION public.force_maamuus_category_inactive();
