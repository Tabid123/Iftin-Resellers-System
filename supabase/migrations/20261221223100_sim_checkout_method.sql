alter table public.tenant_sim_features
  add column if not exists waafipay_enabled boolean not null default false,
  add column if not exists whatsapp_number text;
alter table public.tenant_sim_features drop constraint if exists sim_checkout_valid;
alter table public.tenant_sim_features add constraint sim_checkout_valid check (
  (whatsapp_number is null or whatsapp_number ~ '^[1-9][0-9]{7,14}$')
  and (not enabled or waafipay_enabled or whatsapp_number is not null)
);

alter policy sim_orders_insert on public.sim_card_orders with check (
  tenant_id = public.current_request_tenant_id()
  and exists (select 1 from public.tenant_sim_features f
              where f.tenant_id = sim_card_orders.tenant_id and f.enabled and f.waafipay_enabled)
  and payment_status = 'pending' and order_status = 'new'
  and waafipay_transaction_id is null and waafipay_reference_id is null and waafipay_response is null
);
