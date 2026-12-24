-- Super Admin per-tenant toggle for the Iftin Digital Solutions logo banner
-- (PR #164). Default ON: every existing and new reseller shows it until
-- Super Admin turns it off for that tenant (Reseller detail page, or the
-- checkbox on the Reseller Cusub form).
alter table public.tenants
  add column if not exists show_iftin_banner boolean not null default true;

-- Storefront (web + native) reads the flag through this RPC, same pattern
-- as rewards_is_enabled / shop_is_enabled. No tenant row / flag missing
-- means ON, so the banner never disappears by accident.
create or replace function public.iftin_banner_is_enabled()
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select coalesce(
    (select t.show_iftin_banner
       from public.tenants t
      where t.id = public.current_request_tenant_id()),
    true
  );
$$;

revoke all on function public.iftin_banner_is_enabled() from public;
grant execute on function public.iftin_banner_is_enabled() to anon, authenticated;
