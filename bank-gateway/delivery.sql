-- Delivery state is distinct from package activation.
alter table public.iftin_bank_inbox drop constraint if exists iftin_bank_inbox_state_check;
alter table public.iftin_bank_inbox add constraint iftin_bank_inbox_state_check check(state in ('queued','unmapped','ignored','delivered','failed','processing','review'));
alter table public.iftin_bank_inbox add column attempt_id uuid, add column attempted_at timestamptz, add column delivery_note text;
-- Atomic claim, bound to the originally selected route. Never silently reroute.
create function public.iftin_bank_claim(p_account text,p_tran text)
returns jsonb language plpgsql security invoker set search_path='' as $$
declare e public.iftin_bank_inbox%rowtype; r public.iftin_bank_routes%rowtype;
begin
  select * into e from public.iftin_bank_inbox where bank_code='salaam' and account_no=p_account and tran_no=p_tran for update;
  if not found then return jsonb_build_object('state','missing'); end if;
  if e.state not in ('queued','failed') then return jsonb_build_object('state',e.state); end if;
  select * into r from public.iftin_bank_routes where id=e.route_id and enabled and bank_code=e.bank_code and account_no=e.account_no for share;
  if r.id is null or r.tenant_id is distinct from e.tenant_id or r.standalone_key is distinct from e.standalone_key then
    update public.iftin_bank_inbox set state='review',delivery_note='Route disabled or changed' where id=e.id;
    return jsonb_build_object('state','review');
  end if;
  update public.iftin_bank_inbox set state='processing',attempt_id=gen_random_uuid(),attempted_at=now(),delivery_note=null where id=e.id returning * into e;
  return jsonb_build_object('state','processing','id',e.id,'attempt_id',e.attempt_id,'tenant_id',e.tenant_id,'standalone_key',e.standalone_key,'payload',e.payload);
end; $$;
create function public.iftin_bank_finish(p_id uuid,p_attempt uuid,p_state text,p_note text)
returns boolean language plpgsql security invoker set search_path='' as $$
begin
  if p_state not in ('delivered','failed','review') then raise exception 'Invalid result'; end if;
  update public.iftin_bank_inbox set state=p_state,delivery_note=left(p_note,200) where id=p_id and attempt_id=p_attempt and state='processing';
  return found;
end; $$;
-- The tenant path stores the verified receipt atomically and does not call legacy
-- global payment matching. Package activation requires a separate verified claim.
create function public.iftin_bank_deliver_tenant(p_id uuid,p_attempt uuid)
returns text language plpgsql security invoker set search_path='' as $$
declare e public.iftin_bank_inbox%rowtype; r public.iftin_bank_routes%rowtype; b public.bank_transactions%rowtype; inserted uuid; sender text;
begin
  select * into e from public.iftin_bank_inbox where id=p_id and attempt_id=p_attempt and state='processing' for update;
  if not found or e.tenant_id is null or e.standalone_key is not null then return 'review'; end if;
  select * into r from public.iftin_bank_routes where id=e.route_id and enabled and tenant_id=e.tenant_id and account_no=e.account_no and bank_code=e.bank_code for share;
  if not found then
    update public.iftin_bank_inbox set state='review',delivery_note='Tenant route disabled or changed' where id=e.id;
    return 'review';
  end if;
  if e.payload->>'DrCr' is distinct from 'CR' or e.payload->>'CurrencyCode' is distinct from 'USD' or e.payload->>'AccNo' is distinct from e.account_no then
    update public.iftin_bank_inbox set state='review',delivery_note='Receipt validation failed' where id=e.id; return 'review';
  end if;
  sender := substring(coalesce(e.payload->>'Narration','') from '(?i)By[[:space:]]*:[[:space:]]*([+]?[0-9]{9,15})(?![0-9])');
  insert into public.bank_transactions(tenant_id,tran_no,acc_no,tran_amt,currency_code,dr_cr,narration,customer_name,raw_payload,parsed_sender_phone,match_status,match_notes)
    values(e.tenant_id,e.tran_no,e.account_no,(e.payload->>'TranAmt')::numeric,'USD','cr',e.payload->>'Narration',e.payload->>'CustomerName',e.payload,sender,'unmatched','Gateway receipt; awaiting tenant-scoped payment matching')
    on conflict(tran_no) do nothing returning id into inserted;
  if inserted is null then
    select * into b from public.bank_transactions where tran_no=e.tran_no;
    if b.tenant_id is distinct from e.tenant_id or b.acc_no is distinct from e.account_no or b.tran_amt is distinct from (e.payload->>'TranAmt')::numeric or upper(coalesce(b.currency_code,''))<>'USD' or lower(coalesce(b.dr_cr,''))<>'cr' or b.narration is distinct from (e.payload->>'Narration') then
      update public.iftin_bank_inbox set state='review',delivery_note='Existing transaction differs; no duplicate receipt' where id=e.id; return 'review';
    end if;
  end if;
  update public.iftin_bank_inbox set state='delivered',delivery_note='Tenant receipt recorded; package delivery not asserted' where id=e.id;
  return 'delivered';
end; $$;
revoke all on function public.iftin_bank_claim(text,text),public.iftin_bank_finish(uuid,uuid,text,text),public.iftin_bank_deliver_tenant(uuid,uuid) from public,anon,authenticated;
grant execute on function public.iftin_bank_claim(text,text),public.iftin_bank_finish(uuid,uuid,text,text),public.iftin_bank_deliver_tenant(uuid,uuid) to service_role;
