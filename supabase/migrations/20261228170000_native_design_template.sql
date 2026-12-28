-- Second native design template (old Kaafiye), super-admin selectable per
-- tenant. Default xirmo: every existing tenant keeps the Xirmo design.
-- Website unchanged. RLS already exists on tenant_native_app_config:
-- anon/authenticated read own tenant, super admin writes.
alter table public.tenant_native_app_config
  add column if not exists design_template text not null default 'xirmo'
  check (design_template in ('xirmo', 'kaafiye'));

notify pgrst, 'reload schema';
