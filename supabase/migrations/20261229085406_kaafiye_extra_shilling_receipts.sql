-- Kaafiye incoming SLSH formats; pure parser, no payment side effects.
CREATE OR REPLACE FUNCTION public.parse_kaafiye_extra_shilling(p_sender text,p_slot integer,p_body text)
RETURNS jsonb LANGUAGE plpgsql IMMUTABLE SET search_path='' AS $$
DECLARE parts text[]; ref text; source text; provider text;
BEGIN
 IF p_sender='222' AND p_slot=1 THEN
   parts:=regexp_match(btrim(p_body),
     '^\[-ZAAD SERVICES-\][[:space:]]*SLSH[[:space:]]*([0-9]{1,3}(?:,[0-9]{3})+|[0-9]{1,12})[[:space:]]+ayaad[[:space:]]+ka[[:space:]]*heshay[[:space:]]+[^()]{1,140}\([[:space:]]*(?:\+?252|0)?(67[0-9]{7})[[:space:]]*\)[[:space:]]+via[[:space:]]+Soltelco[[:space:]]*,[[:space:]]*Hadhaagaagu waa[[:space:]]+SLSH[[:space:]]*([0-9,]+(?:\.[0-9]+)?)',
     'i');
   IF parts IS NULL THEN RETURN NULL; END IF;
   -- No carrier reference: same sender, amount and resulting balance count once, regardless of promotional footer.
   ref:='soltelco:'||encode(sha256(convert_to(parts[2]||'|'||replace(parts[1],',','')::numeric::text||'|'||replace(parts[3],',','')::numeric::text,'UTF8')),'hex');
   source:='soltelco'; provider:='Zaad';
 ELSIF lower(p_sender)='edahab-shl' AND p_slot=2 THEN
   parts:=regexp_match(btrim(p_body),
     '^([0-9]{1,3}(?:,[0-9]{3})+|[0-9]{1,12})[[:space:]]+Shilling[[:space:]]+You received from[[:space:]]+[^()]{1,140}\([[:space:]]*(?:\+?252|0)?(65[0-9]{7})[[:space:]]*\)\.[[:space:]]+Txn Id[[:space:]]*:[[:space:]]*(PP[0-9]+\.[0-9]+\.[0-9]+)\.[[:space:]]+Your new balance is[[:space:]]*:[[:space:]]*[0-9,]+(?:\.[0-9]+)?[[:space:]]+Shilling',
     'i');
   IF parts IS NULL OR position('[EDAHAB SERVICE-SHILLING]' in upper(p_body))=0 THEN RETURN NULL; END IF;
   ref:='edahab:'||upper(parts[3]); source:='edahab'; provider:='eDahab';
 ELSE RETURN NULL;
 END IF;
 IF replace(parts[1],',','')::numeric<=0 THEN RETURN NULL; END IF;
 RETURN jsonb_build_object('reference',ref,'amount',replace(parts[1],',','')::numeric,
   'sender_phone',parts[2],'currency','SLSH','format',source,'payment_provider',provider);
END $$;
REVOKE ALL ON FUNCTION public.parse_kaafiye_extra_shilling(text,integer,text) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION public.parse_kaafiye_extra_shilling(text,integer,text) TO service_role,authenticated;

CREATE OR REPLACE FUNCTION public.classify_kaafiye_zaad_sms()
 RETURNS trigger
 LANGUAGE plpgsql
 SET search_path TO ''
AS $function$
declare
  parts text[];
begin
  -- SMS recognition is diagnostic only. It must never credit a payment.
  new.zaad_shilling_candidate := null;
  if new.sms_type = 'incoming' and exists(select 1 from public.tenants t where t.id=new.tenant_id and t.slug='kaafiye-market') then
    new.zaad_shilling_candidate := public.parse_kaafiye_extra_shilling(new.sms_sender,new.sim_slot,new.sms_body);
    if new.zaad_shilling_candidate is not null then
      new.tx_id := new.zaad_shilling_candidate->>'reference';
      new.counterpart_phone := new.zaad_shilling_candidate->>'sender_phone';
      new.amount := (new.zaad_shilling_candidate->>'amount')::numeric;
      return new;
    end if;
  end if;
  if new.sms_type is distinct from 'incoming'
     or position('ZAAD SHILLING' in upper(coalesce(new.sms_body, ''))) = 0 then
    return new;
  end if;
  if not exists (select 1 from public.tenants t where t.id = new.tenant_id and t.slug = 'kaafiye-market') then
    return new;
  end if;
  parts := regexp_match(new.sms_body,
    'ZAAD SHILLING[-\[\]]*[[:space:]]+Ref:[[:space:]]*([0-9]{5,30})[[:space:]]+confirmed\.[[:space:]]+SLSH[[:space:]]*([0-9]{1,3}(?:,[0-9]{3})+|[0-9]{1,12})[[:space:]]+Received from[[:space:]]+[^()]{1,140}\((6[0-9]{8})\)',
    'i');
  if parts is null then
    parts := regexp_match(new.sms_body,
      'ZAAD SHILLING[^[:alnum:]]{1,16}Tix:[[:space:]]*([0-9]{5,30}),[[:space:]]*Waxaad[[:space:]]+SLSH[[:space:]]*([0-9]{1,3}(?:,[0-9]{3})+|[0-9]{1,12})[[:space:]]+ka[[:space:]]+heshay[[:space:]]+[^()]{1,140}\((6[0-9]{8})\)', 'i');
  end if;
  if parts is not null and replace(parts[2], ',', '')::numeric > 0 then
    new.zaad_shilling_candidate := jsonb_build_object(
      'reference', parts[1], 'amount', replace(parts[2], ',', '')::numeric, 'sender_phone', parts[3], 'currency', 'SLSH');
  end if;
  if new.zaad_shilling_candidate is not null then
    new.tx_id := coalesce(nullif(new.tx_id,''),new.zaad_shilling_candidate->>'reference');
    new.counterpart_phone := coalesce(nullif(new.counterpart_phone,''),new.zaad_shilling_candidate->>'sender_phone');
  end if;
  return new;
end;
$function$;
CREATE OR REPLACE FUNCTION public.log_kaafiye_zaad_receipt()
 RETURNS trigger
 LANGUAGE plpgsql
 SET search_path TO ''
AS $function$
declare
  candidate jsonb:=new.zaad_shilling_candidate;
  ref text:=candidate->>'reference';
  existing_order uuid;
begin
  -- New formats are diagnostic until authenticated fulfilment verifies the raw SMS.
  if candidate->>'format' is not null then return new; end if;
  if ref is null or new.sms_sender is distinct from '222'
     or new.sms_type is distinct from 'incoming'
     or not exists(select 1 from public.tenants where id=new.tenant_id and slug='kaafiye-market')
  then return new; end if;
  perform pg_advisory_xact_lock(hashtextextended(new.tenant_id::text||ref,0));
  if exists(select 1 from public.payment_receipts where tenant_id=new.tenant_id and tx_id=ref) then return new; end if;
  select id into existing_order from public.orders where tenant_id=new.tenant_id and tx_id=ref limit 1;
  insert into public.payment_receipts(tenant_id,sender_phone,amount,receiver_sim,sms_body,tx_id,status,matched_order_id,matching_strategy,created_at)
  values(new.tenant_id,candidate->>'sender_phone',(candidate->>'amount')::numeric,new.sim_number,new.sms_body,ref,case when existing_order is null then 'pending' else 'matched' end,existing_order,'zaad_shilling',new.created_at);

  -- Match a newly received SMS in the same transaction. Reuse the existing
  -- authenticated RPC and its exact-match and transaction-reference safeguards.
  -- No replay of historical receipts and no expansion of agent privileges.
  if existing_order is null and TG_OP='INSERT'
     and new.tx_id=ref
     and new.received_at between now()-interval '10 minutes' and now()+interval '1 minute'
     and auth.uid() is not null
     and exists(select 1 from public.tenant_members where tenant_id=new.tenant_id and user_id=auth.uid() and role in ('owner','admin'))
     and exists(select 1 from public.android_devices where tenant_id=new.tenant_id and device_id=new.device_id and archived_at is null and is_active)
  then
    begin
      perform public.fulfil_kaafiye_zaad(new.device_id,new.sms_body,ref);
    exception when others then
      -- Preserve the receipt for the existing authenticated agent retry.
      -- The failed matching subtransaction cannot leave a partial order.
      raise warning 'Kaafiye immediate matching deferred (SQLSTATE %)', SQLSTATE;
    end;
  end if;
  return new;
end $function$;
CREATE OR REPLACE FUNCTION public.fulfil_kaafiye_zaad(p_device text, p_body text, p_ref text)
 RETURNS text
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
declare t uuid; r public.payment_receipts%rowtype; pay public.pending_online_payments%rowtype; reg public.offline_registrations%rowtype; pkg public.data_packages_config%rowtype; rule public.delivery_instructions%rowtype; oid uuid; receiver text; target uuid; network uuid; cnt int; received timestamptz; slot int; extra public.sms_logs%rowtype; provider text := 'Zaad'; extra_format text;
begin
 select id into strict t from public.tenants where slug='kaafiye-market';
 if not exists(select 1 from public.tenant_members where tenant_id=t and user_id=auth.uid() and role in ('owner','admin')) then raise exception 'Unauthorized'; end if;
 if not exists(select 1 from public.android_devices where tenant_id=t and device_id=p_device and archived_at is null and is_active) then raise exception 'Unknown device'; end if;
 perform pg_advisory_xact_lock(hashtextextended(t::text||p_ref,0));
 -- New formats require authenticated owner/admin, active device and exact raw message.
 select * into extra from public.sms_logs s
 where s.tenant_id=t and s.device_id=p_device and s.sms_type='incoming'
 and s.tx_id=p_ref and s.sms_body=p_body
 and s.zaad_shilling_candidate->>'format' in ('soltelco','edahab')
 and s.zaad_shilling_candidate=public.parse_kaafiye_extra_shilling(s.sms_sender,s.sim_slot,s.sms_body)
 order by s.received_at limit 1;
 if found then
   extra_format:=extra.zaad_shilling_candidate->>'format';
   provider:=extra.zaad_shilling_candidate->>'payment_provider';
   if extra.received_at not between now()-interval '10 minutes' and now()+interval '1 minute' then return 'review'; end if;
   if not exists(select 1 from public.android_devices d where d.device_id=p_device and d.tenant_id=t and d.is_active and d.archived_at is null
      and ((extra_format='soltelco' and d.sim1_enabled and lower(d.sim1_provider)='telesom') or (extra_format='edahab' and d.sim2_enabled and lower(d.sim2_provider)='somtel'))) then return 'review'; end if;
   if not exists(select 1 from public.payment_receipts where tenant_id=t and tx_id=p_ref)
      and not exists(select 1 from public.orders where tx_id=p_ref) then
     insert into public.payment_receipts(tenant_id,sender_phone,amount,receiver_sim,sms_body,tx_id,status,matching_strategy,created_at)
     values(t,extra.zaad_shilling_candidate->>'sender_phone',(extra.zaad_shilling_candidate->>'amount')::numeric,extra.sim_number,extra.sms_body,p_ref,'pending','zaad_shilling',extra.received_at);
   end if;
 end if;
 select * into r from public.payment_receipts where tenant_id=t and tx_id=p_ref and matching_strategy='zaad_shilling' for update;
 if not found then return 'awaiting_log'; end if;
 if r.matched_order_id is not null or exists(select 1 from public.orders where tenant_id=t and tx_id=p_ref) then return 'already_matched'; end if;
 select s.received_at into received from public.sms_logs s where s.tenant_id=t and s.device_id=p_device and ((extra_format is null and s.sms_sender='222' and s.zaad_shilling_candidate->>'format' is null) or (extra_format is not null and s.id=extra.id)) and s.sms_type='incoming' and s.tx_id=p_ref and s.sms_body=r.sms_body and starts_with(p_body,s.sms_body) and s.zaad_shilling_candidate->>'sender_phone'=r.sender_phone and (s.zaad_shilling_candidate->>'amount')::numeric=r.amount order by s.received_at limit 1;
 if received is null then return 'awaiting_log'; end if;
 if r.status not in ('pending','unmatched') then return 'review'; end if;
 <<matching>>
 begin
 if received < now()-interval '1 day' then exit matching; end if;
 perform pg_advisory_xact_lock(hashtextextended(t::text||r.sender_phone,1));
 select count(*) into cnt from public.pending_online_payments where tenant_id=t and sender_phone=r.sender_phone and lower(payment_provider)=lower(provider) and expected_amount=r.amount and status='pending' and created_at between received-interval '10 minutes' and received;
 if cnt>1 then exit matching; end if;
 if cnt=1 then
 select * into strict pay from public.pending_online_payments where tenant_id=t and sender_phone=r.sender_phone and lower(payment_provider)=lower(provider) and expected_amount=r.amount and status='pending' and created_at between received-interval '10 minutes' and received for update;
 receiver:=pay.receiver_phone; target:=pay.package_id; network:=pay.provider_id;
 else
 -- A recent checkout with a different amount must not fall back to offline.
 if extra_format is not null and exists(select 1 from public.pending_online_payments where tenant_id=t and sender_phone=r.sender_phone and lower(payment_provider)=lower(provider) and status='pending' and created_at between received-interval '10 minutes' and received) then exit matching; end if;
 select * into strict reg from public.offline_registrations where tenant_id=t and is_active and sender_phone=r.sender_phone and created_at<=received;
 receiver:=reg.receiver_phone; target:=nullif(reg.package_id::text,'')::uuid; network:=reg.provider_id::uuid;
 end if;
 if receiver !~ '^65[0-9]{7}$' then exit matching; end if;
 select p.* into strict pkg from public.data_packages_config p join public.providers_config v on v.id=p.provider_id and v.tenant_id=t and v.is_active and lower(v.provider_name)='somtel' join public.package_categories c on c.id=p.category_id and c.tenant_id=t and c.is_active where p.tenant_id=t and p.provider_id=network and p.is_active and (p.selling_price=r.amount or r.amount=any(p.secret_prices)) and p.cost_price>0 and (target is null or p.id=target);
 select * into strict rule from public.delivery_instructions where tenant_id=t and provider_id=network and category_id=pkg.category_id and package_id is null and order_id is null and nullif(sim_password,'') is not null;
 select case when lower(sim2_provider)='somtel' and sim2_enabled then 1 when lower(sim1_provider)='somtel' and sim1_enabled then 0 end into slot from public.android_devices where tenant_id=t and device_id=p_device and archived_at is null;
 if slot is null then exit matching; end if;
 insert into public.orders(tenant_id,customer_phone,sender_phone,receiver_phone,package_id,provider_id,package_name,data_amount,selling_price,cost_price,payment_source,status,delivery_status,source,tx_id) values(t,coalesce(nullif(pay.verified_phone,''),r.sender_phone),r.sender_phone,receiver,pkg.id,network,pkg.package_name,pkg.data_amount,r.amount,pkg.cost_price,provider,'completed','pending',case when pay.id is null then 'offline' else 'web' end,p_ref) returning id into oid;
 insert into public.delivery_queue(tenant_id,order_id,provider_name,receiver_phone,ussd_code,status,sim_slot) values(t,oid,'somtel',receiver,replace(replace(replace(rule.code_template,'{receiver_phone}',receiver),'{cost_price}',trunc(pkg.cost_price*100)::text),'{sim_password}',rule.sim_password),'pending',slot);
 update public.payment_receipts set matched_order_id=oid,status='matched',processed_at=now() where id=r.id;
 update public.pending_online_payments set status='matched',matched_at=now() where id=pay.id;
 if pay.id is not null then perform public.link_native_fcm_checkout(pay.id,oid); end if;
 return 'queued';
exception when no_data_found or too_many_rows then
   null; -- No unique registration, package or delivery rule.
 end matching;
 update public.payment_receipts set status='unmatched', processed_at=now()
 where id=r.id and status='pending';
 return 'review';
end $function$;
REVOKE ALL ON FUNCTION public.fulfil_kaafiye_zaad(text,text,text) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION public.fulfil_kaafiye_zaad(text,text,text) TO authenticated;

-- Migration self-test: pure parser only; never create real orders or replay SMS.
DO $$
DECLARE s text := '[-ZAAD SERVICES-] SLSH1,500 ayaad kaheshay Example (252670000123) via Soltelco , Hadhaagaagu waa SLSH371,295.6'; e text := '5,199 Shilling You received from Example (650000123). Txn Id : PP12345.2312.12345. Your new balance is : 6,878 Shilling. [eDahab Service-Shilling]'; a jsonb; b jsonb;
BEGIN
 a:=public.parse_kaafiye_extra_shilling('222',1,s);
 b:=public.parse_kaafiye_extra_shilling('eDahab-SHL',2,e);
 IF a IS NULL OR a->>'sender_phone' <> '670000123' OR (a->>'amount')::numeric<>1500 THEN RAISE EXCEPTION 'Soltelco parser test failed'; END IF;
 IF b IS NULL OR b->>'sender_phone' <> '650000123' OR (b->>'amount')::numeric<>5199 OR b->>'reference'<>'edahab:PP12345.2312.12345' THEN RAISE EXCEPTION 'eDahab parser test failed'; END IF;
 IF public.parse_kaafiye_extra_shilling('222',1,s||', promotional footer') IS DISTINCT FROM a THEN RAISE EXCEPTION 'Soltelco duplicate test failed'; END IF;
 IF public.parse_kaafiye_extra_shilling('222',2,s) IS NOT NULL OR public.parse_kaafiye_extra_shilling('9999',1,s) IS NOT NULL OR public.parse_kaafiye_extra_shilling('eDahab-SHL',2,replace(e,'You received from','You have sent to')) IS NOT NULL OR public.parse_kaafiye_extra_shilling('eDahab-SHL',2,'Transaction Failed') IS NOT NULL THEN RAISE EXCEPTION 'wrong SIM/outgoing rejection failed'; END IF;
END $$;
