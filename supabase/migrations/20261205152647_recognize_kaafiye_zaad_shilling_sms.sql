alter table public.sms_logs add column if not exists zaad_shilling_candidate jsonb;

create or replace function public.classify_kaafiye_zaad_sms()
returns trigger language plpgsql set search_path = ''
as $$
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
  if parts is not null and replace(parts[2], ',', '')::numeric > 0 then
    new.zaad_shilling_candidate := jsonb_build_object(
      'reference', parts[1], 'amount', replace(parts[2], ',', '')::numeric, 'sender_phone', parts[3], 'currency', 'SLSH');
  end if;
  return new;
end;
$$;

revoke all on function public.classify_kaafiye_zaad_sms() from public, anon, authenticated;
drop trigger if exists classify_kaafiye_zaad_sms on public.sms_logs;
create trigger classify_kaafiye_zaad_sms before insert or update of zaad_shilling_candidate, sms_body, sms_type
on public.sms_logs for each row execute function public.classify_kaafiye_zaad_sms();
