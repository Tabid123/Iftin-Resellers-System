create table if not exists public.native_firebase_configs (
 tenant_id uuid primary key references public.tenants(id) on delete cascade,
 package_id text not null unique,
 client_config jsonb not null,
 public_push_enabled boolean not null default false,
 updated_at timestamptz not null default now(),
 check (jsonb_typeof(client_config)='object')
);
alter table public.native_firebase_configs enable row level security;
revoke all on public.native_firebase_configs from public, anon, authenticated;
grant select,insert,update,delete on public.native_firebase_configs to service_role;