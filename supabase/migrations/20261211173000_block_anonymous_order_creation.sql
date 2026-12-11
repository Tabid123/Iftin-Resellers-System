-- Prevent storefront clients from creating unpaid orders directly.
-- Checkout intents remain in pending_online_payments; trusted server and staff flows are unchanged.
revoke insert on public.orders from anon;
drop policy if exists anon_orders_insert on public.orders;
drop policy if exists storefront_orders_unpaid_only on public.orders;
create policy storefront_orders_unpaid_only on public.orders as restrictive for insert to anon with check (false);

create or replace function private.guard_pending_order_delivery_status()
returns trigger language plpgsql set search_path='' as $$
begin
  if new.status='pending_payment' and new.delivery_status='delivered' then
    if tg_op='INSERT' then
      raise exception 'Payment verification required before marking delivered' using errcode='23514';
    end if;
    if old.status is distinct from new.status or old.delivery_status is distinct from new.delivery_status then
      raise exception 'Payment verification required before marking delivered' using errcode='23514';
    end if;
  end if;
  return new;
end;
$$;
revoke all on function private.guard_pending_order_delivery_status() from public, anon, authenticated;
drop trigger if exists zzzzz_guard_pending_order_delivery_status on public.orders;
create trigger zzzzz_guard_pending_order_delivery_status before insert or update on public.orders
for each row execute function private.guard_pending_order_delivery_status();
