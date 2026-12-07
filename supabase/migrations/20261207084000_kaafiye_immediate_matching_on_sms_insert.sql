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
end $function$
