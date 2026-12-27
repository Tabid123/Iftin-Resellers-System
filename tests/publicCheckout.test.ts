import { test } from 'vitest';
import assert from 'node:assert/strict';
import { preparePublicCheckout, type PublicCheckoutInput } from '../src/lib/publicCheckout';

const tenant = '00000000-0000-4000-8000-000000000001';
const otherTenant = '00000000-0000-4000-8000-000000000002';
const provider = '00000000-0000-4000-8000-000000000003';
const pkg = '00000000-0000-4000-8000-000000000004';
const payment = '00000000-0000-4000-8000-000000000005';
const input: PublicCheckoutInput = {
  tenantId: tenant, providerId: provider, packageId: pkg, paymentId: payment,
  shownAmount: '0.17', confirmedUssd: '*712*000000000*0*17#',
  customerPhone: '000000001', senderPhone: '000000001', receiverPhone: '000000002',
};
const catalog = [{ id: pkg, provider_id: provider, is_active: true, selling_price: 0.17 }];
const methods = [{ id: payment, provider_name: 'EVC Plus', is_active: true, payment_number: '000000000' }];
const inserted = [{ tenant_id: tenant, provider_id: provider, package_id: pkg, status: 'pending', expected_amount: 0.17 }];
const dial = (method: { payment_number?: string | null }, amount: number) =>
  `*712*${method.payment_number}*${amount.toFixed(2).replace('.', '*')}#`;

function fixture(responses: unknown[], current = () => true) {
  const calls: { url: string; init: RequestInit }[] = [];
  const fetcher: typeof fetch = async (url, init = {}) => {
    calls.push({ url: String(url), init });
    if (!responses.length) throw new Error('Unexpected request');
    const next = responses.shift();
    if (next instanceof Error) throw next;
    if (next instanceof Response) return next;
    return new Response(JSON.stringify(next), { status: 200 });
  };
  const prepare = (request = input) => preparePublicCheckout({
    url: 'https://example.invalid', publicKey: 'public-anon-key',
    isCurrentTenant: current, now: () => 0, fetcher,
  }, request, dial);
  return { prepare, calls };
}

test('checkout pins the same tenant to each request and insert, using only the public key', async () => {
  const f = fixture([catalog, methods, [], inserted]);
  assert.equal(await f.prepare(), input.confirmedUssd);
  assert.equal(f.calls.length, 4);
  for (const { init } of f.calls) {
    const headers = new Headers(init.headers);
    assert.equal(headers.get('x-tenant-id'), tenant);
    assert.equal(headers.get('Authorization'), 'Bearer public-anon-key');
    assert.equal(init.credentials, 'omit');
    assert.equal(init.cache, 'no-store');
  }
  const pending = JSON.parse(String(f.calls[3].init.body))[0];
  assert.equal(pending.tenant_id, tenant);
  assert.equal(pending.provider_id, provider);
  assert.equal(pending.package_id, pkg);
  assert.equal(pending.expected_amount, 0.17);
  assert.equal(pending.status, 'pending');
  assert.equal(new Headers(f.calls[3].init.headers).get('Prefer'), 'return=representation');
  const query = new URL(f.calls[2].url).searchParams;
  assert.equal(query.get('tenant_id'), `eq.${tenant}`);
  assert.equal(query.get('provider_id'), `eq.${provider}`);
  assert.equal(query.get('payment_provider'), 'eq.EVC Plus');
  assert.equal(query.get('discovery_id'), 'is.null');
});

test('a second tenant uses its own pinned scope; it never reuses the first tenant', async () => {
  const f = fixture([catalog, methods, [], [{ ...inserted[0], tenant_id: otherTenant }]]);
  assert.equal(await f.prepare({ ...input, tenantId: otherTenant }), input.confirmedUssd);
  assert.ok(f.calls.every(({ init }) => new Headers(init.headers).get('x-tenant-id') === otherTenant));
  assert.equal(JSON.parse(String(f.calls[3].init.body))[0].tenant_id, otherTenant);
});

test('a stale, deleted, disabled or foreign package is rejected before inserting a payment', async () => {
  for (const response of [[], [{ ...catalog[0], id: otherTenant }], [{ ...catalog[0], provider_id: otherTenant }], [{ ...catalog[0], is_active: false }]]) {
    const f = fixture([response]);
    await assert.rejects(f.prepare(), /Xirmadan hadda lama heli karo/);
    assert.equal(f.calls.length, 1);
  }
});

test('Cawaale-style stale 0.15 price cannot create a 0.17 checkout or dial 0.15', async () => {
  const f = fixture([catalog]);
  await assert.rejects(f.prepare({ ...input, shownAmount: '0.15' }), /Qiimaha xirmada ayaa is beddelay/);
  assert.equal(f.calls.length, 1);
});

test('changed payment recipient or inactive payment method requires fresh confirmation', async () => {
  for (const response of [[], [{ ...methods[0], payment_number: '000000999' }], [{ ...methods[0], is_active: false }]]) {
    const f = fixture([catalog, response]);
    await assert.rejects(f.prepare(), /Habka lacag-bixinta ayaa is beddelay/);
    assert.equal(f.calls.length, 2);
  }
});

test('a switch to another tenant while the request is in-flight stops checkout', async () => {
  let checks = 0;
  const f = fixture([catalog], () => ++checks <= 2);
  await assert.rejects(f.prepare(), /Ganacsiga lama xaqiijin/);
  assert.equal(f.calls.length, 1);
});

test('a matching pending row is reused without duplicate insertion', async () => {
  const f = fixture([catalog, methods, [{ id: 'existing' }]]);
  assert.equal(await f.prepare(), input.confirmedUssd);
  assert.equal(f.calls.length, 3);
});

test('a failed lookup cannot trigger a blind payment insert', async () => {
  const f = fixture([catalog, methods, new Response('{}', { status: 503 })]);
  await assert.rejects(f.prepare(), /Adeegga dalabka lama xaqiijin/);
  assert.equal(f.calls.length, 3);
});

test('the authoritative database price is checked again before returning a dial code', async () => {
  for (const result of [[{ ...inserted[0], expected_amount: 0.18 }], [{ ...inserted[0], tenant_id: otherTenant }]]) {
    const f = fixture([catalog, methods, [], result]);
    await assert.rejects(f.prepare(), /Qiimaha xirmada ayaa is beddelay/);
    assert.equal(f.calls.length, 4);
  }
});

test('a failed or ambiguous insert never blindly retries or returns a dial code', async () => {
  const f = fixture([catalog, methods, [], new Error('network lost')]);
  await assert.rejects(f.prepare(), /network lost/);
  assert.equal(f.calls.length, 4);
});

test('the live package isolation error is shown as a refresh instruction', async () => {
  const f = fixture([catalog, methods, [], new Response(JSON.stringify({ message: 'Package is unavailable in this workspace' }), { status: 400 })]);
  await assert.rejects(f.prepare(), /Xirmadan hadda lama heli karo/);
  assert.equal(f.calls.length, 4);
});
