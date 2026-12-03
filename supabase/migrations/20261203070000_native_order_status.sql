CREATE OR REPLACE FUNCTION public.get_native_order_status(p_ids uuid[], p_sender text)
RETURNS TABLE(id uuid, delivery_status text)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public AS $$
  SELECT o.id, coalesce(o.delivery_status::text, o.status::text)
  FROM public.orders o
  WHERE o.tenant_id = public.current_request_tenant_id()
    AND o.id = ANY(p_ids)
    AND cardinality(p_ids) BETWEEN 1 AND 50
    AND o.sender_phone = p_sender;
$$;
REVOKE ALL ON FUNCTION public.get_native_order_status(uuid[], text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.get_native_order_status(uuid[], text) TO anon, authenticated;
