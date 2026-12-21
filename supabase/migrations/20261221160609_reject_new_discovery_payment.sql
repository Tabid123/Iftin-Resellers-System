-- Retired discovery sessions cannot be used for a new checkout.
-- Existing pending/matched historical rows are still allowed to be reconciled.
CREATE OR REPLACE FUNCTION public.reject_new_discovery_payment()
RETURNS trigger LANGUAGE plpgsql SECURITY INVOKER SET search_path TO '' AS $$
BEGIN
  IF NEW.discovery_id IS NOT NULL THEN
    RAISE EXCEPTION 'Maamuus live discovery has been retired' USING ERRCODE = '23514';
  END IF;
  RETURN NEW;
END;
$$;
CREATE TRIGGER reject_new_discovery_payment
BEFORE INSERT ON public.pending_online_payments
FOR EACH ROW EXECUTE FUNCTION public.reject_new_discovery_payment();
