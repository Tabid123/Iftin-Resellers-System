-- Isolated ledger: no anonymous table access, no retroactive awards.
create table private.tenant_reward_earnings (
 tenant_id uuid not null references public.tenants(id) on delete cascade,
 order_id uuid not null, phone text not null check(phone ~ '^[0-9]{9}$'),
 tx_id text not null, package_name text not null,
 points integer not null check(points>0), value numeric(14,4) not null, unit text not null check(unit in ('USD','GB')),
 status text not null default 'pending' check(status in ('pending','earned')),
 created_at timestamptz not null default now(), approved_by uuid, approved_at timestamptz,
 primary key(tenant_id,order_id), unique(tenant_id,tx_id)
);
create table private.tenant_reward_payouts (
 tenant_id uuid not null references public.tenants(id) on delete cascade,
 id uuid not null, phone text not null, points integer not null check(points>0),
 kind text not null check(kind in ('cash','internet')), amount numeric(14,4) not null check(amount>0),
 label text not null, status text not null check(status in ('reserved','fulfilled','cancelled')),
 delivery_order_id uuid unique, created_by uuid not null, created_at timestamptz not null default now(), finished_at timestamptz,
 deducted_usd numeric(14,4) not null default 0, deducted_gb numeric(14,4) not null default 0,
 primary key(tenant_id,id)
);
create table private.tenant_reward_access (
 tenant_id uuid not null references public.tenants(id) on delete cascade,
 phone text not null, token uuid not null default gen_random_uuid(), primary key(tenant_id,phone), unique(token)
);
alter table private.tenant_reward_earnings enable row level security;
alter table private.tenant_reward_payouts enable row level security;
alter table private.tenant_reward_access enable row level security;
revoke all on private.tenant_reward_earnings,private.tenant_reward_payouts,private.tenant_reward_access from public,anon,authenticated;
create index reward_earnings_phone_idx on private.tenant_reward_earnings(tenant_id,phone,created_at);
create index reward_payouts_phone_idx on private.tenant_reward_payouts(tenant_id,phone,created_at);
create function private.reward_tenant_active(tid uuid) returns boolean language sql stable security definer set search_path='' as $$
 select exists(select 1 from public.tenant_reward_features f join public.tenants t on t.id=f.tenant_id where t.id=tid and f.enabled and t.delivery_mode='android_device' and t.status in ('active','trial') and coalesce(case when t.status='active' then t.current_period_end else coalesce(t.trial_ends_at,t.current_period_end) end,'infinity'::timestamptz)>now());
$$;
revoke all on function private.reward_tenant_active(uuid) from public,anon,authenticated;
-- Snapshot at purchase, not at redemption. Only service-side paid order creation.
create function private.capture_tenant_reward() returns trigger language plpgsql security definer set search_path='' as $$
declare p text; r public.tenant_reward_packages%rowtype;
begin
 if current_setting('role',true) is distinct from 'service_role' or coalesce(new.payment_source,'') not in ('ussd_online','sms_offline') or new.is_manual is true or new.tx_id is null or btrim(new.tx_id)='' or new.selling_price<=0 or not private.reward_tenant_active(new.tenant_id) then return new; end if;
 p:=regexp_replace(coalesce(new.customer_phone,''),'[^0-9]','','g'); if length(p)=12 and left(p,3)='252' then p:=substring(p from 4);end if;
 if p !~ '^[0-9]{9}$' then return new;end if;
 select * into r from public.tenant_reward_packages where tenant_id=new.tenant_id and package_id=new.package_id and points>0;
 if found then
 insert into private.tenant_reward_earnings(tenant_id,order_id,phone,tx_id,package_name,points,value,unit)
 values(new.tenant_id,new.id,p,btrim(new.tx_id),new.package_name,r.points,r.reward_value,r.unit) on conflict do nothing;
 end if;
 return new;
end; $$;
revoke all on function private.capture_tenant_reward() from public,anon,authenticated;
create trigger capture_tenant_reward after insert on public.orders for each row execute function private.capture_tenant_reward();
create function private.reward_deduct(tid uuid,rid uuid) returns boolean language plpgsql security definer set search_path='' as $$
declare r private.tenant_reward_payouts%rowtype; used bigint; u numeric; g numeric;
begin
 select * into r from private.tenant_reward_payouts where tenant_id=tid and id=rid and status='reserved';
 if not found then return false;end if;
 perform pg_advisory_xact_lock(hashtextextended(tid::text||':'||r.phone,92721));
 select * into r from private.tenant_reward_payouts where tenant_id=tid and id=rid and status='reserved' for update;
 if not found then return false;end if;
 if r.kind='internet' then
 if not exists(select 1 from public.orders o where o.tenant_id=tid and o.id=r.delivery_order_id and o.delivery_status='delivered' and o.status in ('completed','paid')) or not exists(select 1 from public.delivery_queue q where q.tenant_id=tid and q.order_id=r.delivery_order_id) or exists(select 1 from public.delivery_queue q where q.tenant_id=tid and q.order_id=r.delivery_order_id and (q.status is distinct from 'completed' or q.completed_at is null or q.dispatched_at is null or nullif(btrim(q.provider_response),'') is null)) then return false;end if;
 end if;
 select coalesce(sum(points),0) into used from private.tenant_reward_payouts where tenant_id=tid and phone=r.phone and status='fulfilled';
 with e as(select points,value,unit,coalesce(sum(points) over(order by approved_at,order_id rows between unbounded preceding and 1 preceding),0) prior from private.tenant_reward_earnings where tenant_id=tid and phone=r.phone and status='earned'),
 a as(select unit,round(value*greatest(0,least(points,used+r.points-prior))/points,4)-round(value*greatest(0,least(points,used-prior))/points,4) amount from e)
 select coalesce(sum(amount) filter(where unit='USD'),0),coalesce(sum(amount) filter(where unit='GB'),0) into u,g from a;
 update private.tenant_reward_payouts set status='fulfilled',finished_at=now(),deducted_usd=u,deducted_gb=g where tenant_id=tid and id=rid;
 return true;
end; $$;
revoke all on function private.reward_deduct(uuid,uuid) from public,anon,authenticated;
create function private.settle_tenant_reward() returns trigger language plpgsql security definer set search_path='' as $$
declare rid uuid;
begin
 if current_setting('role',true)='service_role' and new.delivery_status='delivered' then
 select id into rid from private.tenant_reward_payouts where tenant_id=new.tenant_id and delivery_order_id=new.id and status='reserved';
 if found then
 begin perform private.reward_deduct(new.tenant_id,rid);exception when others then raise warning 'Reward settlement requires review: %',sqlstate;end;
 end if;
 end if;
 return new;
end; $$;
revoke all on function private.settle_tenant_reward() from public,anon,authenticated;
create trigger settle_tenant_reward after update of delivery_status,status on public.orders for each row when(new.delivery_status='delivered') execute function private.settle_tenant_reward();
create function private.reward_admin(p_action text,p_phone text default null,p_order uuid default null,p_request uuid default null,p_points int default null,p_kind text default null,p_amount numeric default null,p_package uuid default null) returns jsonb
language plpgsql security definer set search_path='' as $$
declare tid uuid:=public.current_request_tenant_id(); uid uuid:=auth.uid(); earning_row private.tenant_reward_earnings%rowtype; old private.tenant_reward_payouts%rowtype;
 pkg public.data_packages_config%rowtype; provider text; tpl text; pin text; code text; cost text; oid uuid; available bigint; token uuid; slot int;
begin
 if tid is null or uid is null or not private.shop_owner(tid) or not private.reward_tenant_active(tid) then raise exception 'Rewards permission denied' using errcode='42501';end if;
 if p_action='list' then
 return jsonb_build_object('customers',coalesce((select jsonb_agg(to_jsonb(x)) from (select e.phone,sum(e.points) filter(where e.status='earned') earned,coalesce((select sum(p.points) from private.tenant_reward_payouts p where p.tenant_id=tid and p.phone=e.phone and p.status in ('reserved','fulfilled')),0) used from private.tenant_reward_earnings e where e.tenant_id=tid and (e.status='earned' or exists(select 1 from public.orders o where o.tenant_id=tid and o.id=e.order_id and o.delivery_status='delivered')) and (p_phone is null or e.phone like '%'||p_phone||'%') group by e.phone order by e.phone limit 100)x),'[]'::jsonb));
 end if;
 if p_phone is null or p_phone !~ '^[0-9]{9}$' then raise exception 'Invalid phone';end if;
 perform pg_advisory_xact_lock(hashtextextended(tid::text||':'||p_phone,92721));
 if p_action='detail' then
 return jsonb_build_object('earnings',coalesce((select jsonb_agg(to_jsonb(x)) from (select e.order_id,e.package_name,e.points,e.value,e.unit,e.status,e.created_at from private.tenant_reward_earnings e where e.tenant_id=tid and e.phone=p_phone and (e.status='earned' or exists(select 1 from public.orders o where o.tenant_id=tid and o.id=e.order_id and o.delivery_status='delivered')) order by created_at desc limit 100)x),'[]'::jsonb),'payouts',coalesce((select jsonb_agg(to_jsonb(x)) from (select id,kind,amount,label,points,status,created_at,finished_at from private.tenant_reward_payouts where tenant_id=tid and phone=p_phone order by created_at desc limit 100)x),'[]'::jsonb));
 elsif p_action='access' then
 if not exists(select 1 from private.tenant_reward_earnings where tenant_id=tid and phone=p_phone) then raise exception 'Unknown rewards account';end if;
 insert into private.tenant_reward_access(tenant_id,phone) values(tid,p_phone) on conflict(tenant_id,phone) do update set token=gen_random_uuid() returning tenant_reward_access.token into token;
 return jsonb_build_object('token',token);
 elsif p_action='approve' then
 select * into earning_row from private.tenant_reward_earnings where tenant_id=tid and phone=p_phone and order_id=p_order for update;
 if not found then raise exception 'Order not eligible';end if;
 if earning_row.status='earned' then return jsonb_build_object('status','earned');end if;
 if not exists(select 1 from public.orders o join public.payment_receipts r on r.tenant_id=o.tenant_id and r.matched_order_id=o.id where o.tenant_id=tid and o.id=p_order and o.delivery_status='delivered' and o.tx_id=earning_row.tx_id and r.status='matched' and r.amount=o.selling_price) then raise exception 'Verified payment and delivery required';end if;
 update private.tenant_reward_earnings set status='earned',approved_by=uid,approved_at=now() where tenant_id=tid and order_id=p_order;
 return jsonb_build_object('status','earned');
 elsif p_action='cancel' then
 select * into old from private.tenant_reward_payouts where tenant_id=tid and id=p_request and phone=p_phone and status='reserved' for update;
 if not found or old.kind<>'internet' or not exists(select 1 from public.delivery_queue where tenant_id=tid and order_id=old.delivery_order_id) or exists(select 1 from public.delivery_queue where tenant_id=tid and order_id=old.delivery_order_id and (status not in ('failed','cancelled') or dispatched_at is not null)) then raise exception 'Delivery may have occurred; do not release points';end if;
 update private.tenant_reward_payouts set status='cancelled',finished_at=now() where tenant_id=tid and id=p_request;
 return jsonb_build_object('status','cancelled');
 elsif p_action<>'pay' then raise exception 'Invalid action';end if;
 if p_request is null or p_points is null or p_points not between 1 and 1000000 or p_kind is null or p_kind not in ('cash','internet') then raise exception 'Invalid payout';end if;
 select * into old from private.tenant_reward_payouts where tenant_id=tid and id=p_request;
 if found then
 if old.phone<>p_phone or old.points<>p_points or old.kind<>p_kind then raise exception 'Request conflict';end if;
 return jsonb_build_object('status',old.status);
 end if;
 if exists(select 1 from private.tenant_reward_payouts where tenant_id=tid and phone=p_phone and status='reserved') then raise exception 'Reward already pending';end if;
 select coalesce(sum(points),0)-(select coalesce(sum(points),0) from private.tenant_reward_payouts where tenant_id=tid and phone=p_phone and status in ('fulfilled','reserved')) into available from private.tenant_reward_earnings where tenant_id=tid and phone=p_phone and status='earned';
 if available<p_points then raise exception 'Insufficient approved points';end if;
 if p_kind='cash' then
 if p_amount is null or p_amount<=0 or p_amount>1000000 or round(p_amount,4)<>p_amount then raise exception 'Invalid cash amount';end if;
 insert into private.tenant_reward_payouts(tenant_id,id,phone,points,kind,amount,label,status,created_by) values(tid,p_request,p_phone,p_points,'cash',p_amount,'Lacag','reserved',uid);
 perform private.reward_deduct(tid,p_request);return jsonb_build_object('status','fulfilled');
 end if;
 select * into pkg from public.data_packages_config where tenant_id=tid and id=p_package and is_active and not is_discovery_root;
 if not found or pkg.cost_price<=0 or pkg.selling_price<=0 or round(pkg.cost_price,2)<>pkg.cost_price then raise exception 'Package unavailable';end if;
 select lower(trim(provider_name)) into provider from public.providers_config where tenant_id=tid and id=pkg.provider_id and is_active;
 if provider is null or provider not in ('hormuud','somnet','somtel','amtel') then raise exception 'Provider not supported for automatic rewards';end if;
 if exists(select 1 from public.package_delivery_rules where tenant_id=tid and source_package_id=p_package) then raise exception 'Linked bundle not supported for rewards';end if;
 select coalesce(nullif(trim(code_template),''),nullif(trim(ussd_code),'')),sim_password into tpl,pin from public.delivery_instructions where tenant_id=tid and provider_id=pkg.provider_id and (package_id=p_package or (package_id is null and (category_id=pkg.category_id or category_id is null))) order by case when package_id=p_package then 1 when category_id=pkg.category_id then 2 else 3 end,created_at desc limit 1;
 tpl:=coalesce(tpl,pkg.ussd_code);
 if tpl is null or position('{receiver_phone}' in tpl)=0 or (position('{sim_password}' in tpl)>0 and coalesce(pin,'') !~ '^[0-9]{3,12}$') then raise exception 'Delivery instruction not configured';end if;
 cost:=case when trunc(pkg.cost_price)=pkg.cost_price then trunc(pkg.cost_price)::text when pkg.cost_price<1 then '0'||lpad((pkg.cost_price*100)::int::text,2,'0') else trunc(pkg.cost_price)::text||'*'||lpad(((pkg.cost_price-trunc(pkg.cost_price))*100)::int::text,2,'0') end;
 code:=replace(replace(replace(replace(tpl,'{receiver_phone}',p_phone),'{cost_price}',cost),'{sim_password}',coalesce(pin,'')),'{package_code}',coalesce(pkg.ussd_code,''));
 if code ~ '[{}]' or split_part(code,'|',1) !~ '^\*[0-9*]+#$' then raise exception 'Invalid configured delivery template';end if;
 select case when d.sim1_enabled and lower(coalesce(d.sim1_provider,d.provider_name))=provider then 0 else 1 end into slot from public.android_devices d where d.tenant_id=tid and d.is_active and d.archived_at is null and d.delivery_blocked_at is null and ((d.sim1_enabled and lower(coalesce(d.sim1_provider,d.provider_name))=provider) or (d.sim2_enabled and lower(d.sim2_provider)=provider)) order by d.last_ping_at desc nulls last limit 1;
 if not found then raise exception 'No enabled delivery SIM';end if;
 insert into public.orders(tenant_id,provider_id,package_id,package_name,data_amount,customer_phone,sender_phone,receiver_phone,selling_price,cost_price,payment_source,status,delivery_status,is_manual,delivery_notes)
 values(tid,pkg.provider_id,pkg.id,pkg.package_name,pkg.data_amount,p_phone,p_phone,p_phone,0,pkg.cost_price,'reward','completed','queued',true,'Reward: no customer payment') returning id into oid;
 insert into private.tenant_reward_payouts(tenant_id,id,phone,points,kind,amount,label,status,delivery_order_id,created_by) values(tid,p_request,p_phone,p_points,'internet',pkg.selling_price,pkg.package_name||' · '||pkg.data_amount,'reserved',oid,uid);
 insert into public.delivery_queue(tenant_id,order_id,provider_name,receiver_phone,ussd_code,sim_slot,status) values(tid,oid,provider,p_phone,code,slot,'pending');
 return jsonb_build_object('status','reserved');
end; $$;
revoke all on function private.reward_admin(text,text,uuid,uuid,int,text,numeric,uuid) from public,anon,authenticated;
grant execute on function private.reward_admin(text,text,uuid,uuid,int,text,numeric,uuid) to authenticated;
create function public.tenant_reward_admin(p_action text,p_phone text default null,p_order uuid default null,p_request uuid default null,p_points int default null,p_kind text default null,p_amount numeric default null,p_package uuid default null) returns jsonb language sql security invoker set search_path='' as $$ select private.reward_admin(p_action,p_phone,p_order,p_request,p_points,p_kind,p_amount,p_package); $$;
revoke all on function public.tenant_reward_admin(text,text,uuid,uuid,int,text,numeric,uuid) from public,anon,authenticated;
grant execute on function public.tenant_reward_admin(text,text,uuid,uuid,int,text,numeric,uuid) to authenticated;

-- Customer reads require a private, rotating receipt code issued after identity review.
create function private.reward_customer(p_phone text,p_token uuid) returns jsonb language plpgsql stable security definer set search_path='' as $$
declare tid uuid:=public.current_request_tenant_id(); earned bigint; used bigint; u numeric; g numeric;
begin
 if tid is null or not private.reward_tenant_active(tid) or not exists(select 1 from private.tenant_reward_access where tenant_id=tid and phone=p_phone and token=p_token) then raise exception 'Invalid rewards access' using errcode='42501';end if;
 select coalesce(sum(points),0),coalesce(sum(value) filter(where unit='USD'),0),coalesce(sum(value) filter(where unit='GB'),0) into earned,u,g from private.tenant_reward_earnings where tenant_id=tid and phone=p_phone and status='earned';
 select coalesce(sum(points),0),u-coalesce(sum(deducted_usd),0),g-coalesce(sum(deducted_gb),0) into used,u,g from private.tenant_reward_payouts where tenant_id=tid and phone=p_phone and status='fulfilled';
 return jsonb_build_object('points',greatest(0,earned-used),'usd',greatest(0,u),'gb',greatest(0,g),'held',coalesce((select sum(points) from private.tenant_reward_payouts where tenant_id=tid and phone=p_phone and status='reserved'),0),'history',coalesce((select jsonb_agg(to_jsonb(x)) from (select package_name,points,status,created_at from private.tenant_reward_earnings e where tenant_id=tid and phone=p_phone and (status='earned' or exists(select 1 from public.orders o where o.tenant_id=tid and o.id=e.order_id and o.delivery_status='delivered')) order by created_at desc limit 50)x),'[]'::jsonb),'rewards',coalesce((select jsonb_agg(to_jsonb(x)) from (select label,kind,amount,points,finished_at from private.tenant_reward_payouts where tenant_id=tid and phone=p_phone and status='fulfilled' order by finished_at desc limit 50)x),'[]'::jsonb));
end; $$;
revoke all on function private.reward_customer(text,uuid) from public,anon,authenticated;
grant usage on schema private to anon,authenticated;
grant execute on function private.reward_customer(text,uuid) to anon,authenticated;
create function public.tenant_reward_customer(p_phone text,p_token uuid) returns jsonb language sql stable security invoker set search_path='' as $$ select private.reward_customer(p_phone,p_token); $$;
revoke all on function public.tenant_reward_customer(text,uuid) from public,anon,authenticated;
grant execute on function public.tenant_reward_customer(text,uuid) to anon,authenticated;
