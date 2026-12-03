
-- Each tenant owns its credentials. No master-template credential copying.
create table private.tenant_amtel_integrations (
 tenant_id uuid primary key references public.tenants(id) on delete cascade,
 account_phone text not null check(account_phone ~ '^25271[0-9]{7}$'),
 receiver_party text not null check(receiver_party ~ '^25271[0-9]{7}$'),
 third_party_id text not null,
 password_secret_id uuid not null,
 credential_secret_id uuid not null,
 pos_device_id text not null,
 connection_status text not null default 'untested' check(connection_status in ('untested','connected','failed')),
 is_active boolean not null default false check(not is_active or connection_status='connected'),
 revision uuid not null default gen_random_uuid(),
 last_tested_at timestamptz,
 last_error text,
 balance numeric,
 updated_at timestamptz not null default now()
);
alter table private.tenant_amtel_integrations enable row level security;
revoke all on private.tenant_amtel_integrations from public,anon,authenticated;
create table private.amtel_offer_catalog (
 offer_id integer primary key, category text not null, description text not null, amount numeric(10,2) not null check(amount>0)
);
alter table private.amtel_offer_catalog enable row level security;
revoke all on private.amtel_offer_catalog from public,anon,authenticated;
insert into private.amtel_offer_catalog values
 (30051,'Bulaal VIP','10 Hours Unlimited Data',0.25),(30024,'Bulaal VIP','36 Hours Unlimited Data',0.50),
 (30025,'Bulaal VIP','3 Days Unlimited Data',1),(30026,'Bulaal VIP','7 Days Unlimited Data',2.50),
 (30009,'Bulaal VIP','15 Days Unlimited Data',5.50),(30027,'Bulaal VIP','30 Days Unlimited Data',10),
 (30001,'Tanaad','500 MB No Expire',0.10),(30002,'Tanaad','1 GB No Expire',0.25),
 (30004,'Tanaad','2 GB No Expire',0.50),(30005,'Tanaad','4 GB No Expire',1),
 (30011,'Tanaad','13 GB No Expire',3),(30039,'Tanaad','25 GB No Expire',5),(30041,'Tanaad','51 GB No Expire',8),
 (30014,'Wadaag','15 GB 30 Days',3),(30015,'Wadaag','30 GB 30 Days',5),(30016,'Wadaag','65 GB 30 Days',10),
 (30028,'Intifaac','3 Days Unlimited Voice',0.10),(30029,'Intifaac','7 Days Unlimited Voice',0.25),
 (30030,'Intifaac','15 Days Unlimited Voice',0.50),(30031,'Intifaac','30 Days Unlimited Voice',1);
create table private.tenant_amtel_package_map (
 tenant_id uuid not null references public.tenants(id) on delete cascade,
 package_id uuid not null references public.data_packages_config(id) on delete cascade,
 offer_id integer not null references private.amtel_offer_catalog(offer_id),
 primary key(tenant_id,package_id)
);
alter table private.tenant_amtel_package_map enable row level security;
revoke all on private.tenant_amtel_package_map from public,anon,authenticated;
create function public.amtel_admin_status(p_tenant_id uuid) returns jsonb language sql stable security definer set search_path='' as $$
select coalesce((select jsonb_build_object('configured',true,'account_phone',account_phone,'receiver_party',receiver_party,'third_party_id',third_party_id,'pos_device_id',pos_device_id,'connection_status',connection_status,'is_active',is_active,'last_tested_at',last_tested_at,'last_error',last_error,'balance',balance,'mapped_packages',(select count(*) from private.tenant_amtel_package_map m where m.tenant_id=p_tenant_id)) from private.tenant_amtel_integrations where tenant_id=p_tenant_id),jsonb_build_object('configured',false,'connection_status','untested','is_active',false));
$$;
create function public.amtel_admin_save(p_tenant_id uuid,p_account_phone text,p_receiver_party text,p_third_party_id text,p_password text,p_security_credential text,p_pos_device_id text) returns jsonb language plpgsql security definer set search_path='' as $$
declare r private.tenant_amtel_integrations%rowtype; a uuid; b uuid;
begin
 if not exists(select 1 from public.tenants where id=p_tenant_id) then raise exception 'Invalid tenant';end if;
 if p_account_phone !~ '^25271[0-9]{7}$' or p_receiver_party !~ '^25271[0-9]{7}$' or length(trim(p_third_party_id)) not between 1 and 100 or length(trim(p_pos_device_id)) not between 1 and 100 then raise exception 'Invalid Amtel account fields';end if;
 perform pg_advisory_xact_lock(hashtextextended(p_tenant_id::text,45721));
 select * into r from private.tenant_amtel_integrations where tenant_id=p_tenant_id for update;
 if not found then
  if coalesce(length(p_password),0)=0 or coalesce(length(p_security_credential),0)=0 then raise exception 'Both credentials required';end if;
  a:=vault.create_secret(p_password,'amtel:password:'||p_tenant_id||':'||gen_random_uuid(),'Amtel caller password');
  b:=vault.create_secret(p_security_credential,'amtel:credential:'||p_tenant_id||':'||gen_random_uuid(),'Amtel security credential');
  insert into private.tenant_amtel_integrations(tenant_id,account_phone,receiver_party,third_party_id,password_secret_id,credential_secret_id,pos_device_id)
  values(p_tenant_id,p_account_phone,p_receiver_party,p_third_party_id,a,b,p_pos_device_id);
 else
  if r.is_active then raise exception 'Disable delivery before credential changes';end if;
  if coalesce(length(p_password),0)>0 then perform vault.update_secret(r.password_secret_id,p_password);end if;
  if coalesce(length(p_security_credential),0)>0 then perform vault.update_secret(r.credential_secret_id,p_security_credential);end if;
  update private.tenant_amtel_integrations set account_phone=p_account_phone,receiver_party=p_receiver_party,third_party_id=p_third_party_id,pos_device_id=p_pos_device_id,connection_status='untested',last_tested_at=null,last_error=null,balance=null,revision=gen_random_uuid(),updated_at=now() where tenant_id=p_tenant_id;
 end if;
 return public.amtel_admin_status(p_tenant_id);
end;$$;
create function public.amtel_admin_credentials(p_tenant_id uuid) returns jsonb language sql stable security definer set search_path='' as $$
select jsonb_build_object('account_phone',i.account_phone,'receiver_party',i.receiver_party,'third_party_id',i.third_party_id,'password',a.decrypted_secret,'security_credential',b.decrypted_secret,'pos_device_id',i.pos_device_id,'revision',i.revision,'is_active',i.is_active) from private.tenant_amtel_integrations i join vault.decrypted_secrets a on a.id=i.password_secret_id join vault.decrypted_secrets b on b.id=i.credential_secret_id where i.tenant_id=p_tenant_id;
$$;
create function public.amtel_admin_record_test(p_tenant_id uuid,p_revision uuid,p_connected boolean,p_balance numeric,p_error text) returns jsonb language plpgsql security definer set search_path='' as $$
begin
 update private.tenant_amtel_integrations set connection_status=case when p_connected then 'connected' else 'failed' end,is_active=case when p_connected then is_active else false end,balance=p_balance,last_tested_at=now(),last_error=left(p_error,300),updated_at=now() where tenant_id=p_tenant_id and revision=p_revision;
 if not found then raise exception 'Credentials changed; retest';end if;
 return public.amtel_admin_status(p_tenant_id);
end;$$;
create function private.cleanup_amtel_secrets() returns trigger language plpgsql security definer set search_path='' as $$
begin delete from vault.secrets where id in(old.password_secret_id,old.credential_secret_id);return old;end;$$;
create trigger cleanup_amtel_secrets before delete on private.tenant_amtel_integrations for each row execute function private.cleanup_amtel_secrets();
revoke all on function private.cleanup_amtel_secrets() from public,anon,authenticated;
revoke all on function public.amtel_admin_status(uuid),public.amtel_admin_save(uuid,text,text,text,text,text,text),public.amtel_admin_credentials(uuid),public.amtel_admin_record_test(uuid,uuid,boolean,numeric,text) from public,anon,authenticated;
grant execute on function public.amtel_admin_status(uuid),public.amtel_admin_save(uuid,text,text,text,text,text,text),public.amtel_admin_credentials(uuid),public.amtel_admin_record_test(uuid,uuid,boolean,numeric,text) to service_role;
