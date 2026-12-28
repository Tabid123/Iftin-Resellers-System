-- Amtel SIM balance sync from raw SMS logs (server-side, all tenants).
--
-- Macaash Data's Amtel SIM2 dashboard balance showed $13.45 while the carrier
-- SMS on 28 Dec 2026 said "You have transferred $1 ... Your balance $381.35".
-- The delivery Android app discards parsed SIM balances over $200
-- (SmsReceiver.kt), so the $381.35 update never reached sim_balances and the
-- stale $13.45 remained. PR #173 fixes that cap in the app, but that needs a
-- delivery-app rebuild/reinstall on tenant devices.
--
-- The app already forwards every raw SMS to the server (activate-package
-- log-sms), which inserts sms_logs with the tenant resolved from the device,
-- plus device_id, sim_slot, sim_number and sms_body. This migration parses
-- explicit Amtel balances from those logs on the server, following the
-- Kaafiye-only pattern in 20261207095645_kaafiye_sms_sim_balance_sync.sql, so
-- Amtel balances stay correct with no app update. PR #173 remains the
-- app-side fix for the other providers.
--
-- Identity is exact: the sms_logs tenant + device_id must resolve to an
-- active, non-archived android_devices row of that same tenant, and the
-- provider configured for the reported SIM slot must be exactly 'amtel'.
-- Balances are never matched by provider alone across devices or tenants.

create or replace function public.sync_amtel_sim_balance(s public.sms_logs)
returns void language plpgsql set search_path='' as $$
declare d public.android_devices%rowtype; parts text[]; value numeric; provider text; stamp timestamptz;
begin
 if s.sms_type is null or lower(btrim(s.sms_type)) not in ('incoming','outgoing') then return; end if;
 if s.sim_slot is null or s.sim_slot not in (1,2) then return; end if;
 if s.tenant_id is null or s.device_id is null or s.sms_body is null then return; end if;
 select * into d from public.android_devices
 where tenant_id=s.tenant_id and device_id=s.device_id and archived_at is null and is_active
 order by id limit 1;
 if not found then return; end if;
 provider:=lower(btrim(coalesce(case when s.sim_slot=1 then d.sim1_provider else d.sim2_provider end,'')));
 if provider is distinct from 'amtel' then return; end if;
 -- Explicit Amtel balance only: a dollar amount is required (commas allowed,
 -- optional '+' after the '$', as in "Available balance: $+11.90").
 parts:=regexp_match(s.sms_body,'available[[:space:]]+balance[[:space:]]*:?[[:space:]]*\$[[:space:]]*\+?[[:space:]]*([0-9]+(?:,[0-9]{3})*(?:\.[0-9]+)?)','i');
 if parts is null then
   parts:=regexp_match(s.sms_body,'now[[:space:]]+your[[:space:]]+balance[[:space:]]+is[[:space:]]*\$[[:space:]]*\+?[[:space:]]*([0-9]+(?:,[0-9]{3})*(?:\.[0-9]+)?)','i');
 end if;
 if parts is null then
   parts:=regexp_match(s.sms_body,'your[[:space:]]+balance[[:space:]]+(?:is[[:space:]]+)?\$[[:space:]]*\+?[[:space:]]*([0-9]+(?:,[0-9]{3})*(?:\.[0-9]+)?)','i');
 end if;
 if parts is null then
   parts:=regexp_match(s.sms_body,'current[[:space:]]+balance[[:space:]]*:?[[:space:]]*\$[[:space:]]*\+?[[:space:]]*([0-9]+(?:,[0-9]{3})*(?:\.[0-9]+)?)','i');
 end if;
 if parts is null then return; end if;
 value:=replace(parts[1],',','')::numeric;
 if value<0 or value>100000 then return; end if;
 stamp:=s.received_at;
 if stamp is null or stamp>now()+interval '1 minute' then return; end if;
 perform pg_advisory_xact_lock(hashtextextended(d.id::text||':'||s.sim_slot::text||':evoucher',2));
 if exists(select 1 from public.sim_balances where tenant_id=s.tenant_id and device_id=d.id::text and sim_slot=s.sim_slot and balance_type='evoucher') then
   update public.sim_balances set balance=value,last_updated=stamp,balance_source='sms'
   where tenant_id=s.tenant_id and device_id=d.id::text and sim_slot=s.sim_slot and balance_type='evoucher' and (last_updated is null or last_updated<stamp);
 else
   insert into public.sim_balances(tenant_id,device_id,sim_slot,balance_type,balance,balance_source,last_updated)
   values(s.tenant_id,d.id::text,s.sim_slot,'evoucher',value,'sms',stamp);
 end if;
end $$;
revoke all on function public.sync_amtel_sim_balance(public.sms_logs) from public,anon;
grant execute on function public.sync_amtel_sim_balance(public.sms_logs) to authenticated;
create or replace function public.sync_amtel_sim_balance_trigger() returns trigger language plpgsql set search_path='' as $$
begin
 begin
 perform public.sync_amtel_sim_balance(new);
 exception when others then
 raise warning 'Amtel balance sync deferred (SQLSTATE %)', SQLSTATE;
 end;
 return new;
end $$;
drop trigger if exists sync_amtel_sim_balance_after_sms on public.sms_logs;
create trigger sync_amtel_sim_balance_after_sms after insert or update of sms_body on public.sms_logs for each row execute function public.sync_amtel_sim_balance_trigger();
-- Backfill the last 7 days, newest first: the only-newer guard above means
-- the latest logged Amtel balance wins, so a stale dashboard balance (e.g.
-- Macaash Data $13.45) is corrected to the latest carrier SMS balance
-- ($381.35) as soon as this migration runs. The function itself filters to
-- exact Amtel device/SIM identity, so non-Amtel logs are skipped.
do $$ declare s public.sms_logs%rowtype;
begin
 for s in select l.* from public.sms_logs l
 where l.sms_body ilike '%balance%' and l.received_at>now()-interval '7 days'
 order by l.received_at desc loop
 perform public.sync_amtel_sim_balance(s);
 end loop;
end $$;
