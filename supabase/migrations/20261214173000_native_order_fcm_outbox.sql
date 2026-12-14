
-- FCM notification tracking: only an actual checkout-created record can bind a device.
-- Do not bind customer orders by a locally supplied phone number.
create table if not exists private.native_fcm_checkout (
  checkout_id uuid primary key,
  tenant_id uuid not null,
  device_token text not null check(length(device_token) between 32 and 4096),
  order_id uuid unique,
  created_at timestamptz not null default now()
);
create table if not exists private.native_fcm_outbox (
  id uuid primary key default gen_random_uuid(),
  order_id uuid not null unique,
  tenant_id uuid not null,
  nonce uuid not null default gen_random_uuid(),
  status text not null default 'pending' check(status in ('pending','queued','sending','sent','failed','unknown')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  provider_status integer
);
alter table private.native_fcm_checkout enable row level security;
alter table private.native_fcm_outbox enable row level security;
revoke all on private.native_fcm_checkout,private.native_fcm_outbox from public,anon,authenticated;
create index if not exists native_fcm_outbox_ready_idx on private.native_fcm_outbox(status,updated_at);

create or replace function private.capture_native_fcm_checkout()
returns trigger language plpgsql security definer set search_path='' as $$
declare token text := current_setting('iftin.native_fcm_token',true);
begin
  if token is null or length(token) not between 32 and 4096 or token !~ '^[A-Za-z0-9_:.-]+$' then return new; end if;
  if not exists(select 1 from public.native_firebase_configs c join public.tenants t on t.id=c.tenant_id where c.tenant_id=new.tenant_id and t.slug='kaafiye-market') then return new; end if;
  if new.status='pending' then
    insert into private.native_fcm_checkout(checkout_id,tenant_id,device_token)
    values(new.id,new.tenant_id,token) on conflict(checkout_id) do nothing;
  end if;
  return new;
exception when others then
  raise warning 'Native FCM checkout capture failed [%]',sqlstate;
  return new;
end $$;
revoke all on function private.capture_native_fcm_checkout() from public,anon,authenticated;

create or replace function public.start_native_hargeisa_checkout(
 p_package uuid,p_payment uuid,p_sender text,p_receiver text,p_customer text,p_price numeric,p_push_token text
) returns text language plpgsql security invoker set search_path='' as $$
declare dial text;
begin
  -- Existing checkout retains all its validation, pricing, matching, and authorization.
  perform set_config('iftin.native_fcm_token',coalesce(p_push_token,''),true);
  dial := public.start_hargeisa_payment_checkout(p_package,p_payment,p_sender,p_receiver,p_customer,p_price);
  perform set_config('iftin.native_fcm_token','',true);
  return dial;
end $$;
revoke all on function public.start_native_hargeisa_checkout(uuid,uuid,text,text,text,numeric,text) from public;
grant execute on function public.start_native_hargeisa_checkout(uuid,uuid,text,text,text,numeric,text) to anon,authenticated;

drop trigger if exists native_fcm_capture_checkout on public.pending_online_payments;
create trigger native_fcm_capture_checkout after insert on public.pending_online_payments
for each row execute function private.capture_native_fcm_checkout();

create or replace function private.queue_native_fcm_job(p_order_id uuid)
returns void language plpgsql security definer set search_path='' as $$
declare queued_id uuid; queued_nonce uuid;
begin
  insert into private.native_fcm_outbox(order_id,tenant_id)
  select o.id,o.tenant_id from public.orders o
  join private.native_fcm_checkout c on c.order_id=o.id and c.tenant_id=o.tenant_id
  join public.native_firebase_configs cfg on cfg.tenant_id=o.tenant_id
  where o.id=p_order_id and lower(coalesce(o.delivery_status,''))='delivered'
    and lower(coalesce(o.status,''))='completed' and cfg.public_push_enabled
    and c.created_at>now()-interval '1 day'
  on conflict(order_id) do nothing returning id,nonce into queued_id,queued_nonce;
  if queued_id is not null then
    begin
      perform net.http_post(url:='https://bpkddmxpyeyxvjyebull.supabase.co/functions/v1/native-order-fcm',
        headers:='{"Content-Type":"application/json"}'::jsonb,
        body:=jsonb_build_object('id',queued_id,'nonce',queued_nonce),timeout_milliseconds:=30000);
      update private.native_fcm_outbox set status='queued',updated_at=now() where id=queued_id;
    exception when others then
      raise warning 'Native FCM immediate dispatch failed [%]',sqlstate;
    end;
  end if;
exception when others then
  raise warning 'Native FCM queue failed [%]',sqlstate;
end $$;
revoke all on function private.queue_native_fcm_job(uuid) from public,anon,authenticated;

create or replace function public.link_native_fcm_checkout(p_checkout_id uuid,p_order_id uuid)
returns void language plpgsql security definer set search_path='' as $$
begin
  -- Only the payment matcher calls this with the exact checkout it selected.
  update private.native_fcm_checkout c set order_id=o.id
  from public.orders o,public.pending_online_payments p
  where c.checkout_id=p_checkout_id and o.id=p_order_id and p.id=c.checkout_id
    and o.tenant_id=c.tenant_id and p.tenant_id=c.tenant_id
    and o.package_id=p.package_id and o.receiver_phone=p.receiver_phone
    and c.order_id is null and c.created_at>now()-interval '1 day';
  if found then perform private.queue_native_fcm_job(p_order_id); end if;
exception when others then
  raise warning 'Native FCM order link failed [%]',sqlstate;
end $$;
revoke all on function public.link_native_fcm_checkout(uuid,uuid) from public,anon,authenticated;
grant execute on function public.link_native_fcm_checkout(uuid,uuid) to service_role;

create or replace function private.on_native_fcm_delivered()
returns trigger language plpgsql security definer set search_path='' as $$
begin
  if lower(coalesce(new.delivery_status,''))='delivered' and
     (tg_op='INSERT' or old.delivery_status is distinct from new.delivery_status or old.status is distinct from new.status) then
    perform private.queue_native_fcm_job(new.id);
  end if;
  return new;
exception when others then
  raise warning 'Native FCM delivery event failed [%]',sqlstate;
  return new;
end $$;
revoke all on function private.on_native_fcm_delivered() from public,anon,authenticated;
drop trigger if exists native_fcm_delivered on public.orders;
create trigger native_fcm_delivered after insert or update of delivery_status,status on public.orders
for each row execute function private.on_native_fcm_delivered();

create or replace function public.claim_native_fcm_job(p_id uuid,p_nonce uuid)
returns table(device_token text,tenant_id uuid) language sql security definer set search_path='' as $$
  with claimed as (
    update private.native_fcm_outbox j set status='sending',updated_at=now()
    where j.id=p_id and j.nonce=p_nonce and j.status in ('pending','queued')
      and j.created_at>now()-interval '1 day'
      and exists(select 1 from public.orders o join public.native_firebase_configs c on c.tenant_id=o.tenant_id
        where o.id=j.order_id and o.tenant_id=j.tenant_id and c.public_push_enabled
          and lower(o.status)='completed' and lower(o.delivery_status)='delivered')
    returning j.order_id,j.tenant_id
  )
  select c.device_token,q.tenant_id from claimed q join private.native_fcm_checkout c
    on c.order_id=q.order_id and c.tenant_id=q.tenant_id;
$$;
revoke all on function public.claim_native_fcm_job(uuid,uuid) from public,anon,authenticated;
grant execute on function public.claim_native_fcm_job(uuid,uuid) to service_role;

create or replace function public.finish_native_fcm_job(p_id uuid,p_nonce uuid,p_status text,p_provider_status integer)
returns void language sql security definer set search_path='' as $$
 update private.native_fcm_outbox set status=p_status,provider_status=p_provider_status,updated_at=now()
 where id=p_id and nonce=p_nonce and status='sending' and p_status in ('sent','failed','unknown');
$$;
revoke all on function public.finish_native_fcm_job(uuid,uuid,text,integer) from public,anon,authenticated;
grant execute on function public.finish_native_fcm_job(uuid,uuid,text,integer) to service_role;

-- Bounded dispatch, never blocks payment or USSD delivery. Duplicate claims cannot send twice.
create or replace function private.dispatch_native_fcm_jobs()
returns void language plpgsql security definer set search_path='' as $$
declare job record;
begin
  update private.native_fcm_outbox set status='unknown',updated_at=now()
   where status='sending' and updated_at<now()-interval '5 minutes';
  for job in select id,nonce from private.native_fcm_outbox
    where (status='pending' or (status='queued' and updated_at<now()-interval '2 minutes'))
      and created_at>now()-interval '1 day' order by created_at limit 25 for update skip locked
  loop
    begin
      perform net.http_post(url:='https://bpkddmxpyeyxvjyebull.supabase.co/functions/v1/native-order-fcm',
        headers:='{"Content-Type":"application/json"}'::jsonb,
        body:=jsonb_build_object('id',job.id,'nonce',job.nonce),timeout_milliseconds:=30000);
      update private.native_fcm_outbox set status='queued',updated_at=now() where id=job.id;
    exception when others then
      raise warning 'Native FCM dispatch failed [%]',sqlstate;
    end;
  end loop;
  delete from private.native_fcm_checkout where created_at<now()-interval '7 days';
  delete from private.native_fcm_outbox where created_at<now()-interval '7 days';
end $$;
revoke all on function private.dispatch_native_fcm_jobs() from public,anon,authenticated;
-- Schedule separately after worker deployment and verification.
