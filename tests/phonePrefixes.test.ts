import { describe, expect, it } from 'vitest';
import { getAllowedPrefixes, getPaymentSenderPrefixes, matchesAllowedPrefix, formatPrefixes } from '@/lib/phonePrefixes';

describe('Somlink receiver number validation shared by all tenants', () => {
  it('allows only prefix 64 even with legacy tenant settings', () => {
    expect(getAllowedPrefixes('Somlink')).toEqual(['64']);
    expect(getAllowedPrefixes('SOMLINK')).toEqual(['64']);
    expect(getAllowedPrefixes('Somlink', '63,65')).toEqual(['64']);
    expect(matchesAllowedPrefix('640000000', getAllowedPrefixes('Somlink'))).toBe(true);
    expect(matchesAllowedPrefix('630000000', getAllowedPrefixes('Somlink'))).toBe(false);
    expect(matchesAllowedPrefix('650000000', getAllowedPrefixes('Somlink'))).toBe(false);
    expect(formatPrefixes(getAllowedPrefixes('Somlink'))).toBe('64');
  });
  it('does not change other networks and their payment sender validation', () => {
    expect(getAllowedPrefixes('Hormuud')).toEqual(['61', '77']);
    expect(getAllowedPrefixes('Somtel')).toEqual(['62']);
    expect(getAllowedPrefixes('Somnet')).toEqual(['68']);
    expect(getAllowedPrefixes('Telesom')).toEqual(['63']);
    expect(getAllowedPrefixes('Amtel')).toEqual(['71']);
  });
});

describe('tenant payment sender prefixes', () => {
  it('honors one or multiple tenant-configured prefixes independently of receiver rules', () => {
    expect(getPaymentSenderPrefixes('ZAAD', '65')).toEqual(['65']);
    expect(getPaymentSenderPrefixes('ZAAD', '63, 65,63')).toEqual(['63','65']);
    expect(matchesAllowedPrefix('650000000', getPaymentSenderPrefixes('ZAAD', '63,65'))).toBe(true);
    expect(matchesAllowedPrefix('610000000', getPaymentSenderPrefixes('ZAAD', '63,65'))).toBe(false);
    expect(getPaymentSenderPrefixes('Hormuud', '*712*')).toEqual(['61','77']);
    expect(getPaymentSenderPrefixes('Somtel', null)).toEqual(['62']);
  });
});

describe('admin sender prefix is free (xor)', () => {
  it('uses exactly the prefixes the admin entered, any separator or length', () => {
    expect(getPaymentSenderPrefixes('E-Dahab', '62/65')).toEqual(['62', '65']);
    expect(getPaymentSenderPrefixes('E-Dahab', '62,65')).toEqual(['62', '65']);
    expect(getPaymentSenderPrefixes('E-Dahab', '62 65')).toEqual(['62', '65']);
    expect(getPaymentSenderPrefixes('Anything', '99')).toEqual(['99']);
    expect(getPaymentSenderPrefixes('Anything', '6')).toEqual(['6']);
    expect(getPaymentSenderPrefixes('Anything', '612/77')).toEqual(['612', '77']);
    expect(matchesAllowedPrefix('650000000', getPaymentSenderPrefixes('E-Dahab', '62/65'))).toBe(true);
    expect(matchesAllowedPrefix('610000000', getPaymentSenderPrefixes('E-Dahab', '62/65'))).toBe(false);
  });
  it('admin prefix wins over wallet-name defaults, even for EVC', () => {
    expect(getPaymentSenderPrefixes('EVC Plus', '61')).toEqual(['61']);
    expect(getPaymentSenderPrefixes('EVC Plus', '77/68')).toEqual(['77', '68']);
  });
  it('empty or legacy USSD prefix falls back to wallet-name defaults', () => {
    expect(getPaymentSenderPrefixes('EVC Plus', '*712*')).toEqual(['61', '77']);
    expect(getPaymentSenderPrefixes('EVC Plus', '')).toEqual(['61', '77']);
    expect(getPaymentSenderPrefixes('Somtel', null)).toEqual(['62']);
    expect(getAllowedPrefixes('Somlink', '63,65')).toEqual(['64']);
  });
});
