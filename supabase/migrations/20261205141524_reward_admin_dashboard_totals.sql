CREATE OR REPLACE FUNCTION private.reward_admin(p_action text, p_phone text DEFAULT NULL::text, p_order uuid DEFAULT NULL::uuid, p_request uuid DEFAULT NULL::uuid, p_points integer DEFAULT NULL::integer, p_kind text DEFAULT NULL::text, p_amount numeric DEFAULT NULL::numeric, p_package uuid DEFAULT NULL::uuid)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
declare tid uuid:=public.current_request_tenant_id(); uid uuid:=auth.uid(); earning_row private.tenant_reward_earnings%rowtype; old private.tenant_reward_payouts%rowtype;
 pkg public.data_packages_config%rowtype; provider text; tpl text; pin text; code text; cost text; oid uuid; available bigint; token uuid; slot int;
begin
 if tid is null or uid is null or not private.shop_owner(tid) or not private.reward_tenant_active(tid) then raise exception 'Rewards permission denied' using errcode='42501';end if;
 if p_action='list' then
 return (
 with earned_by_phone as (
 select e.phone,coalesce(sum(e.points) filter(where e.status='earned'),0) earned,
 count(*) filter(where e.status='earned') orders_count,
 coalesce(sum(e.value) filter(where e.status='earned' and e.unit='USD'),0) earned_usd,
 coalesce(sum(e.value) filter(where e.status='earned' and e.unit='GB'),0) earned_gb
 from private.tenant_reward_earnings e
 where e.tenant_id=tid and (e.status='earned' or exists(select 1 from public.orders o where o.tenant_id=tid and o.id=e.order_id and o.delivery_status='delivered'))
 group by e.phone
 ), paid_by_phone as (
 select phone,coalesce(sum(points) filter(where status in ('reserved','fulfilled')),0) used,
 coalesce(sum(deducted_usd) filter(where status='fulfilled'),0) used_usd,
 coalesce(sum(deducted_gb) filter(where status='fulfilled'),0) used_gb
 from private.tenant_reward_payouts where tenant_id=tid group by phone
 ), balances as (
 select e.phone,e.earned,coalesce(p.used,0) used,e.orders_count,
 greatest(0,e.earned-coalesce(p.used,0)) points,
 greatest(0,e.earned_usd-coalesce(p.used_usd,0)) usd,
 greatest(0,e.earned_gb-coalesce(p.used_gb,0)) gb
 from earned_by_phone e left join paid_by_phone p on p.phone=e.phone
 ), visible as (
 select * from balances where p_phone is null or phone like '%'||p_phone||'%' order by points desc,phone limit 100
 )
 select jsonb_build_object('customers',coalesce((select jsonb_agg(to_jsonb(v) order by v.points desc,v.phone) from visible v),'[]'::jsonb),
 'totals',(select jsonb_build_object('customers',count(*),'points',coalesce(sum(points),0),'usd',coalesce(sum(usd),0),'gb',coalesce(sum(gb),0)) from balances))
 );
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
end; $function$
;
