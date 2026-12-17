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

describe('EVC Plus sender validation across tenant configurations', () => {
  it.each(['Evcplus', 'EVC Plus', 'EVC-Plus', 'EVC', 'Hormuud'])(
    'accepts 61 and 77 for %s regardless of legacy tenant prefix',
    (name) => {
      for (const stored of ['61', '77', '61,77', '77,61', '*712*', '', null, '68']) {
        const allowed = getPaymentSenderPrefixes(name, stored);
        expect(allowed).toEqual(['61', '77']);
        expect(formatPrefixes(allowed)).toBe('61 ama 77');
        expect(matchesAllowedPrefix('610000000', allowed)).toBe(true);
        expect(matchesAllowedPrefix('770000000', allowed)).toBe(true);
        for (const invalid of ['680000000', '620000000', '710000000', '650000000']) {
          expect(matchesAllowedPrefix(invalid, allowed)).toBe(false);
        }
      }
    },
  );
  it('preserves tenant-specific sender settings and receiver validation', () => {
    expect(getPaymentSenderPrefixes('ZAAD', '65')).toEqual(['65']);
    expect(getPaymentSenderPrefixes('ZAAD', '63,65')).toEqual(['63', '65']);
    expect(getPaymentSenderPrefixes('Jeeb', '68')).toEqual(['68']);
    expect(getPaymentSenderPrefixes('eDahab', '62')).toEqual(['62']);
    expect(getAllowedPrefixes('Somlink', '63,65')).toEqual(['64']);
  });
});
