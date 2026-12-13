create table public.tenant_app_store_tracking (
  tenant_id uuid primary key references public.tenants(id) on delete cascade,
  stage text not null check (stage in ('unmarked', 'paid', 'submitted', 'published'))
);
alter table public.tenant_app_store_tracking enable row level security;
revoke all on public.tenant_app_store_tracking from public, anon, authenticated;
grant select, insert, update on public.tenant_app_store_tracking to authenticated;
create policy "Super admins manage App Store tracking"
on public.tenant_app_store_tracking for all to authenticated
using ((select public.is_super_admin()))
with check ((select public.is_super_admin()));

