-- Pause purchase-success push only; preserve checkout, payments, order delivery, and public announcements.
create or replace function private.capture_native_fcm_checkout() returns trigger language plpgsql security invoker set search_path='' as $$begin return new; end$$;
create or replace function private.queue_native_fcm_job(p_order_id uuid) returns void language plpgsql security invoker set search_path='' as $$begin return; end$$;
create or replace function public.claim_native_fcm_job(p_id uuid,p_nonce uuid) returns table(device_token text,tenant_id uuid) language sql security invoker set search_path='' as $$ select null::text,null::uuid where false; $$;
revoke all on function private.capture_native_fcm_checkout(),private.queue_native_fcm_job(uuid),public.claim_native_fcm_job(uuid,uuid) from public,anon,authenticated;
grant execute on function public.claim_native_fcm_job(uuid,uuid) to service_role;
update private.native_fcm_outbox set status='failed',updated_at=now() where status in ('pending','queued');;
