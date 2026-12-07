create or replace function public.log_kaafiye_zaad_receipt() returns trigger language plpgsql set search_path='' as $$
declare candidate jsonb:=new.zaad_shilling_candidate; ref text:=candidate->>'reference'; existing_order uuid;
begin
 if ref is null or new.sms_sender<>'222' or new.sms_type<>'incoming' or not exists(select 1 from public.tenants where id=new.tenant_id and slug='kaafiye-market') then return new; end if;
 perform pg_advisory_xact_lock(hashtextextended(new.tenant_id::text||ref,0));
 if exists(select 1 from public.payment_receipts where tenant_id=new.tenant_id and tx_id=ref) then return new; end if;
 select id into existing_order from public.orders where tenant_id=new.tenant_id and tx_id=ref limit 1;
 insert into public.payment_receipts(tenant_id,sender_phone,amount,receiver_sim,sms_body,tx_id,status,matched_order_id,matching_strategy,created_at)
 values(new.tenant_id,candidate->>'sender_phone',(candidate->>'amount')::numeric,new.sim_number,new.sms_body,ref,case when existing_order is null then 'unmatched' else 'matched' end,existing_order,'zaad_shilling',new.created_at);
 return new;
end $$;
create trigger log_kaafiye_zaad_receipt after insert or update of sms_body on public.sms_logs for each row when (new.zaad_shilling_candidate is not null) execute function public.log_kaafiye_zaad_receipt();
update public.sms_logs set sms_body=sms_body where tenant_id=(select id from public.tenants where slug='kaafiye-market') and zaad_shilling_candidate is not null and sms_sender='222';