-- Rewards is opt-in, isolated by tenant, and never enabled by default.
create table public.tenant_reward_features (
 tenant_id uuid primary key references public.tenants(id) on delete cascade,
 enabled boolean not null default false
);
alter table public.tenant_reward_features enable row level security;
revoke all on public.tenant_reward_features from public,anon,authenticated;
grant select on public.tenant_reward_features to anon,authenticated;
grant insert,update on public.tenant_reward_features to authenticated;
grant all on public.tenant_reward_features to service_role;
create policy rewards_feature_read on public.tenant_reward_features for select using (tenant_id=public.current_request_tenant_id() or public.is_super_admin());
create policy rewards_feature_insert on public.tenant_reward_features for insert to authenticated with check (public.is_super_admin());
create policy rewards_feature_update on public.tenant_reward_features for update to authenticated using (public.is_super_admin()) with check (public.is_super_admin());
create function public.rewards_is_enabled() returns boolean language sql stable security invoker set search_path='' as $$
 select exists(select 1 from public.tenant_reward_features f where f.tenant_id=public.current_request_tenant_id() and f.enabled);
$$;
revoke all on function public.rewards_is_enabled() from public;
grant execute on function public.rewards_is_enabled() to anon,authenticated;

-- Separate catalog settings: cannot modify package pricing or delivery configuration.
create table public.tenant_reward_packages (
 tenant_id uuid not null references public.tenants(id) on delete cascade,
 package_id uuid not null references public.data_packages_config(id) on delete cascade,
 points integer not null default 0 check(points between 0 and 1000000),
 reward_value numeric(14,4) not null default 0 check(reward_value between 0 and 1000000),
 unit text not null default 'USD' check(unit in ('USD','GB')),
 primary key(tenant_id,package_id)
);
alter table public.tenant_reward_packages enable row level security;
revoke all on public.tenant_reward_packages from public,anon,authenticated;
grant select on public.tenant_reward_packages to anon,authenticated;
grant insert,update on public.tenant_reward_packages to authenticated;
grant all on public.tenant_reward_packages to service_role;
create policy rewards_catalog_read on public.tenant_reward_packages for select using (tenant_id=public.current_request_tenant_id() and public.rewards_is_enabled());
create policy rewards_catalog_insert on public.tenant_reward_packages for insert to authenticated with check (
 tenant_id=public.current_request_tenant_id() and public.rewards_is_enabled() and private.shop_owner(tenant_id)
 and exists(select 1 from public.data_packages_config p where p.id=package_id and p.tenant_id=tenant_reward_packages.tenant_id)
);
create policy rewards_catalog_update on public.tenant_reward_packages for update to authenticated using (
 tenant_id=public.current_request_tenant_id() and public.rewards_is_enabled() and private.shop_owner(tenant_id)
) with check (
 tenant_id=public.current_request_tenant_id() and public.rewards_is_enabled() and private.shop_owner(tenant_id)
 and exists(select 1 from public.data_packages_config p where p.id=package_id and p.tenant_id=tenant_reward_packages.tenant_id)
);
