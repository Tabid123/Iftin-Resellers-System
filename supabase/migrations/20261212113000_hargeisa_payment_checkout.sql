-- Reuse the existing production Kaafiye checkout functions without widening their privileges.
CREATE OR REPLACE FUNCTION public.start_hargeisa_payment_checkout(p_package uuid, p_payment uuid, p_sender text, p_receiver text, p_customer text, p_price numeric)
RETURNS text
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path TO ''
AS $function$
BEGIN
  CASE left(coalesce(p_sender,''), 2)
    WHEN '63' THEN RETURN public.start_kaafiye_zaad_checkout(p_package,p_payment,p_sender,p_receiver,p_customer,p_price);
    WHEN '65' THEN RETURN public.start_kaafiye_edahab_checkout(p_package,p_payment,p_sender,p_receiver,p_customer,p_price);
    ELSE RAISE EXCEPTION 'Hubi lambarrada lacagta iyo xirmada';
  END CASE;
END;
$function$;
REVOKE ALL ON FUNCTION public.start_hargeisa_payment_checkout(uuid,uuid,text,text,text,numeric) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.start_hargeisa_payment_checkout(uuid,uuid,text,text,text,numeric) TO anon,authenticated;
NOTIFY pgrst, 'reload schema';
