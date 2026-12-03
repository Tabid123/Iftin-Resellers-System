
-- Amtel routing: only newly queued, paid, tenant-scoped direct bundles.
-- Durable attempt ledger prevents automatic second purchases even if a queue is retried.
create table private.amtel_dispatch_runtime (
 singleton boolean primary key default true check(singleton),
 edge_base_url text not null check(edge_base_url ~ '^https://[A-Za-z0-9.-]+$'),
 dispatch_secret_id uuid not null,
 enabled boolean not null default false
);
alter table private.amtel_dispatch_runtime enable row level security;
revoke all on private.amtel_dispatch_runtime from public,anon,authenticated;
insert into private.amtel_dispatch_runtime(singleton,edge_base_url,dispatch_secret_id,enabled)
select true,r.edge_base_url,vault.create_secret(encode(extensions.gen_random_bytes(32),'hex'),'amtel:dispatch:'||gen_random_uuid(),'Amtel dispatch authentication'),true
from private.somlink_runtime_config r where r.singleton and r.edge_base_url ~ '^https://[A-Za-z0-9.-]+$';

create table private.amtel_delivery_attempts (
 queue_id uuid primary key,
 tenant_id uuid not null references public.tenants(id),
 order_id uuid not null,
 package_id uuid not null,
 receipt_id uuid not null,
 payment_tx_id text not null,
 receiver_phone text not null check(receiver_phone ~ '^25271[0-9]{7}$'),
 offer_id integer not null references private.amtel_offer_catalog(offer_id),
 amount numeric(10,2) not null check(amount>0),
 credential_revision uuid not null,
 conversation_id text not null unique,
 state text not null default 'queued' check(state in ('queued','claimed','delivered','verification_required')),
 created_at timestamptz not null default now(),
 claimed_at timestamptz,
 finished_at timestamptz,
 carrier_transaction_id text,
 message text,
 unique(tenant_id,order_id),
 unique(tenant_id,payment_tx_id)
);
alter table private.amtel_delivery_attempts enable row level security;
revoke all on private.amtel_delivery_attempts from public,anon,authenticated;
create unique index amtel_unique_carrier_transaction on private.amtel_delivery_attempts(carrier_transaction_id) where carrier_transaction_id is not null;

create function public.amtel_dispatch_secret() returns text language sql stable security definer set search_path='' as $$
 select s.decrypted_secret from private.amtel_dispatch_runtime r join vault.decrypted_secrets s on s.id=r.dispatch_secret_id where r.singleton and r.enabled;
$$;

create function private.prepare_amtel_delivery_queue() returns trigger language plpgsql security definer set search_path='' as $$
declare o public.orders%rowtype; i private.tenant_amtel_integrations%rowtype; a private.amtel_offer_catalog%rowtype; r public.payment_receipts%rowtype; phone text;
begin
 -- Browser clients cannot manufacture or reset an API job.
 if tg_op='DELETE' then
   if old.ussd_code like 'API:AMTEL:%' then raise exception 'Amtel API attempt cannot be deleted'; end if;
   return old;
 end if;
 if tg_op='UPDATE' then
   if old.ussd_code like 'API:AMTEL:%' then
     if new.ussd_code is distinct from old.ussd_code or new.order_id is distinct from old.order_id or new.receiver_phone is distinct from old.receiver_phone or new.provider_name is distinct from old.provider_name
       or (new.status in ('pending','scheduled') and new.status is distinct from old.status)
       or (old.dispatched_at is not null and new.dispatched_at is distinct from old.dispatched_at)
       or (current_setting('role',true) in ('anon','authenticated') and new is distinct from old)
     then raise exception 'Amtel API attempt is protected; reconcile with carrier first'; end if;
   elsif new.ussd_code like 'API:AMTEL:%' then raise exception 'Invalid Amtel API queue mutation';
   end if;
   return new;
 end if;
 if new.ussd_code like 'API:AMTEL:%' then raise exception 'Invalid external Amtel API marker'; end if;
 if new.order_id is null or new.tenant_id is null then return new; end if;
 if exists(select 1 from private.amtel_delivery_attempts where tenant_id=new.tenant_id and order_id=new.order_id) then raise exception 'Amtel delivery already registered; no second charge';end if;
 if lower(btrim(new.provider_name))<>'amtel' or new.status<>'pending' or new.dispatched_at is not null or new.android_device_id is not null or coalesce(new.attempts,0)<>0 then return new;end if;
 if current_setting('role',true) not in ('service_role','postgres','none') then return new;end if;
 if not exists(select 1 from private.amtel_dispatch_runtime where singleton and enabled) then return new;end if;
 select * into i from private.tenant_amtel_integrations where tenant_id=new.tenant_id and is_active and connection_status='connected';
 if not found then return new;end if;
 if not exists(select 1 from public.tenants t where t.id=new.tenant_id and not coalesce(t.is_demo,false) and t.delivery_mode='android_device' and ((t.status='active' and coalesce(t.current_period_end,'infinity'::timestamptz)>now()) or (t.status='trial' and coalesce(t.trial_ends_at,'infinity'::timestamptz)>now()))) then return new;end if;
 select * into o from public.orders where id=new.order_id and tenant_id=new.tenant_id for update;
 if not found or o.status not in ('paid','completed') or coalesce(o.is_manual,false) or o.delivery_status in ('delivered','cancelled','blocked') or o.payment_source not in ('ussd_online','sms_offline') or o.discovery_id is not null or o.discovery_root_id is not null then return new;end if;
 if exists(select 1 from public.delivery_queue q where q.order_id=o.id and q.tenant_id=o.tenant_id) then return new;end if;
 if exists(select 1 from public.package_delivery_rules x where x.tenant_id=o.tenant_id and x.source_package_id=o.package_id and x.is_active) then return new;end if;
 select a0.* into a from private.tenant_amtel_package_map m join private.amtel_offer_catalog a0 on a0.offer_id=m.offer_id
 join public.data_packages_config d on d.id=m.package_id and d.tenant_id=m.tenant_id and d.cost_price=a0.amount and d.is_active
 join public.providers_config p on p.id=d.provider_id and p.tenant_id=d.tenant_id and p.is_active and lower(btrim(p.provider_name))='amtel'
 where m.tenant_id=o.tenant_id and m.package_id=o.package_id and p.id=o.provider_id;
 if not found then return new;end if;
 phone:=regexp_replace(coalesce(o.receiver_phone,''),'[^0-9]','','g');
 if phone ~ '^71[0-9]{7}$' then phone:='252'||phone;end if;
 if phone !~ '^25271[0-9]{7}$' or right(regexp_replace(coalesce(new.receiver_phone,''),'[^0-9]','','g'),9)<>right(phone,9) then return new;end if;
 select * into r from public.payment_receipts x where x.tenant_id=o.tenant_id and x.matched_order_id=o.id and x.status='matched' and x.amount=o.selling_price and nullif(btrim(o.tx_id),'') is not null and x.tx_id=o.tx_id order by x.id limit 1;
 if not found then return new;end if;
 -- This unique ledger is never cleared by a resend or by a queue status change.
 insert into private.amtel_delivery_attempts(queue_id,tenant_id,order_id,package_id,receipt_id,payment_tx_id,receiver_phone,offer_id,amount,credential_revision,conversation_id)
 values(new.id,o.tenant_id,o.id,o.package_id,r.id,o.tx_id,phone,a.offer_id,a.amount,i.revision,'S_'||replace(new.id::text,'-',''));
 new.provider_name:='amtel';new.ussd_code:='API:AMTEL:'||a.offer_id;new.package_code:=a.offer_id::text;new.receiver_phone:=phone;
 new.status:='processing';new.dispatch_device_id:='amtel-api';new.android_device_id:=null;new.sim_slot:=null;new.sim_password:=null;new.scheduled_at:=null;new.provider_response:=null;new.error_message:=null;
 return new;
end;$$;
create trigger trg_prepare_amtel_delivery_queue before insert or update or delete on public.delivery_queue for each row execute function private.prepare_amtel_delivery_queue();

create function private.dispatch_amtel_delivery_queue() returns trigger language plpgsql security definer set search_path='' as $$
declare u text;s text;
begin
 if new.ussd_code like 'API:AMTEL:%' and new.status='processing' and exists(select 1 from private.amtel_delivery_attempts a where a.queue_id=new.id and a.state='queued') then
 select r.edge_base_url,d.decrypted_secret into u,s from private.amtel_dispatch_runtime r join vault.decrypted_secrets d on d.id=r.dispatch_secret_id where r.singleton and r.enabled;
 if u is not null and s is not null then
 perform net.http_post(url:=u||'/functions/v1/amtel-delivery',headers:=jsonb_build_object('Content-Type','application/json','x-amtel-dispatch-secret',s),body:=jsonb_build_object('queue_id',new.id),timeout_milliseconds:=35000);
 end if;
 end if;
 return null;
end;$$;
create trigger trg_dispatch_amtel_delivery_queue after insert on public.delivery_queue for each row execute function private.dispatch_amtel_delivery_queue();

create function public.amtel_claim_delivery(p_queue_id uuid) returns jsonb language plpgsql security definer set search_path='' as $$
declare a private.amtel_delivery_attempts%rowtype; o public.orders%rowtype; i private.tenant_amtel_integrations%rowtype; q public.delivery_queue%rowtype; credentials jsonb;
begin
 select * into a from private.amtel_delivery_attempts where queue_id=p_queue_id;
 if not found or a.state<>'queued' then return null;end if;
 select * into o from public.orders where id=a.order_id and tenant_id=a.tenant_id for update;
 select * into a from private.amtel_delivery_attempts where queue_id=p_queue_id for update;
 if a.state<>'queued' then return null;end if;
 select * into q from public.delivery_queue where id=a.queue_id and tenant_id=a.tenant_id and order_id=a.order_id for update;
 select * into i from private.tenant_amtel_integrations where tenant_id=a.tenant_id for share;
 if q.id is null or q.status<>'processing' or q.dispatched_at is not null or q.ussd_code<>'API:AMTEL:'||a.offer_id::text
 or o.id is null or o.status not in ('paid','completed') or o.delivery_status in ('delivered','cancelled','blocked') or o.package_id is distinct from a.package_id or o.tx_id is distinct from a.payment_tx_id
 or right(regexp_replace(coalesce(o.receiver_phone,''),'[^0-9]','','g'),9)<>right(a.receiver_phone,9)
 or i.tenant_id is null or not i.is_active or i.connection_status<>'connected' or i.revision<>a.credential_revision
 or not exists(select 1 from private.amtel_dispatch_runtime where singleton and enabled)
 or not exists(select 1 from public.tenants t where t.id=a.tenant_id and not coalesce(t.is_demo,false) and t.delivery_mode='android_device' and ((t.status='active' and coalesce(t.current_period_end,'infinity'::timestamptz)>now()) or (t.status='trial' and coalesce(t.trial_ends_at,'infinity'::timestamptz)>now())))
 or not exists(select 1 from public.payment_receipts r where r.id=a.receipt_id and r.tenant_id=a.tenant_id and r.matched_order_id=a.order_id and r.status='matched' and r.tx_id=a.payment_tx_id and r.amount=o.selling_price)
 or not exists(select 1 from private.tenant_amtel_package_map m join public.data_packages_config d on d.id=m.package_id and d.tenant_id=m.tenant_id join public.providers_config p on p.id=d.provider_id and p.tenant_id=d.tenant_id where m.tenant_id=a.tenant_id and m.package_id=a.package_id and m.offer_id=a.offer_id and d.cost_price=a.amount and d.is_active and p.is_active and p.id=o.provider_id and lower(btrim(p.provider_name))='amtel')
 then
   update private.amtel_delivery_attempts set state='verification_required',finished_at=now(),message='Preflight no longer valid; no carrier request sent' where queue_id=p_queue_id;
   if q.status='processing' then update public.delivery_queue set status='verification_required',error_message='Amtel preflight changed; no carrier request sent' where id=q.id and tenant_id=a.tenant_id;end if;
   if o.id is not null and o.status<>'cancelled' and o.delivery_status not in ('delivered','cancelled','blocked') then update public.orders set delivery_status='verification_required',delivery_notes='Amtel preflight changed; no carrier request sent' where id=o.id and tenant_id=a.tenant_id;end if;
   return null;
 end if;
 credentials:=public.amtel_admin_credentials(a.tenant_id);
 if credentials is null or nullif(credentials->>'password','') is null or nullif(credentials->>'security_credential','') is null then return null;end if;
 update private.amtel_delivery_attempts set state='claimed',claimed_at=now() where queue_id=p_queue_id;
 update public.delivery_queue set dispatched_at=now(),last_attempt_at=now(),attempts=coalesce(attempts,0)+1 where id=q.id and tenant_id=a.tenant_id;
 return credentials||jsonb_build_object('receiver_phone',a.receiver_phone,'offer_id',a.offer_id,'amount',a.amount,'conversation_id',a.conversation_id);
end;$$;

create function public.amtel_finish_delivery(p_queue_id uuid,p_outcome text,p_transaction_id text,p_message text) returns boolean language plpgsql security definer set search_path='' as $$
declare a private.amtel_delivery_attempts%rowtype; o public.orders%rowtype; result text; note text;
begin
 select * into a from private.amtel_delivery_attempts where queue_id=p_queue_id;
 if not found then return false;end if;
 select * into o from public.orders where id=a.order_id and tenant_id=a.tenant_id for update;
 select * into a from private.amtel_delivery_attempts where queue_id=p_queue_id for update;
 if a.state<>'claimed' then return a.state='delivered';end if;
 result:=case when p_outcome='delivered' and p_transaction_id ~ '^[A-Za-z0-9_-]{1,100}$' then 'delivered' else 'verification_required' end;
 note:=case when result='delivered' then 'Amtel API delivery confirmed' else 'Amtel result requires carrier verification; do not resend' end;
 begin
 update private.amtel_delivery_attempts set state=result,finished_at=now(),carrier_transaction_id=case when result='delivered' then p_transaction_id end,message=note where queue_id=p_queue_id;
 exception when unique_violation then
 result:='verification_required';note:='Duplicate Amtel carrier transaction; do not resend';
 update private.amtel_delivery_attempts set state=result,finished_at=now(),message=note where queue_id=p_queue_id;
 end;
 if o.id is null or o.status='cancelled' or o.delivery_status in ('cancelled','delivered') then return result='delivered';end if;
 update public.delivery_queue set status=case when result='delivered' then 'completed' else 'verification_required' end,completed_at=case when result='delivered' then now() end,provider_response=case when result='delivered' then jsonb_build_object('provider','amtel','result','success','transaction_id',p_transaction_id)::text else null end,error_message=case when result<>'delivered' then note end where id=p_queue_id and tenant_id=a.tenant_id;
 update public.orders set delivery_status=result,delivered_at=case when result='delivered' then now() end,delivery_notes=note,status=case when result='delivered' then 'completed' else status end where id=a.order_id and tenant_id=a.tenant_id;
 return result='delivered';
end;$$;

-- Late queue-status writes cannot downgrade the already verified carrier outcome.
create function private.preserve_amtel_order_result() returns trigger language plpgsql security definer set search_path='' as $$
declare a private.amtel_delivery_attempts%rowtype;
begin
 if new.delivery_status is not distinct from old.delivery_status and new.status is not distinct from old.status then return new;end if;
 select * into a from private.amtel_delivery_attempts where tenant_id=old.tenant_id and order_id=old.id;
 if found and a.state='delivered' and new.delivery_status in ('queued','pending','processing') then
 new.delivery_status:='delivered';new.status:='completed';new.delivered_at:=coalesce(old.delivered_at,a.finished_at);new.delivery_notes:='Amtel API delivery confirmed';
 elsif found and a.state='verification_required' and new.delivery_status in ('queued','pending','processing') then
 new.delivery_status:='verification_required';new.delivery_notes:='Amtel result requires carrier verification; do not resend';
 end if;
 return new;
end;$$;
create trigger zz_preserve_amtel_order_result before update of delivery_status,status on public.orders for each row execute function private.preserve_amtel_order_result();

revoke all on function public.amtel_dispatch_secret(),public.amtel_claim_delivery(uuid),public.amtel_finish_delivery(uuid,text,text,text),private.prepare_amtel_delivery_queue(),private.dispatch_amtel_delivery_queue(),private.preserve_amtel_order_result() from public,anon,authenticated;
grant execute on function public.amtel_dispatch_secret(),public.amtel_claim_delivery(uuid),public.amtel_finish_delivery(uuid,text,text,text) to service_role;
