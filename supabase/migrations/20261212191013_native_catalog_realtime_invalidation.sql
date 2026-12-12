CREATE SCHEMA IF NOT EXISTS native_catalog_internal;
REVOKE ALL ON SCHEMA native_catalog_internal FROM PUBLIC, anon, authenticated;
CREATE TABLE IF NOT EXISTS public.native_catalog_revisions (
  tenant_id uuid PRIMARY KEY,
  revision bigint NOT NULL DEFAULT 1
);
ALTER TABLE public.native_catalog_revisions ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.native_catalog_revisions FROM PUBLIC, anon, authenticated;
GRANT SELECT ON public.native_catalog_revisions TO anon, authenticated;
CREATE POLICY native_catalog_public_signal_read ON public.native_catalog_revisions
FOR SELECT TO anon, authenticated USING (true);
COMMENT ON TABLE public.native_catalog_revisions IS 'Public catalog invalidation only: no customer, payment, price or private tenant data.';
CREATE OR REPLACE FUNCTION native_catalog_internal.bump_revision()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE tid uuid;
BEGIN
  IF TG_TABLE_NAME = 'tenants' THEN
    IF TG_OP = 'UPDATE' AND (NEW.name,NEW.logo_url,NEW.primary_color,NEW.accent_color,NEW.support_phone) IS NOT DISTINCT FROM (OLD.name,OLD.logo_url,OLD.primary_color,OLD.accent_color,OLD.support_phone) THEN RETURN NEW; END IF;
    tid := NEW.id;
  ELSIF TG_OP = 'DELETE' THEN tid := OLD.tenant_id;
  ELSE tid := NEW.tenant_id;
  END IF;
  IF tid IS NOT NULL THEN
    INSERT INTO public.native_catalog_revisions(tenant_id,revision) VALUES(tid,1)
      ON CONFLICT (tenant_id) DO UPDATE SET revision = public.native_catalog_revisions.revision + 1;
  END IF;
  IF TG_OP = 'UPDATE' AND TG_TABLE_NAME <> 'tenants' AND OLD.tenant_id IS DISTINCT FROM NEW.tenant_id AND OLD.tenant_id IS NOT NULL THEN
    INSERT INTO public.native_catalog_revisions(tenant_id,revision) VALUES(OLD.tenant_id,1)
      ON CONFLICT (tenant_id) DO UPDATE SET revision = public.native_catalog_revisions.revision + 1;
  END IF;
  IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
  RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION native_catalog_internal.bump_revision() FROM PUBLIC,anon,authenticated;
DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['providers_config','data_packages_config','package_categories','payment_providers_config','banners_config','featured_packages','notifications','tenant_fab_contacts','tenant_shop_features'] LOOP
    EXECUTE format('CREATE TRIGGER native_catalog_revision_change AFTER INSERT OR UPDATE OR DELETE ON public.%I FOR EACH ROW EXECUTE FUNCTION native_catalog_internal.bump_revision()', t);
  END LOOP;
END $$;
CREATE TRIGGER native_catalog_brand_change AFTER INSERT OR UPDATE OF name,logo_url,primary_color,accent_color,support_phone ON public.tenants FOR EACH ROW EXECUTE FUNCTION native_catalog_internal.bump_revision();
INSERT INTO public.native_catalog_revisions(tenant_id) SELECT id FROM public.tenants ON CONFLICT DO NOTHING;
ALTER PUBLICATION supabase_realtime ADD TABLE public.native_catalog_revisions;
NOTIFY pgrst, 'reload schema';
