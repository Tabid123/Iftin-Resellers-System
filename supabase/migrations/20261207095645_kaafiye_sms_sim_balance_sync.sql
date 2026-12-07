create or replace function public.sync_kaafiye_sim_balance(s public.sms_logs)
returns void language plpgsql set search_path='' as $$
declare d public.android_devices%rowtype; parts text[]; kind text; value numeric; provider text; stamp timestamptz;
begin
 if s.sms_type is distinct from 'incoming' or s.sim_slot is null or s.sim_slot not in (1,2) then return; end if;
 if not exists(select 1 from public.tenants where id=s.tenant_id and slug='kaafiye-market') then return; end if;
 select * into d from public.android_devices where tenant_id=s.tenant_id and device_id=s.device_id and archived_at is null and is_active;
 if not found then return; end if;
 provider:=lower(case when s.sim_slot=1 then d.sim1_provider else d.sim2_provider end);
 if provider='telesom' and s.sms_sender='222' and s.sms_body ilike '%ZAAD SHILLING%' then
   kind:='zaad_shilling';
   parts:=regexp_match(s.sms_body,'(?:Hadhaagaaga[[:space:]]*:|Your New A/C Balance[[:space:]]+is)[[:space:]]*SLSH[[:space:]]*([0-9]+(?:,[0-9]{3})*(?:\.[0-9]+)?)','i');
 elsif provider='somtel' and lower(s.sms_sender)='edahab-shl' then
   kind:='edahab_shilling';
   parts:=regexp_match(s.sms_body,'Hadhaagaaga[[:space:]]+Cusubi[[:space:]]+Waa[[:space:]]*:[[:space:]]*([0-9]+(?:,[0-9]{3})*(?:\.[0-9]+)?)[[:space:]]*Shilling','i');
 elsif provider='somtel' and s.sms_sender in ('+9999','9999') then
   kind:='evoucher';
   parts:=regexp_match(s.sms_body,'Hadhaagaga[[:space:]]+cusubi[[:space:]]+waa[[:space:]]*\$[[:space:]]*([0-9]+(?:\.[0-9]+)?)','i');
 elsif provider='telesom' and s.sms_sender='898' and s.sms_body ilike '%ZAAD SERVICES%' then
   kind:='evc_plus';
   parts:=regexp_match(s.sms_body,'Hadhaagaaga[[:space:]]*:[[:space:]]*\$[[:space:]]*([0-9]+(?:\.[0-9]+)?)','i');
 end if;
 if parts is null then return; end if;
 value:=replace(parts[1],',','')::numeric;
 stamp:=s.received_at;
 if stamp is null or stamp>now()+interval '1 minute' then return; end if;
 perform pg_advisory_xact_lock(hashtextextended(d.id::text||':'||s.sim_slot::text||':'||kind,2));
 if exists(select 1 from public.sim_balances where tenant_id=s.tenant_id and device_id=d.id::text and sim_slot=s.sim_slot and balance_type=kind) then
   update public.sim_balances set balance=value,last_updated=stamp,balance_source='sms'
   where tenant_id=s.tenant_id and device_id=d.id::text and sim_slot=s.sim_slot and balance_type=kind and (last_updated is null or last_updated<stamp);
 else
   insert into public.sim_balances(tenant_id,device_id,sim_slot,balance_type,balance,balance_source,last_updated)
   values(s.tenant_id,d.id::text,s.sim_slot,kind,value,'sms',stamp);
 end if;
end $$;
revoke all on function public.sync_kaafiye_sim_balance(public.sms_logs) from public,anon;
grant execute on function public.sync_kaafiye_sim_balance(public.sms_logs) to authenticated;
create or replace function public.sync_kaafiye_sim_balance_trigger() returns trigger language plpgsql set search_path='' as $$
begin
 begin
 perform public.sync_kaafiye_sim_balance(new);
 exception when others then
 raise warning 'Kaafiye balance sync deferred (SQLSTATE %)', SQLSTATE;
 end;
 return new;
end $$;
create trigger sync_kaafiye_sim_balance_after_sms after insert or update of sms_body on public.sms_logs for each row execute function public.sync_kaafiye_sim_balance_trigger();
do $$ declare s public.sms_logs%rowtype;
begin
 for s in select l.* from public.sms_logs l join public.tenants t on t.id=l.tenant_id where t.slug='kaafiye-market' and l.sms_sender in ('222','898','eDahab-SHL','+9999','9999') and l.received_at>now()-interval '7 days' order by l.received_at desc loop
 perform public.sync_kaafiye_sim_balance(s);
 end loop;
end $$;;
