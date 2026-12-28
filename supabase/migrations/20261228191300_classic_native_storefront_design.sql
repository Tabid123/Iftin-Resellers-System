-- The existing Super Admin feature catalog supplies a tenant-specific toggle.
-- Default OFF: no previously deployed tenant changes design automatically.
insert into public.native_app_feature_catalog(feature_key, label, default_enabled)
values ('classic_storefront_20261221', 'Classic Design — 21 December', false)
on conflict (feature_key) do nothing;

-- User-selected rollout; leave any existing explicit choice intact.
insert into public.tenant_native_app_features(tenant_id, feature_key, enabled)
select id, 'classic_storefront_20261221', true from public.tenants where slug = 'hurdaaye'
on conflict (tenant_id, feature_key) do nothing;
