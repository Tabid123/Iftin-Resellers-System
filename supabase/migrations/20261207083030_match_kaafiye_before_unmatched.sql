create or replace function public.log_kaafiye_zaad_receipt() returns trigger language plpgsql set search_path='' as $$
declare candidate jsonb:=new.zaad_shilling_candidate; ref text:=candidate->>'reference'; existing_order uuid;
begin
 if ref is null or new.sms_sender<>'222' or new.sms_type<>'incoming' or not exists(select 1 from public.tenants where id=new.tenant_id and slug='kaafiye-market') then return new; end if;
 perform pg_advisory_xact_lock(hashtextextended(new.tenant_id::text||ref,0));
 if exists(select 1 from public.payment_receipts where tenant_id=new.tenant_id and tx_id=ref) then return new; end if;
 select id into existing_order from public.orders where tenant_id=new.tenant_id and tx_id=ref limit 1;
 insert into public.payment_receipts(tenant_id,sender_phone,amount,receiver_sim,sms_body,tx_id,status,matched_order_id,matching_strategy,created_at)
 values(new.tenant_id,candidate->>'sender_phone',(candidate->>'amount')::numeric,new.sim_number,new.sms_body,ref,case when existing_order is null then 'pending' else 'matched' end,existing_order,'zaad_shilling',new.created_at);
 return new;
end $$;

create or replace function public.fulfil_kaafiye_zaad(p_device text,p_body text,p_ref text) returns text language plpgsql security definer set search_path='' as $$
declare t uuid; r public.payment_receipts%rowtype; pay public.pending_online_payments%rowtype; reg public.offline_registrations%rowtype; pkg public.data_packages_config%rowtype; rule public.delivery_instructions%rowtype; oid uuid; receiver text; target uuid; network uuid; cnt int; received timestamptz; slot int;
begin
 select id into strict t from public.tenants where slug='kaafiye-market';
 if not exists(select 1 from public.tenant_members where tenant_id=t and user_id=auth.uid() and role in ('owner','admin')) then raise exception 'Unauthorized'; end if;
 if not exists(select 1 from public.android_devices where tenant_id=t and device_id=p_device and archived_at is null and is_active) then raise exception 'Unknown device'; end if;
 perform pg_advisory_xact_lock(hashtextextended(t::text||p_ref,0));
 select * into r from public.payment_receipts where tenant_id=t and tx_id=p_ref and matching_strategy='zaad_shilling' for update;
 if not found then return 'awaiting_log'; end if;
 if r.matched_order_id is not null or exists(select 1 from public.orders where tenant_id=t and tx_id=p_ref) then return 'already_matched'; end if;
 select s.received_at into received from public.sms_logs s where s.tenant_id=t and s.device_id=p_device and s.sms_sender='222' and s.sms_type='incoming' and s.tx_id=p_ref and s.sms_body=r.sms_body and starts_with(p_body,s.sms_body) and s.zaad_shilling_candidate->>'sender_phone'=r.sender_phone and (s.zaad_shilling_candidate->>'amount')::numeric=r.amount order by s.received_at limit 1;
 if received is null then return 'awaiting_log'; end if;
 if r.status not in ('pending','unmatched') then return 'review'; end if;
 <<matching>>
 begin
 if received < now()-interval '1 day' then exit matching; end if;
 perform pg_advisory_xact_lock(hashtextextended(t::text||r.sender_phone,1));
 select count(*) into cnt from public.pending_online_payments where tenant_id=t and sender_phone=r.sender_phone and lower(payment_provider)='zaad' and expected_amount=r.amount and status='pending' and created_at between received-interval '10 minutes' and received;
 if cnt>1 then exit matching; end if;
 if cnt=1 then
 select * into strict pay from public.pending_online_payments where tenant_id=t and sender_phone=r.sender_phone and lower(payment_provider)='zaad' and expected_amount=r.amount and status='pending' and created_at between received-interval '10 minutes' and received for update;
 receiver:=pay.receiver_phone; target:=pay.package_id; network:=pay.provider_id;
 else
 select * into strict reg from public.offline_registrations where tenant_id=t and is_active and sender_phone=r.sender_phone and created_at<=received;
 receiver:=reg.receiver_phone; target:=nullif(reg.package_id::text,'')::uuid; network:=reg.provider_id::uuid;
 end if;
 if receiver !~ '^65[0-9]{7}$' then exit matching; end if;
 select p.* into strict pkg from public.data_packages_config p join public.providers_config v on v.id=p.provider_id and v.tenant_id=t and v.is_active and lower(v.provider_name)='somtel' join public.package_categories c on c.id=p.category_id and c.tenant_id=t and c.is_active where p.tenant_id=t and p.provider_id=network and p.is_active and p.selling_price=r.amount and p.cost_price>0 and (target is null or p.id=target);
 select * into strict rule from public.delivery_instructions where tenant_id=t and provider_id=network and category_id=pkg.category_id and package_id is null and order_id is null and nullif(sim_password,'') is not null;
 select case when lower(sim2_provider)='somtel' and sim2_enabled then 1 when lower(sim1_provider)='somtel' and sim1_enabled then 0 end into slot from public.android_devices where tenant_id=t and device_id=p_device and archived_at is null;
 if slot is null then exit matching; end if;
 insert into public.orders(tenant_id,customer_phone,sender_phone,receiver_phone,package_id,provider_id,package_name,data_amount,selling_price,cost_price,payment_source,status,delivery_status,source,tx_id) values(t,coalesce(nullif(pay.verified_phone,''),r.sender_phone),r.sender_phone,receiver,pkg.id,network,pkg.package_name,pkg.data_amount,r.amount,pkg.cost_price,'Zaad','completed','pending',case when pay.id is null then 'offline' else 'web' end,p_ref) returning id into oid;
 insert into public.delivery_queue(tenant_id,order_id,provider_name,receiver_phone,ussd_code,status,sim_slot) values(t,oid,'somtel',receiver,replace(replace(replace(rule.code_template,'{receiver_phone}',receiver),'{cost_price}',trunc(pkg.cost_price*100)::text),'{sim_password}',rule.sim_password),'pending',slot);
 update public.payment_receipts set matched_order_id=oid,status='matched',processed_at=now() where id=r.id;
 update public.pending_online_payments set status='matched',matched_at=now() where id=pay.id;
 return 'queued';
exception when no_data_found or too_many_rows then
   null; -- No unique registration, package or delivery rule.
 end matching;
 update public.payment_receipts set status='unmatched', processed_at=now()
 where id=r.id and status='pending';
 return 'review';
end $$;
revoke all on function public.fulfil_kaafiye_zaad(text,text,text) from public,anon;
grant execute on function public.fulfil_kaafiye_zaad(text,text,text) to authenticated;
