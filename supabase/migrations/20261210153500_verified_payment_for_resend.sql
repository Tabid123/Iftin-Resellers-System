-- A Paid label alone does not authorize a deliberate resend.
create or replace function public.can_resend_verified_order(p_order_id uuid)
returns boolean
language sql stable security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.orders o
    where o.id=p_order_id
      and auth.uid() is not null
      and o.tenant_id=public.effective_tenant_id()
      and ids_security.staff_has_grants(o.tenant_id,array['manage_orders']::text[])
      and o.status in ('paid','completed')
      and o.selling_price>0
      and (
        exists (
          select 1 from public.payment_receipts r
          where r.tenant_id=o.tenant_id and r.matched_order_id=o.id
            and r.status='matched' and r.amount>0
            and abs(r.amount-o.selling_price)<0.005
            and nullif(trim(r.tx_id),'') is not null
            and (nullif(trim(o.tx_id),'') is null or r.tx_id=o.tx_id)
        )
        or exists (
          select 1 from public.waafipay_transactions w
          where w.tenant_id=o.tenant_id and w.order_id=o.id
            and w.status='approved' and w.environment='production'
            and w.approved_at is not null and w.currency='USD'
            and w.waafi_transaction_id=o.tx_id and w.amount=o.selling_price
        )
      )
  );
$$;
revoke all on function public.can_resend_verified_order(uuid) from public, anon, service_role;
grant execute on function public.can_resend_verified_order(uuid) to authenticated;

-- Check again at queue insert, including retries from older APKs.
-- Initial dispatch from the payment processor does not carry a resend marker.
create or replace function public.guard_verified_order_resend()
returns trigger
language plpgsql security invoker set search_path=''
as $$
begin
  if current_user='authenticated' and new.order_id is not null and exists (
    select 1 from public.orders o where o.id=new.order_id
      and o.tenant_id=new.tenant_id and o.delivery_notes like 'Dib loo diray %'
  ) and not public.can_resend_verified_order(new.order_id) then
    raise exception 'Resend requires a verified payment' using errcode='23514';
  end if;
  return new;
end $$;
drop trigger if exists zz_guard_verified_order_resend on public.delivery_queue;
create trigger zz_guard_verified_order_resend before insert on public.delivery_queue
for each row execute function public.guard_verified_order_resend();

-- Old clients used to change the payment label while setting the resend note.
-- Reject that write itself, not just the subsequent queue insert.
create or replace function public.guard_verified_order_resend_update()
returns trigger
language plpgsql security invoker set search_path=''
as $$
begin
  if current_user='authenticated'
    and new.delivery_notes is distinct from old.delivery_notes
    and new.delivery_notes like 'Dib loo diray %'
    and not public.can_resend_verified_order(old.id) then
    raise exception 'Resend requires a verified payment' using errcode='23514';
  end if;
  return new;
end $$;
drop trigger if exists zz_guard_verified_order_resend_update on public.orders;
create trigger zz_guard_verified_order_resend_update before update on public.orders
for each row execute function public.guard_verified_order_resend_update();
