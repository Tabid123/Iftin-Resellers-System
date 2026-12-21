-- SIM Cards selling is opt-in per tenant, enabled only by super admin
-- (Platform Admin > Features > SIM Cards). Default OFF for every tenant.
create table public.tenant_sim_features (
 tenant_id uuid primary key references public.tenants(id) on delete cascade,
 enabled boolean not null default false,
 plan_id uuid references public.subscription_plans(id) on delete set null,
 activated_at timestamptz,
 expires_at timestamptz
);
alter table public.tenant_sim_features enable row level security;
revoke all on public.tenant_sim_features from public,anon,authenticated;
grant select on public.tenant_sim_features to anon,authenticated;
grant insert,update on public.tenant_sim_features to authenticated;
grant all on public.tenant_sim_features to service_role;
create policy sim_feature_read on public.tenant_sim_features for select using (tenant_id=public.current_request_tenant_id() or public.is_super_admin());
create policy sim_feature_insert on public.tenant_sim_features for insert to authenticated with check (public.is_super_admin());
create policy sim_feature_update on public.tenant_sim_features for update to authenticated using (public.is_super_admin()) with check (public.is_super_admin());
create function public.sim_is_enabled() returns boolean language sql stable security invoker set search_path='' as $$
 select exists(select 1 from public.tenant_sim_features f where f.tenant_id=public.current_request_tenant_id() and f.enabled);
$$;
revoke all on function public.sim_is_enabled() from public;
grant execute on function public.sim_is_enabled() to anon,authenticated;

-- Payment providers a tenant admin may enable for SIM card checkout.
alter table public.payment_providers_config
 add column if not exists enabled_for_sim_cards boolean not null default true;

create table public.sim_cards_catalog (
 id uuid primary key default gen_random_uuid(),
 tenant_id uuid not null references public.tenants(id) on delete cascade,
 name text,
 sim_type text not null default 'STANDARD',
 number text not null,
 features text not null default '',
 popular boolean not null default false,
 is_active boolean not null default true,
 providers jsonb not null default '[]'::jsonb,
 sort_order integer not null default 0,
 sold_at timestamptz,
 created_at timestamptz not null default now(),
 updated_at timestamptz not null default now()
);
create index sim_cards_catalog_tenant_idx on public.sim_cards_catalog(tenant_id,sort_order);
alter table public.sim_cards_catalog enable row level security;
revoke all on public.sim_cards_catalog from public,anon,authenticated;
grant select on public.sim_cards_catalog to anon,authenticated;
grant insert,update,delete on public.sim_cards_catalog to authenticated;
grant all on public.sim_cards_catalog to service_role;
create policy sim_catalog_read on public.sim_cards_catalog for select using (
 (tenant_id=public.current_request_tenant_id() and public.sim_is_enabled())
 or public.is_super_admin()
);
create policy sim_catalog_insert on public.sim_cards_catalog for insert to authenticated with check (
 tenant_id=public.current_request_tenant_id() and public.sim_is_enabled() and private.shop_owner(tenant_id)
);
create policy sim_catalog_update on public.sim_cards_catalog for update to authenticated using (
 tenant_id=public.current_request_tenant_id() and public.sim_is_enabled() and private.shop_owner(tenant_id)
) with check (
 tenant_id=public.current_request_tenant_id() and public.sim_is_enabled() and private.shop_owner(tenant_id)
);
create policy sim_catalog_delete on public.sim_cards_catalog for delete to authenticated using (
 tenant_id=public.current_request_tenant_id() and public.sim_is_enabled() and private.shop_owner(tenant_id)
);

create table public.sim_card_orders (
 id uuid primary key default gen_random_uuid(),
 tenant_id uuid not null references public.tenants(id) on delete cascade,
 user_id uuid,
 full_name text not null,
 mother_name text not null,
 guarantor_phone text not null,
 date_of_birth date,
 sim_provider text,
 sim_number text not null,
 sim_type text,
 price numeric(14,2) not null default 0 check(price>=0),
 payment_provider text,
 payment_phone text,
 payment_status text not null default 'pending',
 order_status text not null default 'new',
 waafipay_transaction_id text,
 waafipay_reference_id text,
 waafipay_response jsonb,
 error_message text,
 created_at timestamptz not null default now(),
 updated_at timestamptz not null default now()
);
create index sim_card_orders_tenant_idx on public.sim_card_orders(tenant_id,created_at desc);
alter table public.sim_card_orders enable row level security;
revoke all on public.sim_card_orders from public,anon,authenticated;
grant select,insert on public.sim_card_orders to anon,authenticated;
grant update,delete on public.sim_card_orders to authenticated;
grant all on public.sim_card_orders to service_role;
-- Customers may create an order only for the current tenant while SIM is ON.
create policy sim_orders_insert on public.sim_card_orders for insert with check (
 tenant_id=public.current_request_tenant_id() and public.sim_is_enabled()
);
-- Order details (names, DOB, guarantor) are tenant-admin / super-admin only.
create policy sim_orders_read on public.sim_card_orders for select using (
 (tenant_id=public.current_request_tenant_id() and private.shop_owner(tenant_id))
 or public.is_super_admin()
);
create policy sim_orders_update on public.sim_card_orders for update to authenticated using (
 tenant_id=public.current_request_tenant_id() and private.shop_owner(tenant_id)
) with check (
 tenant_id=public.current_request_tenant_id() and private.shop_owner(tenant_id)
);
create policy sim_orders_delete on public.sim_card_orders for delete to authenticated using (
 tenant_id=public.current_request_tenant_id() and private.shop_owner(tenant_id)
);
