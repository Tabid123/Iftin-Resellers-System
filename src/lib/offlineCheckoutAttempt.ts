export type OfflineCheckoutInput = {
  customer_phone?: string;
  sender_phone: string;
  receiver_phone: string;
  provider_id: string;
  package_id: string;
  payment_provider_id: string;
};

export type OfflineCheckoutAttempt = { id: string; startedAt: number; data: OfflineCheckoutInput };
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const phone = (value: string) => value.replace(/\D/g, '').slice(-9);
export const offlineCheckoutKey = (tenantId: string) => {
  if (!uuid.test(tenantId)) throw new Error('Tenant-ka lama aqoonsan.');
  return 'iftin_checkout_attempts_v1:' + tenantId.toLowerCase();
};

export function addOfflineCheckoutAttempt(
  current: OfflineCheckoutAttempt[], input: OfflineCheckoutInput, now: number, newId: () => string,
) {
  const data = {
    customer_phone: phone(input.customer_phone || input.sender_phone),
    sender_phone: phone(input.sender_phone),
    receiver_phone: phone(input.receiver_phone),
    provider_id: input.provider_id,
    package_id: input.package_id,
    payment_provider_id: input.payment_provider_id,
  };
  if (data.sender_phone.length !== 9 || data.receiver_phone.length !== 9 ||
      ![data.provider_id, data.package_id, data.payment_provider_id].every(value => uuid.test(value))) {
    throw new Error('Xogta xirmada ama habka lacagta lama helin.');
  }
  const duplicate = current.find(attempt =>
    now >= attempt.startedAt && now - attempt.startedAt < 3000 &&
    attempt.data.sender_phone === data.sender_phone &&
    attempt.data.receiver_phone === data.receiver_phone &&
    attempt.data.provider_id === data.provider_id &&
    attempt.data.package_id === data.package_id &&
    attempt.data.payment_provider_id === data.payment_provider_id,
  );
  if (duplicate) return { attempt: duplicate, created: false, queue: current };
  const attempt = { id: newId(), startedAt: now, data };
  return { attempt, created: true, queue: [...current, attempt] };
}

export const checkoutRpcArgs = (tenantId: string, attempt: OfflineCheckoutAttempt) => ({
  p_attempt_id: attempt.id,
  p_tenant_id: tenantId,
  p_customer: attempt.data.customer_phone ?? attempt.data.sender_phone,
  p_sender: attempt.data.sender_phone,
  p_receiver: attempt.data.receiver_phone,
  p_package: attempt.data.package_id,
  p_provider: attempt.data.provider_id,
  p_payment_provider: attempt.data.payment_provider_id,
  p_started_at: new Date(attempt.startedAt).toISOString(),
});
