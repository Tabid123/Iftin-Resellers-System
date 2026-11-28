import { describe, expect, it } from 'vitest';
import { readFileSync } from 'node:fs';
const read=(path:string)=>readFileSync(new URL('../'+path,import.meta.url),'utf8');
const feature=read('supabase/migrations/20261128162000_tenant_rewards_feature.sql');
const ledger=read('supabase/migrations/20261128165000_tenant_reward_ledger.sql');
describe('tenant rewards release guards',()=>{
 it('defaults off and restricts feature writes to super admin',()=>{
  expect(feature).toContain('enabled boolean not null default false');
  expect(feature).toContain('rewards_feature_insert');
  expect(feature).toContain('with check (public.is_super_admin())');
  expect(feature).toContain('tenant_id=public.current_request_tenant_id()');
  expect(read('src/components/rewards/useRewardsFeature.ts')).toContain('q.data===true&&!q.isError');
 });
 it('requires owner access and rejects overspending and duplicated reservations',()=>{
  expect(ledger).toContain('not private.shop_owner(tid)');
  expect(ledger).toContain('Insufficient approved points');
  expect(ledger).toContain('Reward already pending');
  expect(ledger).toContain('pg_advisory_xact_lock');
  expect(ledger).toContain('unique(tenant_id,tx_id)');
 });
 it('queues an internet payout without consuming points until confirmed delivery',()=>{
  expect(ledger).toContain("pkg.selling_price,pkg.package_name||' · '||pkg.data_amount,'reserved'");
  expect(ledger).toContain("q.status is distinct from 'completed'");
  expect(ledger).toContain("q.dispatched_at is null");
  expect(ledger).toContain("new.delivery_status='delivered'");
  expect(ledger).toContain("set status='fulfilled'");
  expect(ledger).toContain('Delivery may have occurred; do not release points');
 });
 it('keeps reward history behind a tenant-bound secret and shares no access code',()=>{
  expect(ledger).toContain('tenant_id=tid and phone=p_phone and token=p_token');
  const customer=read('src/components/rewards/CustomerRewards.tsx');
  expect(customer).toContain("navigator.share({title:brand+' Rewards',text,url})");
  expect(customer).toContain("if(!enabled||!tenant)return null");
 });
});
