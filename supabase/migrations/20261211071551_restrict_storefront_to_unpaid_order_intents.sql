-- Anonymous customers can only register unpaid intents; server and staff policies are unchanged.
set local lock_timeout = '3s';
create policy storefront_orders_unpaid_only
on public.orders as restrictive for insert to anon
with check (
  status = 'pending_payment'
  and delivery_status in ('pending', 'config_missing')
  and coalesce(is_manual, false) = false
  and tx_id is null
  and delivered_at is null
  and (payment_source is null or payment_source = 'sms_offline')
  and external_ref is null and callback_url is null
  and discovery_id is null and discovery_root_id is null and discovery_menu_label is null
);
create policy storefront_checkout_unpaid_only
on public.pending_online_payments as restrictive for insert to anon
with check (status = 'pending' and matched_at is null);
