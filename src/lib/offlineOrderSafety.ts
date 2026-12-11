// Offline checkout is an unpaid intent, never proof of payment.
export function unpaidOfflineOrder(data: any, id: string) {
  return {
    id,
    customer_phone: data.customer_phone,
    sender_phone: data.sender_phone,
    receiver_phone: data.receiver_phone,
    package_id: data.package_id,
    provider_id: data.provider_id,
    payment_provider_id: data.payment_provider_id,
    package_name: data.package_name,
    data_amount: data.data_amount,
    selling_price: data.selling_price,
    payment_number: data.payment_number,
    status: 'pending_payment',
    delivery_status: 'pending',
    payment_source: 'sms_offline',
  };
}
export function offlineSignature(data: any) {
  return [data.sender_phone, data.receiver_phone, data.package_id, data.payment_provider_id, Number(data.selling_price).toFixed(2)].join('|');
}
export function isOrderIdConflict(error: {code?: string; message?: string}) {
  return error.code === '23505' && /"orders_pkey"/.test(error.message || '');
}
