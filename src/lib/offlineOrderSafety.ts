// Storefront offline orders are unpaid intents, never payment evidence.
export function unpaidOfflineIntent(data: any, tenantId: string, id: string) {
  if (!tenantId || !id || !data || data.status !== 'pending_payment' ||
      data.delivery_status !== 'pending' || data.tx_id != null ||
      data.is_manual === true || data.delivered_at != null ||
      (data.tenant_id != null && data.tenant_id !== tenantId) ||
      (data.payment_source != null && data.payment_source !== 'sms_offline')) {
    return null;
  }
  return {
    id, tenant_id: tenantId,
    customer_phone: data.customer_phone,
    sender_phone: data.sender_phone,
    receiver_phone: data.receiver_phone,
    package_id: data.package_id,
    provider_id: data.provider_id,
    payment_provider_id: data.payment_provider_id,
    package_name: data.package_name,
    data_amount: data.data_amount,
    selling_price: data.selling_price,
    cost_price: data.cost_price,
    payment_number: data.payment_number,
    status: 'pending_payment',
    delivery_status: 'pending',
  };
}
export function offlineIntentSignature(data: any) {
  return JSON.stringify([data.sender_phone, data.receiver_phone, data.package_id,
    data.payment_provider_id, Number(data.selling_price).toFixed(2)]);
}
