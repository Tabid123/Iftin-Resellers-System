import { PGlite } from '@electric-sql/pglite';
import { readFileSync } from 'node:fs';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';

const tenantA = 'fc6369f6-3be1-4908-81bf-c16b4f0b1149';
const tenantB = '00000000-0000-4000-8000-000000000002';
const packageA = '03640775-226a-45d0-80cc-367ddef95527';
const packageB = '00000000-0000-4000-8000-000000000003';
const root = '00000000-0000-4000-8000-000000000004';
const discovery = '00000000-0000-4000-8000-000000000005';
const provider = '3be1a9d8-3d2c-4e63-bd94-538017f8a192';
let db: PGlite;

beforeAll(async () => {
  db = new PGlite();
  await db.exec(`
    CREATE ROLE anon; CREATE ROLE authenticated; CREATE ROLE service_role;
    CREATE TABLE public.data_packages_config (
      id uuid PRIMARY KEY, tenant_id uuid, provider_id uuid, is_active boolean,
      selling_price numeric, secret_prices numeric[], is_discovery_root boolean
    );
    CREATE TABLE public.ussd_package_discoveries (id uuid, tenant_id uuid, root_package_id uuid);
    CREATE TABLE public.pending_online_payments (
      id serial PRIMARY KEY, tenant_id uuid, package_id uuid, provider_id uuid,
      expected_amount numeric, discovery_id uuid, status text DEFAULT 'pending'
    );
    INSERT INTO public.data_packages_config VALUES
      ('${packageA}','${tenantA}','${provider}',true,0.17,'{}',false),
      ('${packageB}','${tenantB}','${provider}',true,0.30,'{0.25}',false),
      ('${root}','${tenantA}','${provider}',true,0,'{}',true);
    INSERT INTO public.ussd_package_discoveries VALUES ('${discovery}','${tenantA}','${root}');
  `);
  await db.exec(readFileSync(new URL('../supabase/migrations/20261219182003_84fc48d5-08f0-43af-8f6d-1ea03b71341a.sql', import.meta.url), 'utf8'));
}, 30000);
beforeEach(async () => { await db.exec('TRUNCATE public.pending_online_payments'); });
afterAll(async () => { await db.close(); });

async function checkout(tenant: string, pkg: string, amount: number, discovered: string | null = null) {
  const result = await db.query<{ amount: string }>(`
    INSERT INTO public.pending_online_payments (tenant_id,package_id,provider_id,expected_amount,discovery_id)
    VALUES ($1,$2,$3,$4,$5) RETURNING expected_amount::text AS amount
  `, [tenant, pkg, provider, amount, discovered]);
  return Number(result.rows[0]?.amount);
}

describe('stored checkout price enforcement', () => {
  it('replaces Cawaale 0.15 with the stored 0.17', async () => {
    expect(await checkout(tenantA, packageA, 0.15)).toBe(0.17);
  });
  it('accepts Cawaale 0.17 unchanged', async () => {
    expect(await checkout(tenantA, packageA, 0.17)).toBe(0.17);
  });
  it('enforces the stored price for another tenant too', async () => {
    expect(await checkout(tenantB, packageB, 0.15)).toBe(0.30);
  });
  it('preserves an explicitly configured secret price', async () => {
    expect(await checkout(tenantB, packageB, 0.25)).toBe(0.25);
  });
  it('rejects a package belonging to another tenant', async () => {
    await expect(checkout(tenantB, packageA, 0.15)).rejects.toThrow('Package is unavailable in this workspace');
  });
  it('does not let discovery bypass a fixed package price', async () => {
    await expect(checkout(tenantA, packageA, 0.15, discovery)).rejects.toThrow('Invalid package discovery');
  });
  it('preserves dynamic pricing for a validated discovery root', async () => {
    expect(await checkout(tenantA, root, 0.43, discovery)).toBe(0.43);
  });
  it('prevents an update from restoring the incorrect pending price', async () => {
    await checkout(tenantA, packageA, 0.17);
    const result = await db.query<{ amount: string }>(`UPDATE public.pending_online_payments SET expected_amount=0.15 RETURNING expected_amount::text AS amount`);
    expect(Number(result.rows[0]?.amount)).toBe(0.17);
  });
  it('does not rewrite completed payment history', async () => {
    await db.exec(`INSERT INTO public.pending_online_payments (tenant_id,package_id,provider_id,expected_amount,status)
      VALUES ('${tenantA}','${packageA}','${provider}',0.15,'matched')`);
    const result = await db.query<{ amount: string }>(`SELECT expected_amount::text AS amount FROM public.pending_online_payments`);
    expect(Number(result.rows[0]?.amount)).toBe(0.15);
  });
});