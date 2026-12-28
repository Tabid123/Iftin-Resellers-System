-- Amtel "New EVC balance is" wording: add the missed SMS pattern.
--
-- PR #174 (20261228120000_amtel_sms_sim_balance_sync.sql) merged and ran
-- live on Iftin Tech Supabase, and its trigger exists. But Macaash Data's
-- Amtel SIM2 evoucher balance became $409.45 dated 2026-12-23 instead of
-- $381.35 on 28 Dec 2026: the actual Amtel SMS in sms_logs (sender AMTEL,
-- incoming, SIM slot 2, 2026-12-28) says "New EVC balance is $+381.35",
-- which none of the PR #174 patterns (available balance / now your balance
-- is / your balance / current balance) match. "Your balance $381.35" exists
-- only in delivery_queue.provider_response, not in sms_logs. So the 7-day
-- backfill settled on an older matching SMS ($409.45, 23 Dec) and the
-- dashboard temporarily showed that stale figure.
--
-- This migration replaces sync_amtel_sim_balance with the identical PR #174
-- function plus one pattern, tried first:
--   new evc balance is $+X
-- All exact identity guards are unchanged: sms_logs tenant + device_id must
-- resolve to an active, non-archived android_devices row of that same
-- tenant, the provider configured for the reported SIM slot must be exactly
-- 'amtel', sms_type incoming/outgoing, value 0..100000, future-stamp guard,
-- advisory lock, and only-newer evoucher/sms upsert. The existing trigger
-- calls the function by name, so it is left untouched.
--
-- The 7-day backfill below re-runs the function newest first; the existing
-- Macaash Data row is dated 2026-12-23, so the 28 Dec "New EVC balance is
-- $+381.35" SMS wins the only-newer guard and the dashboard corrects to the
-- latest logged Amtel balance as soon as this migration runs.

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
 parts:=regexp_match(s.sms_body,'new[[:space:]]+evc[[:space:]]+balance[[:space:]]+is[[:space:]]*\$[[:space:]]*\+?[[:space:]]*([0-9]+(?:,[0-9]{3})*(?:\.[0-9]+)?)','i');
 if parts is null then
   parts:=regexp_match(s.sms_body,'available[[:space:]]+balance[[:space:]]*:?[[:space:]]*\$[[:space:]]*\+?[[:space:]]*([0-9]+(?:,[0-9]{3})*(?:\.[0-9]+)?)','i');
 end if;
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
-- Backfill the last 7 days, newest first: the only-newer guard means the
-- latest logged Amtel balance wins (Macaash Data: 28 Dec $381.35 over the
-- 23 Dec $409.45 row PR #174 left behind). The function itself filters to
-- exact Amtel device/SIM identity, so non-Amtel logs are skipped.
do $$ declare s public.sms_logs%rowtype;
begin
 for s in select l.* from public.sms_logs l
 where l.sms_body ilike '%balance%' and l.received_at>now()-interval '7 days'
 order by l.received_at desc loop
 perform public.sync_amtel_sim_balance(s);
 end loop;
end $$;
