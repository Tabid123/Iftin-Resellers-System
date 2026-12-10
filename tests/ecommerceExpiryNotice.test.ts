import { describe, expect, it } from 'vitest';
import { ecommerceExpiryNotice, AYAAN_NOTICE_MS } from '../src/lib/ecommerceExpiryNotice';
const day = 86_400_000;
describe('Ayaan eCommerce expiry notice', () => {
  it('shows four days plus remaining hours, with a ten-second duration', () => {
    expect(ecommerceExpiryNotice('ayaan', 4 * day + 3_600_000, true)?.remainingLabel).toBe('4 maalmood iyo 1 saac');
    expect(AYAAN_NOTICE_MS).toBe(10000);
  });
  it('does not extend the warning window for other tenants', () => {
    expect(ecommerceExpiryNotice('other', 4 * day, true)).toBeNull();
    expect(ecommerceExpiryNotice('other', 3 * day, true)?.days).toBe(3);
  });
  it('ignores inactive, expired, invalid and renewed terms', () => {
    expect(ecommerceExpiryNotice('ayaan', day, false)).toBeNull();
    expect(ecommerceExpiryNotice('ayaan', 0, true)).toBeNull();
    expect(ecommerceExpiryNotice('ayaan', NaN, true)).toBeNull();
    expect(ecommerceExpiryNotice('ayaan', 30 * day, true)).toBeNull();
  });
});
