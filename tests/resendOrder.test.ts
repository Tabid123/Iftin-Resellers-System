import { beforeEach, describe, expect, it, vi } from 'vitest';

const { from, rpc } = vi.hoisted(() => ({ from: vi.fn(), rpc: vi.fn() }));
vi.mock('@/integrations/supabase/client', () => ({ supabase: { from, rpc } }));
import { resendOrder } from '@/lib/resendOrder';

// Synthetic records only: the test exercises the real resend entry point and
// query filters without sending a recharge or using a real customer's PIN.
const phone = '680000001';
const order = {
  provider_id: 'provider-a', provider_name: 'Somnet', package_id: 'package-a',
  package_name: 'Unlimited', cost_price: 0.35, selling_price: 0.32,
};
const packageRow = {
  id: 'package-a', provider_id: 'provider-a', category_id: 'category-a', ussd_code: null,
};
const categoryInstruction = {
  provider_id: 'provider-a', category_id: 'category-a', package_id: null,
  code_template: '*829*{receiver_phone}*{cost_price}*{sim_password}#',
  sim_password: '1234', ussd_code: null,
};

function mockDatabase(options: {
  instructions?: Record<string, unknown>[];
  packages?: Record<string, unknown>[];
  previous?: Record<string, unknown>[];
  errorTable?: string;
  existingPaymentStatus?: string;
  hasVerifiedPayment?: boolean;
  proofLookupFailed?: boolean;
} = {}) {
  const rows: Record<string, Record<string, unknown>[]> = {
    data_packages_config: options.packages ?? [packageRow],
    delivery_instructions: options.instructions ?? [categoryInstruction],
    delivery_queue: options.previous ?? [],
    orders: [{ id: 'old-order', status: options.existingPaymentStatus ?? 'completed' }],
  };
  rpc.mockResolvedValue({data: options.hasVerifiedPayment ?? true, error: options.proofLookupFailed ? { message: 'Lookup unavailable' } : null});
  const writes: { table: string; operation: string; values: any }[] = [];
  from.mockImplementation((table: string) => {
    let operation = 'select';
    let values: unknown;
    const filters: [string, unknown][] = [];
    const inFilters: [string, unknown[]][] = [];
    const result = (many = false) => {
      if (table === options.errorTable) return { data: null, error: { message: 'Lookup unavailable' } };
      const matches = (rows[table] ?? []).filter(row => filters.every(([key, value]) => row[key] === value) && inFilters.every(([key, values]) => values.includes(row[key])));
      if (operation === 'update' && table === 'orders' && matches.length === 0) return { data: null, error: null };
      if (operation !== 'select') {
        writes.push({ table, operation, values });
        return { data: table === 'orders' ? { id: operation === 'update' ? matches[0].id : 'created-order' } : null, error: null };
      }
      return { data: many ? matches : matches[0] ?? null, error: null };
    };
    const query: any = {
      select: () => query,
      eq: (key: string, value: unknown) => { filters.push([key, value]); return query; },
      in: (key: string, values: unknown[]) => { inFilters.push([key, values]); return query; },
      is: (key: string, value: unknown) => { filters.push([key, value]); return query; },
      order: () => query,
      limit: () => query,
      maybeSingle: async () => result(),
      single: async () => result(),
      insert: (payload: unknown) => { operation = 'insert'; values = payload; return query; },
      update: (payload: unknown) => { operation = 'update'; values = payload; return query; },
      then: (resolve: (value: unknown) => unknown) => Promise.resolve(result(true)).then(resolve),
    };
    return query;
  });
  return { writes, queued: () => writes.find(w => w.table === 'delivery_queue')?.values };
}

beforeEach(() => { from.mockReset(); rpc.mockReset(); });

describe('unmatched payment USSD resolution', () => {
  it('uses the selected package category even though the picker supplies no category_id', async () => {
    const db = mockDatabase();
    expect(await resendOrder(order, `+252${phone}`)).toEqual({ ok: true, orderId: 'created-order' });
    expect(db.queued()).toMatchObject({ ussd_code: `*829*${phone}*035*1234#`, receiver_phone: phone, provider_name: 'Somnet' });
    expect(db.writes.map(w => w.table)).toEqual(['orders', 'delivery_queue']);
  });

  it('queues an Ayaan-style Kaafi $0.18 receipt using the scoped Somnet category rule', async () => {
    const tenantId = 'tenant-ayaan-synthetic';
    const db = mockDatabase({
      packages: [{ ...packageRow, tenant_id: tenantId, cost_price: 0.20 }],
      instructions: [{
        ...categoryInstruction,
        tenant_id: tenantId,
        status: 'pending',
        code_template: '*829*{receiver_phone}*{cost_price}*{sim_password}#',
      }],
    });
    const result = await resendOrder({
      ...order, tenant_id: tenantId, package_name: 'Kaafi Unlimited',
      selling_price: 0.18, cost_price: 0.20,
    }, phone);
    expect(result).toEqual({ ok: true, orderId: 'created-order' });
    expect(db.queued()).toMatchObject({
      tenant_id: tenantId, receiver_phone: phone, ussd_code: `*829*${phone}*020*1234#`,
    });
    expect(db.writes.find(w => w.table === 'orders')?.values).toMatchObject({ tenant_id: tenantId });
  });

  it('prefers a package instruction over category and provider defaults', async () => {
    const db = mockDatabase({ instructions: [
      categoryInstruction,
      { ...categoryInstruction, category_id: null, code_template: '*100*{receiver_phone}#' },
      { ...categoryInstruction, package_id: 'package-a', code_template: '*777*{receiver_phone}*{sim_password}#', sim_password: '5678' },
    ] });
    expect((await resendOrder(order, phone)).ok).toBe(true);
    expect(db.queued().ussd_code).toBe(`*777*${phone}*5678#`);
  });

  it('ignores another category, provider and package when choosing the category instruction', async () => {
    const db = mockDatabase({ instructions: [
      { ...categoryInstruction, category_id: 'category-other', code_template: '*111#' },
      { ...categoryInstruction, provider_id: 'provider-other', code_template: '*222#' },
      { ...categoryInstruction, package_id: 'package-other', code_template: '*333#' },
      { ...categoryInstruction, category_id: null, code_template: '*444#' },
      categoryInstruction,
    ] });
    expect((await resendOrder(order, phone)).ok).toBe(true);
    expect(db.queued().ussd_code).toBe(`*829*${phone}*035*1234#`);
  });

  it('falls back to the provider default when the category has no instruction', async () => {
    const db = mockDatabase({ instructions: [{ ...categoryInstruction, category_id: null }] });
    expect((await resendOrder(order, phone)).ok).toBe(true);
    expect(db.queued().ussd_code).toBe(`*829*${phone}*035*1234#`);
  });

  it('expands a direct package USSD fallback instead of queueing placeholders', async () => {
    const db = mockDatabase({ instructions: [], packages: [{ ...packageRow, ussd_code: '*123*{receiver_phone}*{cost_price}#' }] });
    expect((await resendOrder(order, phone)).ok).toBe(true);
    expect(db.queued().ussd_code).toBe(`*123*${phone}*035#`);
  });

  it('supports instructions saved in ussd_code', async () => {
    const db = mockDatabase({ instructions: [{ ...categoryInstruction, code_template: null, ussd_code: '*829*{receiver_phone}*{cost_price}*{sim_password}#' }] });
    expect((await resendOrder(order, phone)).ok).toBe(true);
    expect(db.queued().ussd_code).toBe(`*829*${phone}*035*1234#`);
  });

  it.each([[0.05, '005'], [0.1, '010'], [0.35, '035'], [4, '4'], [4.25, '4*25']])(
    'formats cost %s as %s for the carrier', async (cost, expected) => {
      const db = mockDatabase();
      expect((await resendOrder({ ...order, cost_price: cost }, phone)).ok).toBe(true);
      expect(db.queued().ussd_code).toBe(`*829*${phone}*${expected}*1234#`);
    },
  );

  it('does not create an order when a required PIN is missing', async () => {
    const db = mockDatabase({ instructions: [{ ...categoryInstruction, sim_password: null }] });
    expect(await resendOrder(order, phone)).toMatchObject({ ok: false, message: expect.stringContaining('PIN') });
    expect(db.writes).toEqual([]);
  });

  it('does not create an order with unresolved placeholders', async () => {
    const db = mockDatabase({ instructions: [{ ...categoryInstruction, code_template: '*829*{unknown}#' }] });
    expect((await resendOrder(order, phone)).ok).toBe(false);
    expect(db.writes).toEqual([]);
  });

  it.each(['delivery_instructions', 'data_packages_config'])('reports a %s query failure without writing', async table => {
    const db = mockDatabase({ errorTable: table });
    expect(await resendOrder(order, phone)).toMatchObject({ ok: false, message: expect.stringContaining('lama soo akhrin') });
    expect(db.writes).toEqual([]);
  });

  it('still reports genuinely missing USSD without creating an order', async () => {
    const db = mockDatabase({ instructions: [] });
    expect(await resendOrder(order, phone)).toMatchObject({ ok: false, message: expect.stringContaining('USSD-ka xirmadan lama helin') });
    expect(db.writes).toEqual([]);
  });

  it('rebuilds legacy PIN placeholders and decimal amounts instead of retrying malformed USSD', async () => {
    const db = mockDatabase({ previous: [{
      order_id: 'old-order', receiver_phone: phone,
      ussd_code: '*829*680000001*0.2*{sim_password}#',
      provider_name: 'Somnet', android_device_id: 'device-a', sim_slot: 2,
    }] });
    expect(await resendOrder({
      ...order, id: 'old-order', receiver_phone: phone,
      cost_price: 0.20,
    }, phone)).toEqual({ ok: true, orderId: 'old-order' });
    expect(db.queued()).toMatchObject({
      order_id: 'old-order', ussd_code: '*829*680000001*020*1234#',
      android_device_id: 'device-a', sim_slot: 2,
    });
  });

  it('allows an explicitly confirmed resend to the same number after a previous completed attempt', async () => {
    const db = mockDatabase({ previous: [
      { order_id: 'old-order', status: 'completed', receiver_phone: '+252680000001', ussd_code: '*829*680000001*035*1234#', provider_name: 'Somnet' },
      { order_id: 'old-order', status: 'verification_required', receiver_phone: phone, provider_name: 'Somnet' },
    ] });
    const res = await resendOrder({
      ...order, id: 'old-order', receiver_phone: phone, delivery_status: 'verification_required',
    }, phone);
    expect(res).toEqual({ ok: true, orderId: 'old-order' });
    expect(db.queued()).toMatchObject({
      order_id: 'old-order', receiver_phone: phone, ussd_code: '*829*680000001*035*1234#',
    });
  });

  it('allows an explicitly confirmed resend to the same number for a delivered order', async () => {
    const db = mockDatabase({ previous: [{
      order_id: 'old-order', receiver_phone: phone, status: 'completed', ussd_code: '*829*680000001*035*1234#',
      provider_name: 'Somnet', android_device_id: 'device-a', sim_slot: 2,
    }] });
    const res = await resendOrder({
      ...order, id: 'old-order', receiver_phone: phone, delivery_status: 'delivered',
    }, phone);
    expect(res).toEqual({ ok: true, orderId: 'old-order' });
    expect(db.queued()).toMatchObject({ order_id: 'old-order', receiver_phone: phone });
  });

  it('still rejects unreadable old queue configuration rather than sending unverified USSD', async () => {
    const db = mockDatabase({ errorTable: 'delivery_queue' });
    const res = await resendOrder({ ...order, id: 'old-order', receiver_phone: phone }, phone);
    expect(res).toMatchObject({ ok: false, message: expect.stringContaining('lama soo akhrin') });
    expect(db.writes).toEqual([]);
  });

  it('does not dispatch or change payment status when the stored order is unpaid', async () => {
    const db = mockDatabase({ existingPaymentStatus: 'pending_payment' });
    expect(await resendOrder({ ...order, id: 'old-order', receiver_phone: phone }, phone))
      .toMatchObject({ ok: false, message: expect.stringContaining('lama xaqiijin') });
    expect(db.writes).toEqual([]);
  });

  it.each([{hasVerifiedPayment:false},{proofLookupFailed:true}])('fails closed before any writes if payment proof is absent or unavailable (%j)', async (options) => {
    const db = mockDatabase(options);
    expect(await resendOrder({ ...order, id: 'old-order', receiver_phone: phone }, phone))
      .toMatchObject({ ok: false, message: expect.stringContaining('Rasiid') });
    expect(rpc).toHaveBeenCalledWith('can_resend_verified_order', {p_order_id:'old-order'});
    expect(db.writes).toEqual([]);
  });

  it('reuses an existing delivery and routing without creating another order', async () => {
    const db = mockDatabase({ previous: [{
      order_id: 'old-order', receiver_phone: '680000002', ussd_code: '*829*680000002*035*1234#',
      provider_name: 'Somnet', android_device_id: 'device-a', sim_slot: 2,
    }] });
    expect(await resendOrder({ ...order, id: 'old-order', receiver_phone: '680000002' }, phone)).toEqual({ ok: true, orderId: 'old-order' });
    expect(db.queued()).toMatchObject({ order_id: 'old-order', ussd_code: `*829*${phone}*035*1234#`, android_device_id: 'device-a', sim_slot: 2 });
    expect(db.writes.filter(w => w.table === 'orders').map(w => w.operation)).toEqual(['update']);
    expect(db.writes.find(w => w.table === 'orders')?.values).not.toHaveProperty('status');
  });
});
