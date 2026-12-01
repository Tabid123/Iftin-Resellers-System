REVOKE ALL ON public.sms_otp_queue FROM anon, authenticated;

CREATE TABLE public.native_customer_sessions (
  tenant_id uuid NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
  phone text NOT NULL,
  code text NOT NULL,
  sent_at timestamptz NOT NULL DEFAULT now(),
  attempts integer NOT NULL DEFAULT 0,
  token uuid UNIQUE,
  session_expires timestamptz,
  PRIMARY KEY (tenant_id, phone)
);
ALTER TABLE public.native_customer_sessions ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.native_customer_sessions FROM anon, authenticated;

CREATE FUNCTION public.native_customer_otp(p_phone text) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
DECLARE
  tenant uuid := public.current_request_tenant_id();
  otp text := lpad(((('x' || left(gen_random_uuid()::text, 7))::bit(28)::integer) % 1000000)::text, 6, '0');
BEGIN
  IF tenant IS NULL OR p_phone IS NULL OR p_phone !~ '^[0-9]{9}$' THEN RETURN false; END IF;
  INSERT INTO public.native_customer_sessions (tenant_id, phone, code)
  VALUES (tenant, p_phone, otp)
  ON CONFLICT (tenant_id, phone) DO UPDATE
    SET code = excluded.code, sent_at = now(), attempts = 0
    WHERE native_customer_sessions.sent_at < now() - interval '60 seconds';
  IF NOT FOUND THEN RETURN false; END IF;
  INSERT INTO public.sms_otp_queue (phone_number, otp_code, status, provider)
  VALUES ('+252' || p_phone, otp, 'pending', CASE left(p_phone, 2)
    WHEN '62' THEN 'somtel' WHEN '68' THEN 'somnet' WHEN '71' THEN 'amtel'
    WHEN '64' THEN 'somlink' ELSE 'hormuud' END);
  RETURN true;
END $$;

CREATE FUNCTION public.native_customer_verify(p_phone text, p_code text) RETURNS uuid
LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
DECLARE
  tenant uuid := public.current_request_tenant_id();
  session_token uuid := gen_random_uuid();
BEGIN
  UPDATE public.native_customer_sessions SET attempts = attempts + 1
  WHERE tenant_id = tenant AND phone = p_phone AND attempts < 5
    AND sent_at > now() - interval '5 minutes' AND code <> '';
  IF NOT FOUND THEN RETURN NULL; END IF;
  UPDATE public.native_customer_sessions
  SET token = session_token, session_expires = now() + interval '30 days', code = ''
  WHERE tenant_id = tenant AND phone = p_phone AND code = p_code;
  IF NOT FOUND THEN RETURN NULL; END IF;
  RETURN session_token;
END $$;

CREATE FUNCTION public.native_customer_orders(p_token uuid) RETURNS jsonb
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = public AS $$
DECLARE
  tenant uuid := public.current_request_tenant_id();
  verified_phone text;
BEGIN
  SELECT phone INTO verified_phone FROM public.native_customer_sessions
  WHERE token = p_token AND tenant_id = tenant AND session_expires > now();
  IF NOT FOUND THEN RAISE EXCEPTION 'session_expired'; END IF;
  RETURN COALESCE((SELECT jsonb_agg(to_jsonb(orders) ORDER BY orders.created_at DESC)
    FROM public.get_customer_order_history(verified_phone, tenant) orders), '[]'::jsonb);
END $$;

REVOKE ALL ON FUNCTION public.native_customer_otp(text), public.native_customer_verify(text,text),
  public.native_customer_orders(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.native_customer_otp(text), public.native_customer_verify(text,text),
  public.native_customer_orders(uuid) TO anon, authenticated;
