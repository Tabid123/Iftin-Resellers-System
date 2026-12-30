CREATE OR REPLACE FUNCTION public.iftin_bank_parse_narration(p_narration text) RETURNS jsonb LANGUAGE plpgsql IMMUTABLE SET search_path='' AS $$
DECLARE parts text[]; candidate text; receiver text; sender text; n integer:=0; segment text;
BEGIN
 IF p_narration IS NULL OR length(p_narration)>4096 THEN RETURN jsonb_build_object('receiver',null,'sender',null,'reason','invalid_narration'); END IF;
 parts:=regexp_match(p_narration,'^(.*)#\s*By\s*:\s*((?:\+?252|0)?[0-9]{9})\s*(#REF\s*:\s*[0-9]+\s*)?$','i');
 IF parts IS NULL THEN RETURN jsonb_build_object('receiver',null,'sender',null,'reason','invalid_narration'); END IF;
 sender:=right(parts[2],9);
 FOREACH segment IN ARRAY string_to_array(parts[1],'#') LOOP
  candidate:=btrim(segment);
  IF candidate ~ '^(\+?252|0)?[0-9]{9}$' THEN n:=n+1; receiver:=right(candidate,9); END IF;
 END LOOP;
 IF n<>1 THEN RETURN jsonb_build_object('receiver',null,'sender',sender,'reason','ambiguous_or_missing_receiver'); END IF;
 RETURN jsonb_build_object('receiver',receiver,'sender',sender,'reason',null);
END; $$;
CREATE OR REPLACE FUNCTION public.iftin_bank_ingest(p_account text,p_tran text,p_payload jsonb) RETURNS jsonb LANGUAGE plpgsql SET search_path='' AS $$
DECLARE r public.iftin_bank_routes%rowtype; event_id uuid; previous public.iftin_bank_inbox%rowtype; event_state text; parsed jsonb;
BEGIN
 IF p_payload->>'AccNo' IS DISTINCT FROM p_account OR p_payload->>'TranNo' IS DISTINCT FROM p_tran OR coalesce(p_payload->>'DrCr','') NOT IN ('CR','DR') OR p_payload->>'CurrencyCode' IS DISTINCT FROM 'USD' THEN RAISE EXCEPTION 'Invalid transaction contract'; END IF;
 SELECT * INTO r FROM public.iftin_bank_routes WHERE bank_code='salaam' AND account_no=p_account AND enabled;
 parsed:=public.iftin_bank_parse_narration(p_payload->>'Narration');
 event_state:=CASE WHEN r.id IS NULL THEN 'unmapped' WHEN p_payload->>'DrCr'='DR' THEN 'ignored' ELSE 'queued' END;
 INSERT INTO public.iftin_bank_inbox(bank_code,account_no,tran_no,payload,route_id,tenant_id,standalone_key,state,parsed_receiver_phone,parsed_sender_phone,narration_issue)
 VALUES('salaam',p_account,p_tran,p_payload,r.id,r.tenant_id,r.standalone_key,event_state,parsed->>'receiver',parsed->>'sender',CASE WHEN p_payload->>'DrCr'='CR' THEN parsed->>'reason' END)
 ON CONFLICT(bank_code,account_no,tran_no) DO NOTHING RETURNING id INTO event_id;
 IF event_id IS NULL THEN
  SELECT * INTO previous FROM public.iftin_bank_inbox WHERE bank_code='salaam' AND account_no=p_account AND tran_no=p_tran;
  IF previous.payload IS DISTINCT FROM p_payload THEN RETURN jsonb_build_object('state','conflict','duplicate',true); END IF;
  RETURN jsonb_build_object('state',previous.state,'duplicate',true);
 END IF;
 RETURN jsonb_build_object('state',event_state,'duplicate',false);
END; $$;
CREATE OR REPLACE FUNCTION public.iftin_bank_claim(p_account text,p_tran text) RETURNS jsonb LANGUAGE plpgsql SET search_path='' AS $$
DECLARE e public.iftin_bank_inbox%rowtype; r public.iftin_bank_routes%rowtype;
BEGIN
 SELECT * INTO e FROM public.iftin_bank_inbox WHERE bank_code='salaam' AND account_no=p_account AND tran_no=p_tran FOR UPDATE;
 IF NOT FOUND THEN RETURN jsonb_build_object('state','missing'); END IF;
 IF e.state NOT IN ('queued','failed') THEN RETURN jsonb_build_object('state',e.state); END IF;
 SELECT * INTO r FROM public.iftin_bank_routes WHERE id=e.route_id AND enabled AND bank_code=e.bank_code AND account_no=e.account_no FOR SHARE;
 IF r.id IS NULL OR r.tenant_id IS DISTINCT FROM e.tenant_id OR r.standalone_key IS DISTINCT FROM e.standalone_key THEN
  UPDATE public.iftin_bank_inbox SET state='review',delivery_note='Route disabled or changed' WHERE id=e.id;
  RETURN jsonb_build_object('state','review');
 END IF;
 UPDATE public.iftin_bank_inbox SET state='processing',attempt_id=gen_random_uuid(),attempted_at=now(),delivery_note=null WHERE id=e.id RETURNING * INTO e;
 RETURN jsonb_build_object('state','processing','id',e.id,'attempt_id',e.attempt_id,'tenant_id',e.tenant_id,'standalone_key',e.standalone_key,'payload',e.payload);
END; $$;
CREATE OR REPLACE FUNCTION public.iftin_bank_deliver_tenant(p_id uuid,p_attempt uuid) RETURNS text LANGUAGE plpgsql SET search_path='' AS $$
DECLARE e public.iftin_bank_inbox%rowtype; r public.iftin_bank_routes%rowtype; b public.bank_transactions%rowtype; inserted uuid; parsed jsonb;
BEGIN
 SELECT * INTO e FROM public.iftin_bank_inbox WHERE id=p_id AND attempt_id=p_attempt AND state='processing' FOR UPDATE;
 IF NOT FOUND OR e.tenant_id IS NULL OR e.standalone_key IS NOT NULL THEN RETURN 'review'; END IF;
 SELECT * INTO r FROM public.iftin_bank_routes WHERE id=e.route_id AND enabled AND tenant_id=e.tenant_id AND account_no=e.account_no AND bank_code=e.bank_code FOR SHARE;
 IF NOT FOUND THEN UPDATE public.iftin_bank_inbox SET state='review',delivery_note='Tenant route disabled or changed' WHERE id=e.id; RETURN 'review'; END IF;
 IF e.payload->>'DrCr' IS DISTINCT FROM 'CR' OR e.payload->>'CurrencyCode' IS DISTINCT FROM 'USD' OR e.payload->>'AccNo' IS DISTINCT FROM e.account_no THEN
  UPDATE public.iftin_bank_inbox SET state='review',delivery_note='Receipt validation failed' WHERE id=e.id; RETURN 'review';
 END IF;
 parsed:=public.iftin_bank_parse_narration(e.payload->>'Narration');
 INSERT INTO public.bank_transactions(tenant_id,tran_no,acc_no,tran_amt,currency_code,dr_cr,narration,customer_name,raw_payload,parsed_sender_phone,parsed_receiver_phone,match_status,match_notes)
 VALUES(e.tenant_id,e.tran_no,e.account_no,(e.payload->>'TranAmt')::numeric,'USD','cr',e.payload->>'Narration',e.payload->>'CustomerName',e.payload,parsed->>'sender',parsed->>'receiver','unmatched',
  CASE WHEN parsed->>'reason' IS NOT NULL THEN 'Faahfaahinta waa maran ama lambarka qaataha ma saxna ('||(parsed->>'reason')||')' ELSE 'Gateway receipt; awaiting tenant-scoped payment matching' END)
 ON CONFLICT(tran_no) DO NOTHING RETURNING id INTO inserted;
 IF inserted IS NULL THEN
  SELECT * INTO b FROM public.bank_transactions WHERE tran_no=e.tran_no;
  IF b.tenant_id IS DISTINCT FROM e.tenant_id OR b.acc_no IS DISTINCT FROM e.account_no OR b.tran_amt IS DISTINCT FROM (e.payload->>'TranAmt')::numeric OR upper(coalesce(b.currency_code,''))<>'USD' OR lower(coalesce(b.dr_cr,''))<>'cr' OR b.narration IS DISTINCT FROM (e.payload->>'Narration') THEN
   UPDATE public.iftin_bank_inbox SET state='review',delivery_note='Existing transaction differs; no duplicate receipt' WHERE id=e.id; RETURN 'review';
  END IF;
 END IF;
 UPDATE public.iftin_bank_inbox SET state='delivered',delivery_note='Tenant receipt recorded; package delivery not asserted' WHERE id=e.id;
 RETURN 'delivered';
END; $$;
CREATE OR REPLACE FUNCTION public.list_unmatched_bank_receipts(p_start timestamptz DEFAULT NULL,p_limit integer DEFAULT 50,p_offset integer DEFAULT 0,p_platform boolean DEFAULT false) RETURNS jsonb LANGUAGE plpgsql SECURITY INVOKER SET search_path='' AS $$
DECLARE tid uuid; result jsonb;
BEGIN
 IF p_platform THEN
  IF NOT public.is_super_admin() THEN RAISE EXCEPTION 'Unauthorized'; END IF;
 ELSE
  tid:=public.effective_tenant_id();
  IF tid IS NULL THEN RAISE EXCEPTION 'Unauthorized'; END IF;
 END IF;
 WITH receipts AS (
  SELECT 'gateway:'||i.id AS id,r.app_name AS app,i.account_no AS account,i.tran_no,i.received_at AS created_at,i.parsed_sender_phone AS sender_phone,i.parsed_receiver_phone AS receiver_phone,i.payload->>'TranAmt' AS amount,i.payload->>'Narration' AS narration,i.narration_issue AS reason
  FROM public.iftin_bank_inbox i LEFT JOIN public.iftin_bank_routes r ON r.id=i.route_id
  WHERE p_platform AND i.narration_issue IS NOT NULL AND i.state NOT IN ('unmapped','ignored') AND (p_start IS NULL OR i.received_at>=p_start)
  UNION ALL
  SELECT 'bank:'||b.id,NULL,b.acc_no,b.tran_no,b.created_at,b.parsed_sender_phone,b.parsed_receiver_phone,b.tran_amt::text,b.narration,b.match_notes
  FROM public.bank_transactions b WHERE NOT p_platform AND b.tenant_id=tid AND b.match_status='unmatched' AND (p_start IS NULL OR b.created_at>=p_start)
 ), page AS (SELECT * FROM receipts ORDER BY created_at DESC,id LIMIT least(greatest(p_limit,1),100) OFFSET greatest(p_offset,0))
 SELECT jsonb_build_object('total',(SELECT count(*) FROM receipts),'receipts',coalesce((SELECT jsonb_agg(to_jsonb(page) ORDER BY created_at DESC,id) FROM page),'[]'::jsonb)) INTO result;
 RETURN result;
END; $$;
ALTER POLICY iftin_bank_inbox_super_read ON public.iftin_bank_inbox USING ((SELECT public.is_super_admin()));
DROP INDEX IF EXISTS public.iftin_bank_unmatched_tenant_idx;
CREATE INDEX IF NOT EXISTS iftin_bank_inbox_issue_idx ON public.iftin_bank_inbox(received_at DESC) WHERE narration_issue IS NOT NULL;