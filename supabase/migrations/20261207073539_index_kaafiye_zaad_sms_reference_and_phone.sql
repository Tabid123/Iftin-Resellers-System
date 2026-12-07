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
$function$
; 
update public.sms_logs set sms_body=sms_body where tenant_id=(select id from public.tenants where slug='kaafiye-market') and zaad_shilling_candidate is not null and (nullif(tx_id,'') is null or nullif(counterpart_phone,'') is null);