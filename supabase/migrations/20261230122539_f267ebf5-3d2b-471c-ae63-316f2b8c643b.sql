CREATE OR REPLACE FUNCTION public.iftin_bank_ingest(p_account text,p_tran text,p_payload jsonb) RETURNS jsonb LANGUAGE plpgsql SET search_path='' AS $$
DECLARE r public.iftin_bank_routes%rowtype; event_id uuid; previous public.iftin_bank_inbox%rowtype; event_state text;
BEGIN
 IF p_payload->>'AccNo' IS DISTINCT FROM p_account OR p_payload->>'TranNo' IS DISTINCT FROM p_tran OR coalesce(p_payload->>'DrCr','') NOT IN ('CR','DR') OR p_payload->>'CurrencyCode' IS DISTINCT FROM 'USD' THEN RAISE EXCEPTION 'Invalid transaction contract'; END IF;
 SELECT * INTO r FROM public.iftin_bank_routes WHERE bank_code='salaam' AND account_no=p_account AND enabled;
 event_state:=CASE WHEN r.id IS NULL THEN 'unmapped' WHEN p_payload->>'DrCr'='DR' THEN 'ignored' ELSE 'queued' END;
 INSERT INTO public.iftin_bank_inbox(bank_code,account_no,tran_no,payload,route_id,tenant_id,standalone_key,state)
 VALUES('salaam',p_account,p_tran,p_payload,r.id,r.tenant_id,r.standalone_key,event_state)
 ON CONFLICT(bank_code,account_no,tran_no) DO NOTHING RETURNING id INTO event_id;
 IF event_id IS NULL THEN
  SELECT * INTO previous FROM public.iftin_bank_inbox WHERE bank_code='salaam' AND account_no=p_account AND tran_no=p_tran;
  IF previous.payload IS DISTINCT FROM p_payload THEN RETURN jsonb_build_object('state','conflict','duplicate',true); END IF;
  RETURN jsonb_build_object('state',previous.state,'duplicate',true);
 END IF;
 RETURN jsonb_build_object('state',event_state,'duplicate',false);
END; $$;