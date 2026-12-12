CREATE OR REPLACE FUNCTION native_catalog_internal.bump_revision()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE tid uuid;
BEGIN
  IF TG_TABLE_NAME = 'tenants' THEN
    IF TG_OP = 'UPDATE' THEN
      IF (NEW.name,NEW.logo_url,NEW.primary_color,NEW.accent_color,NEW.support_phone) IS NOT DISTINCT FROM (OLD.name,OLD.logo_url,OLD.primary_color,OLD.accent_color,OLD.support_phone) THEN RETURN NEW; END IF;
    END IF;
    tid := NEW.id;
  ELSIF TG_OP = 'DELETE' THEN tid := OLD.tenant_id;
  ELSE tid := NEW.tenant_id;
  END IF;
  IF tid IS NOT NULL THEN
    INSERT INTO public.native_catalog_revisions(tenant_id,revision) VALUES(tid,1)
      ON CONFLICT (tenant_id) DO UPDATE SET revision = public.native_catalog_revisions.revision + 1;
  END IF;
  IF TG_TABLE_NAME <> 'tenants' AND TG_OP = 'UPDATE' THEN
    IF OLD.tenant_id IS DISTINCT FROM NEW.tenant_id AND OLD.tenant_id IS NOT NULL THEN
      INSERT INTO public.native_catalog_revisions(tenant_id,revision) VALUES(OLD.tenant_id,1)
        ON CONFLICT (tenant_id) DO UPDATE SET revision = public.native_catalog_revisions.revision + 1;
    END IF;
  END IF;
  IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
  RETURN NEW;
END;
$$;
