create table public.native_app_feature_catalog (
 feature_key text primary key check (feature_key ~ '^[a-z][a-z0-9_]{0,63}$'),
 label text not null check (length(label) between 1 and 100),
 default_enabled boolean not null default false
);
create table public.tenant_native_app_features (
 tenant_id uuid not null references public.tenants(id) on delete cascade,
 feature_key text not null references public.native_app_feature_catalog(feature_key) on delete cascade,
 enabled boolean not null,
 primary key (tenant_id,feature_key)
);
create table public.tenant_native_app_config (
 tenant_id uuid primary key references public.tenants(id) on delete cascade,
 promotion_text text check (length(promotion_text)<=400),
 privacy_url text check (privacy_url is null or (length(privacy_url)<=500 and privacy_url ~ '^https://[^[:space:]]+$')),
 maintenance boolean not null default false,
 min_version_code integer not null default 0 check (min_version_code between 0 and 2100000000),
 latest_version_code integer not null default 0 check (latest_version_code between 0 and 2100000000),
 check (min_version_code<=latest_version_code)
);
alter table public.native_app_feature_catalog enable row level security;
alter table public.tenant_native_app_features enable row level security;
alter table public.tenant_native_app_config enable row level security;
revoke all on public.native_app_feature_catalog,public.tenant_native_app_features,public.tenant_native_app_config from public,anon,authenticated;
grant select on public.native_app_feature_catalog,public.tenant_native_app_features,public.tenant_native_app_config to anon,authenticated;
grant insert,update,delete on public.native_app_feature_catalog,public.tenant_native_app_features,public.tenant_native_app_config to authenticated;
create policy native_app_catalog_read on public.native_app_feature_catalog for select to anon,authenticated using (true);
create policy native_app_catalog_admin on public.native_app_feature_catalog for all to authenticated using (public.is_super_admin()) with check (public.is_super_admin());
create policy native_app_feature_read on public.tenant_native_app_features for select to anon,authenticated using (tenant_id=public.current_request_tenant_id() or public.is_super_admin());
create policy native_app_feature_admin on public.tenant_native_app_features for all to authenticated using (public.is_super_admin()) with check (public.is_super_admin());
create policy native_app_config_read on public.tenant_native_app_config for select to anon,authenticated using (tenant_id=public.current_request_tenant_id() or public.is_super_admin());
create policy native_app_config_admin on public.tenant_native_app_config for all to authenticated using (public.is_super_admin()) with check (public.is_super_admin());
insert into public.native_app_feature_catalog(feature_key,label,default_enabled) values ('ai_chatbot','AI Chatbot',true),('offline_mode','Offline Mode',true);
create trigger native_app_feature_revision after insert or update or delete on public.tenant_native_app_features for each row execute function native_catalog_internal.bump_revision();
create trigger native_app_config_revision after insert or update or delete on public.tenant_native_app_config for each row execute function native_catalog_internal.bump_revision();
notify pgrst,'reload schema';
