import { describe, expect, it, vi } from 'vitest';
import { readFileSync } from 'node:fs';
vi.mock('@/integrations/supabase/client', () => ({supabase:{}}));
import {parseSecretPrices,secretPricesOf} from '../src/lib/secretPrices';
const read=(path:string)=>readFileSync(new URL('../'+path,import.meta.url),'utf8');
describe('persisted secret prices feature',()=>{
 it('normalizes positive prices and deduplicates',()=>{
  expect(parseSecretPrices('0.31, 0.35 0.31 -2 0 abc')).toEqual([0.31,0.35]);
  expect(secretPricesOf({secret_prices:[0.35,'0.35',0.31,-1]})).toEqual([0.35,0.31]);
  expect(secretPricesOf({secret_price:0.4})).toEqual([0.4]);
 });
 it('keeps the admin edit, display and conflict checks',()=>{
  const s=read('src/components/admin/simple/ConfigViews.tsx');
  for(const marker of ['findPriceConflicts(newPkg.provider_id','parseSecretPrices(newPkg.secret_prices)','secret_prices: secretPrices','secret_prices: secretPricesOf(item)','value={newPkg.secret_prices}','🔒 Qiimooyin Gaar ah']) expect(s).toContain(marker);
 });
 it('keeps secret price matching in all existing receipt paths',()=>{
  const s=read('supabase/functions/process-payment-receipt/index.ts');
  expect(s.match(/\.contains\('secret_prices', \[Number\(amount\)\]\)/g)?.length).toBeGreaterThanOrEqual(2);
  expect(s.match(/\.contains\('secret_prices', \[smsAmount\]\)/g)?.length).toBeGreaterThanOrEqual(2);
  expect(s).toContain(".contains('secret_prices', [price])");
  expect(s).toContain("Tenant-native package binding takes priority");
  expect(s).toMatch(/\.eq\('id', pendingOrder\.id\)[\s\S]{0,180}\.eq\('status', 'pending_payment'\)[\s\S]{0,180}\.maybeSingle\(\)/);
 });
});
