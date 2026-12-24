-- Banner flash root cause (2026-12-24): iftin_banner_is_enabled() resolved
-- the tenant from the x-tenant-id header and coalesced to TRUE when no
-- tenant was resolved. Verified live: RPC with no header -> true, with a
-- fake tenant header -> true. On first frames / packaged identity the
-- header is not set yet, so OFF tenants saw the Iftin banner flash, then
-- disappear once the tenant resolved and the RPC answered false.
--
-- Fix: explicit tenant parameter, and unknown tenant = false (hidden),
-- never true. Existing tenants keep their stored toggle (default true).

create or replace function public.iftin_banner_is_enabled(p_tenant_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select coalesce(
    (select t.show_iftin_banner
       from public.tenants t
      where t.id = p_tenant_id),
    false
  );
$$;

revoke all on function public.iftin_banner_is_enabled(uuid) from public;
grant execute on function public.iftin_banner_is_enabled(uuid) to anon, authenticated;

-- Old no-arg overload (old APKs/bundles): unresolved tenant must NOT
-- default to true anymore; that default was the flash.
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
    false
  );
$$;

revoke all on function public.iftin_banner_is_enabled() from public;
grant execute on function public.iftin_banner_is_enabled() to anon, authenticated;
