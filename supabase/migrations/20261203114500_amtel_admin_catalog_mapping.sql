-- Admin-only Amtel offer mapping. No credential or price changes.
create or replace function public.amtel_admin_catalog(p_tenant_id uuid) returns jsonb language sql stable security definer set search_path='' as $$
select jsonb_build_object(
 'offers',coalesce((select jsonb_agg(to_jsonb(a) order by a.category,a.amount) from private.amtel_offer_catalog a),'[]'::jsonb),
 'packages',coalesce((select jsonb_agg(jsonb_build_object('id',d.id,'name',d.package_name,'amount',d.cost_price,'offer_id',m.offer_id,'category',c.category_name) order by c.category_name,d.cost_price) from public.data_packages_config d join public.providers_config p on p.id=d.provider_id and p.tenant_id=d.tenant_id left join public.package_categories c on c.id=d.category_id and c.tenant_id=d.tenant_id left join private.tenant_amtel_package_map m on m.package_id=d.id and m.tenant_id=d.tenant_id where d.tenant_id=p_tenant_id and d.is_active and lower(btrim(p.provider_name))='amtel'),'[]'::jsonb));
$$;
create or replace function public.amtel_admin_map(p_tenant_id uuid,p_package_id uuid,p_offer_id integer) returns jsonb language plpgsql security definer set search_path='' as $$
begin
 perform pg_advisory_xact_lock(hashtextextended(p_tenant_id::text,45721));
 if exists(select 1 from private.tenant_amtel_integrations where tenant_id=p_tenant_id and is_active) then raise exception 'Disable Amtel delivery before changing mappings';end if;
 if not exists(select 1 from public.data_packages_config d join public.providers_config p on p.id=d.provider_id and p.tenant_id=d.tenant_id where d.id=p_package_id and d.tenant_id=p_tenant_id and d.is_active and lower(btrim(p.provider_name))='amtel') then raise exception 'Invalid tenant package';end if;
 if p_offer_id is null then delete from private.tenant_amtel_package_map where tenant_id=p_tenant_id and package_id=p_package_id;
 else
 if not exists(select 1 from public.data_packages_config d join private.amtel_offer_catalog a on a.offer_id=p_offer_id and a.amount=d.cost_price where d.id=p_package_id and d.tenant_id=p_tenant_id) then raise exception 'Offer price does not match package cost';end if;
 insert into private.tenant_amtel_package_map(tenant_id,package_id,offer_id) values(p_tenant_id,p_package_id,p_offer_id) on conflict(tenant_id,package_id) do update set offer_id=excluded.offer_id;
 end if;
 return public.amtel_admin_catalog(p_tenant_id);
end;$$;
revoke all on function public.amtel_admin_catalog(uuid),public.amtel_admin_map(uuid,uuid,integer) from public,anon,authenticated;
grant execute on function public.amtel_admin_catalog(uuid),public.amtel_admin_map(uuid,uuid,integer) to service_role;
