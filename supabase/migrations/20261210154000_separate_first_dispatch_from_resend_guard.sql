-- Separate the role check into its own statement: PostgreSQL need not evaluate
-- the operands of an AND left-to-right. The worker must never invoke the
-- authenticated-only resend RPC during first dispatch or fulfillment updates.
create or replace function public.guard_verified_order_resend()
returns trigger
language plpgsql security invoker set search_path=''
as $$
begin
  if current_user <> 'authenticated' then
    return new;
  end if;
  if new.order_id is not null and exists (
    select 1 from public.orders o where o.id=new.order_id
      and o.tenant_id=new.tenant_id and o.delivery_notes like 'Dib loo diray %'
  ) and not public.can_resend_verified_order(new.order_id) then
    raise exception 'Resend requires a verified payment' using errcode='23514';
  end if;
  return new;
end $$;

create or replace function public.guard_verified_order_resend_update()
returns trigger
language plpgsql security invoker set search_path=''
as $$
begin
  if current_user <> 'authenticated' then
    return new;
  end if;
  if new.delivery_notes is distinct from old.delivery_notes
    and new.delivery_notes like 'Dib loo diray %'
    and not public.can_resend_verified_order(old.id) then
    raise exception 'Resend requires a verified payment' using errcode='23514';
  end if;
  return new;
end $$;
