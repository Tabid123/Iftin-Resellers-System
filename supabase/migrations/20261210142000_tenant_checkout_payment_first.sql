-- Payment first: checkout attempts do not create orders.
-- Existing rows are untouched. Deploy only after provider staging checks.
alter table public.pending_online_payments
  add column if not exists checkout_payment_provider_id uuid;

create or replace function public.record_offline_checkout_attempt(
  p_attempt_id uuid, p_tenant_id uuid, p_customer text, p_sender text,
  p_receiver text, p_package uuid, p_provider uuid, p_payment_provider uuid,
  p_started_at timestamptz
) returns uuid
language plpgsql security invoker set search_path = ''
as $$
declare
  v_tenant uuid := public.effective_tenant_id();
  v_price numeric;
  v_payment text;
  v_existing uuid;
  v_customer text := right(regexp_replace(coalesce(p_customer,p_sender,''), '[^0-9]', '', 'g'),9);
  v_sender text := right(regexp_replace(coalesce(p_sender,''), '[^0-9]', '', 'g'),9);
  v_receiver text := right(regexp_replace(coalesce(p_receiver,''), '[^0-9]', '', 'g'),9);
  v_started timestamptz := least(coalesce(p_started_at,now()),now());
begin
  if v_tenant is null or p_tenant_id is distinct from v_tenant then
    raise exception 'Checkout tenant does not match' using errcode='42501';
  end if;
  if p_attempt_id is null or length(v_sender) <> 9 or length(v_receiver) <> 9
     or v_started < now() - interval '24 hours' then
    raise exception 'Invalid or expired checkout attempt' using errcode='22023';
  end if;
  select q.id into v_existing from public.pending_online_payments q
    where q.tenant_id=v_tenant and q.id=p_attempt_id
      and q.sender_phone=v_sender and q.receiver_phone=v_receiver
      and q.package_id=p_package and q.provider_id=p_provider
      and q.checkout_payment_provider_id=p_payment_provider;
  if found then return v_existing; end if;

  select p.selling_price into v_price
    from public.data_packages_config p
    where p.tenant_id=v_tenant and p.id=p_package and p.provider_id=p_provider and p.is_active;
  if v_price is null or v_price <= 0 then
    raise exception 'Offline checkout package is not available' using errcode='22023';
  end if;
  select p.provider_name into v_payment from public.payment_providers_config p
    where p.tenant_id=v_tenant and p.id=p_payment_provider and p.is_active;
  if nullif(trim(v_payment),'') is null then
    raise exception 'Offline payment method is not available' using errcode='22023';
  end if;

  insert into public.pending_online_payments
    (id,tenant_id,verified_phone,sender_phone,receiver_phone,provider_id,package_id,payment_provider,expected_amount,status,created_at,checkout_payment_provider_id)
  values
    (p_attempt_id,v_tenant,nullif(v_customer,''),v_sender,v_receiver,p_provider,p_package,v_payment,v_price,'pending',v_started,p_payment_provider)
  on conflict (id) do nothing;
  select q.id into v_existing from public.pending_online_payments q
    where q.tenant_id=v_tenant and q.id=p_attempt_id
      and q.sender_phone=v_sender and q.receiver_phone=v_receiver
      and q.package_id=p_package and q.provider_id=p_provider
      and q.checkout_payment_provider_id=p_payment_provider;
  if v_existing is null then
    raise exception 'Conflicting checkout attempt' using errcode='23505';
  end if;
  return v_existing;
end $$;

revoke all on function public.record_offline_checkout_attempt(uuid,uuid,text,text,text,uuid,uuid,uuid,timestamptz) from public;
grant execute on function public.record_offline_checkout_attempt(uuid,uuid,text,text,text,uuid,uuid,uuid,timestamptz) to anon, authenticated, service_role;

-- Divert valid legacy unpaid checkout writes into attempts; fail closed on invalid writes.
-- No historical rows are touched; their reconciliation remains separate.
create or replace function public.require_payment_before_order_insert()
returns trigger
language plpgsql security invoker set search_path=''
as $$
declare
  v_tenant uuid := coalesce(new.tenant_id,public.effective_tenant_id());
  v_payment uuid := new.payment_provider_id;
begin
  if coalesce(new.status,'pending_payment')='pending_payment' then
    -- Compatibility for already-installed APKs: keep payment matching alive
    -- without inserting anything into the tenant's orders table.
    if v_payment is null and nullif(trim(new.payment_number),'') is not null then
      select p.id into v_payment from public.payment_providers_config p
        where p.tenant_id=v_tenant and p.is_active and p.payment_number=new.payment_number
        order by p.id limit 1;
    end if;
    perform public.record_offline_checkout_attempt(
      new.id, v_tenant, new.customer_phone,
      new.sender_phone, new.receiver_phone, new.package_id, new.provider_id,
      v_payment, new.created_at
    );
    return null;
  end if;
  if current_user='anon' then
    raise exception 'Customer checkout cannot create orders directly' using errcode='42501';
  end if;
  return new;
end $$;
drop trigger if exists aa_require_payment_before_order_insert on public.orders;
create trigger aa_require_payment_before_order_insert before insert on public.orders
for each row execute function public.require_payment_before_order_insert();

create or replace function public.reject_unpaid_order_dispatch()
returns trigger
language plpgsql security invoker set search_path=''
as $$
begin
  if new.order_id is null then return new; end if;
  if not exists(select 1 from public.orders o where o.id=new.order_id
    and o.tenant_id=new.tenant_id and o.status is not null and o.status<>'pending_payment') then
    raise exception 'Payment must be confirmed before dispatch' using errcode='23514';
  end if;
  return new;
end $$;
drop trigger if exists zy_reject_unpaid_order_dispatch on public.delivery_queue;
create trigger zy_reject_unpaid_order_dispatch before insert or update of status on public.delivery_queue
for each row when (new.status in ('pending','processing','queued')) execute function public.reject_unpaid_order_dispatch();
