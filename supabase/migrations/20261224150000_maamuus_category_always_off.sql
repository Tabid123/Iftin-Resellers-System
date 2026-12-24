-- Maamuus category: OFF for tenants created from now on only.
--
-- Saabir correction (2026-12-24): existing tenants must NOT be turned
-- off. They keep their current Maamuus state and may turn it on.
--
-- Cause: 20260912123000 added the Maamuus category to the master template
-- with is_active = true, and apply_master_template_to_tenant copies
-- is_active verbatim, so every newly created reseller got an active
-- (empty) Maamuus category.
--
-- Fix:
-- 1. Deactivate the Maamuus category in the master template only, so
--    new tenants are created with it OFF.
-- 2. Guard trigger on package_categories INSERT only (template clone /
--    new-tenant seed path): a newly inserted Maamuus category is stored
--    inactive. UPDATE is deliberately not guarded, so an existing
--    tenant can turn its Maamuus category back ON.
-- 3. Guard on the master template (insert/update) so the template
--    source itself stays OFF for future clones.
-- Existing tenant rows in public.package_categories are not touched.

UPDATE private.master_template_categories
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
BEFORE INSERT
ON public.package_categories
FOR EACH ROW EXECUTE FUNCTION public.force_maamuus_category_inactive();

DROP TRIGGER IF EXISTS force_maamuus_category_inactive ON private.master_template_categories;
CREATE TRIGGER force_maamuus_category_inactive
BEFORE INSERT OR UPDATE OF is_active, category_name
ON private.master_template_categories
FOR EACH ROW EXECUTE FUNCTION public.force_maamuus_category_inactive();
