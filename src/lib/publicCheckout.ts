/**
 * Anonymous, tenant-pinned checkout for local/Android-device resellers.
 * Never use the shared authenticated Supabase client for public checkout:
 * authenticated membership can resolve a different effective tenant.
 */
export type PublicCheckoutInput = {
  tenantId: string;
  providerId: string;
  packageId: string;
  paymentId: string;
  shownAmount: string;
  confirmedUssd: string;
  customerPhone: string;
  senderPhone: string;
  receiverPhone: string;
};

type PaymentRow = {
  id: string;
  provider_name: string;
  is_active: boolean;
  payment_number?: string | null;
  prefix_code?: string | null;
  ussd_prefix?: string | null;
  ussd_code_template?: string | null;
};

type CheckoutConfig = {
  url: string;
  publicKey: string;
  isCurrentTenant: () => boolean;
  fetcher?: typeof fetch;
  now?: () => number;
};

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const unavailable = 'Xirmadan hadda lama heli karo. Dib u fur xirmada.';
const changedPrice = 'Qiimaha xirmada ayaa is beddelay. Dib u fur xirmada.';
const changedPayment = 'Habka lacag-bixinta ayaa is beddelay. Dib u dooro.';
const unresolved = 'Ganacsiga lama xaqiijin. Dib u fur app-ka.';

function asRows(value: unknown): Record<string, any>[] {
  if (!Array.isArray(value)) throw new Error('Xogta adeegga lama helin. Mar kale isku day.');
  return value;
}

export async function preparePublicCheckout(
  config: CheckoutConfig,
  input: PublicCheckoutInput,
  buildDial: (payment: PaymentRow, amount: number) => string | null,
): Promise<string> {
  const { tenantId, providerId, packageId, paymentId } = input;
  const assertScope = () => {
    if (!UUID.test(tenantId) || !config.isCurrentTenant()) throw new Error(unresolved);
  };
  assertScope();
  if (!UUID.test(providerId) || !UUID.test(packageId)) throw new Error(unavailable);
  if (!UUID.test(paymentId)) throw new Error(changedPayment);

  const fetcher = config.fetcher ?? fetch;
  async function request(path: string, body?: unknown, returnRows = false): Promise<unknown> {
    assertScope();
    const headers: Record<string, string> = {
      apikey: config.publicKey,
      // No cached admin/access token or browser cookies can influence effective_tenant_id().
      Authorization: `Bearer ${config.publicKey}`,
      'x-tenant-id': tenantId,
      Accept: 'application/json',
    };
    if (body !== undefined) {
      headers['Content-Type'] = 'application/json';
      if (returnRows) headers.Prefer = 'return=representation';
    }
    const res = await fetcher(`${config.url.replace(/\/$/, '')}/rest/v1/${path}`, {
      method: body === undefined ? 'GET' : 'POST',
      headers,
      cache: 'no-store',
      credentials: 'omit',
      ...(body !== undefined ? { body: JSON.stringify(body) } : {}),
    });
    assertScope();
    if (!res.ok) {
      const error = await res.json().catch(() => ({}));
      if (String(error?.message ?? '').includes('Package is unavailable in this workspace')) throw new Error(unavailable);
      throw new Error('Adeegga dalabka lama xaqiijin. Mar kale isku day.');
    }
    return res.json();
  }

  // The route may contain an old offline/partner package UUID. Revalidate
  // the exact package, provider, tenant, and public price before creating a pending row.
  const catalog = asRows(await request('rpc/get_public_packages', { p_provider_id: providerId }));
  const pack = catalog.find(row => row.id === packageId && row.provider_id === providerId && row.is_active === true);
  if (!pack) throw new Error(unavailable);
  const price = Number(pack.selling_price);
  const shown = Number(input.shownAmount);
  if (!Number.isFinite(price) || price <= 0 || !Number.isFinite(shown) || price !== shown ||
      Math.abs(price * 100 - Math.round(price * 100)) > 0.000001) {
    throw new Error(changedPrice);
  }

  const methods = asRows(await request('rpc/get_active_payment_providers', {}));
  const payment = methods.find(row => row.id === paymentId && row.is_active === true) as PaymentRow | undefined;
  if (!payment || !payment.provider_name) throw new Error(changedPayment);
  const dial = buildDial(payment, price);
  // If the recipient or template changed after the customer confirmed, do not
  // dial the updated number without a fresh confirmation.
  if (!dial || dial !== input.confirmedUssd) throw new Error(changedPayment);

  const pending = {
    tenant_id: tenantId,
    verified_phone: input.customerPhone,
    sender_phone: input.senderPhone,
    receiver_phone: input.receiverPhone,
    provider_id: providerId,
    package_id: packageId,
    payment_provider: payment.provider_name,
    expected_amount: price,
    status: 'pending',
  };
  const filters = new URLSearchParams({
    select: 'id',
    tenant_id: `eq.${tenantId}`,
    sender_phone: `eq.${pending.sender_phone}`,
    receiver_phone: `eq.${pending.receiver_phone}`,
    provider_id: `eq.${providerId}`,
    package_id: `eq.${packageId}`,
    payment_provider: `eq.${pending.payment_provider}`,
    expected_amount: `eq.${price}`,
    status: 'eq.pending',
    discovery_id: 'is.null',
    created_at: `gte.${new Date((config.now ?? Date.now)() - 600_000).toISOString()}`,
    limit: '1',
  });
  const existing = asRows(await request(`pending_online_payments?${filters}`));
  if (existing.length === 0) {
    // Never retry a POST blindly. A retry by the user first checks for a
    // matching pending row, in case the first response was lost.
    const inserted = asRows(await request(
      'pending_online_payments?select=tenant_id,provider_id,package_id,expected_amount,status',
      [pending],
      true,
    ));
    const row = inserted[0];
    // The existing database price trigger remains authoritative. If the
    // price changed between preflight and insertion, never dial the old amount.
    if (inserted.length !== 1 || row.tenant_id !== tenantId || row.provider_id !== providerId ||
        row.package_id !== packageId || row.status !== 'pending' || Number(row.expected_amount) !== price) {
      throw new Error(changedPrice);
    }
  }
  assertScope();
  return dial;
}
