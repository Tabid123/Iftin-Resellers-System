import { describe, expect, it } from 'vitest';
import { unpaidOfflineIntent, offlineIntentSignature } from '../src/lib/offlineOrderSafety';
const input = { status:'pending_payment', delivery_status:'pending', sender_phone:'000000001', receiver_phone:'000000002', package_id:'pkg', selling_price:0.43 };
describe('offline order payment safety', () => {
  it('preserves the unpaid flow with stable ID and explicit tenant', () => {
    const a = unpaidOfflineIntent(input, 'tenant-a', 'intent-a');
    expect(a).toMatchObject({id:'intent-a',tenant_id:'tenant-a',status:'pending_payment',delivery_status:'pending'});
    expect(unpaidOfflineIntent(a,'tenant-a','intent-a')).toEqual(a);
  });
  it('rejects paid, delivered, manual, cross-tenant and referenced records', () => {
    for(const change of [{status:'paid'},{delivery_status:'delivered'},{is_manual:true},{tenant_id:'tenant-b'},{tx_id:'reference'},{payment_source:'waafipay'}]) {
      expect(unpaidOfflineIntent({...input,...change},'tenant-a','intent-a')).toBeNull();
    }
  });
  it('does not forward privileged metadata', () => {
    const a = unpaidOfflineIntent({...input,callback_url:'bad',discovery_id:'bad',external_ref:'bad'},'tenant-a','intent-a');
    expect(a).not.toHaveProperty('callback_url');
    expect(a).not.toHaveProperty('discovery_id');
    expect(a).not.toHaveProperty('external_ref');
  });
  it('distinguishes different packages and recipients', () => {
    expect(offlineIntentSignature(input)).not.toBe(offlineIntentSignature({...input,package_id:'different'}));
    expect(offlineIntentSignature(input)).not.toBe(offlineIntentSignature({...input,receiver_phone:'000000003'}));
  });
});
