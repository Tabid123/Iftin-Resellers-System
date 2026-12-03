-- Tenant-local control for new automatic Amtel orders; disabling never retries an in-flight purchase.
create or replace function public.amtel_admin_set_active(p_tenant_id uuid,p_is_active boolean) returns jsonb
language plpgsql security definer set search_path='' as $$
declare r private.tenant_amtel_integrations%rowtype;
begin
 if p_tenant_id is null or p_is_active is null then raise exception 'invalid_request';end if;
 perform pg_advisory_xact_lock(hashtextextended(p_tenant_id::text,45721));
 select * into r from private.tenant_amtel_integrations where tenant_id=p_tenant_id for update;
 if not found then raise exception 'credentials_not_configured';end if;
 if p_is_active then
  if r.connection_status<>'connected' or r.last_tested_at is null then raise exception 'test_connection_required';end if;
  if not exists(select 1 from private.amtel_dispatch_runtime where singleton and enabled) then raise exception 'dispatch_not_ready';end if;
  if not exists(select 1 from public.tenants t where t.id=p_tenant_id and not coalesce(t.is_demo,false) and t.delivery_mode='android_device' and ((t.status='active' and coalesce(t.current_period_end,'infinity'::timestamptz)>now()) or (t.status='trial' and coalesce(t.trial_ends_at,'infinity'::timestamptz)>now()))) then raise exception 'tenant_not_eligible';end if;
  if not exists(select 1 from private.tenant_amtel_package_map m join private.amtel_offer_catalog a on a.offer_id=m.offer_id join public.data_packages_config d on d.id=m.package_id and d.tenant_id=m.tenant_id and d.is_active and d.cost_price=a.amount join public.providers_config p on p.id=d.provider_id and p.tenant_id=d.tenant_id and p.is_active and lower(btrim(p.provider_name))='amtel' where m.tenant_id=p_tenant_id and not exists(select 1 from public.package_delivery_rules x where x.tenant_id=m.tenant_id and x.source_package_id=m.package_id and x.is_active)) then raise exception 'valid_offer_mapping_required';end if;
 end if;
 update private.tenant_amtel_integrations set is_active=p_is_active,updated_at=now() where tenant_id=p_tenant_id;
 return public.amtel_admin_status(p_tenant_id);
end;$$;
revoke all on function public.amtel_admin_set_active(uuid,boolean) from public,anon,authenticated;
grant execute on function public.amtel_admin_set_active(uuid,boolean) to service_role;
