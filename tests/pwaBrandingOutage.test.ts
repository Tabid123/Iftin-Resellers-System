import { describe, it, expect, vi } from 'vitest';
import { readFileSync } from 'node:fs';
import { createPwaBrandingCache, pwaBrandingUnavailable } from '../src/lib/pwaBrandingCache';
import { adminManifestIdentity } from '../src/lib/tenantPwaManifest';

const brand = (slug: string, name: string) => ({slug,name,logo_url:'https://example.com/'+slug+'.png',primary_color:'#123456',support_phone:null});
describe('tenant PWA during branding outage', () => {
  it('preserves last successful branding, isolated by tenant', async () => {
    let now = 0;
    const lookup = vi.fn(async (slug: string) => brand(slug, slug === 'cawaale' ? 'Cawaale Data' : 'Marwaan Data'));
    const get = createPwaBrandingCache(lookup, () => now);
    expect((await get('cawaale'))?.name).toBe('Cawaale Data');
    expect((await get('marwaan'))?.name).toBe('Marwaan Data');
    expect(lookup).toHaveBeenCalledTimes(2);
    expect((await get('cawaale'))?.name).toBe('Cawaale Data');
    expect(lookup).toHaveBeenCalledTimes(2);
    now = 61_000;
    lookup.mockRejectedValue(new Error('timeout'));
    expect(await get('cawaale')).toEqual(brand('cawaale','Cawaale Data'));
    expect(await get('marwaan')).toEqual(brand('marwaan','Marwaan Data'));
    expect(await get('unknown')).toBeNull();
    now = 86_400_001;
    expect(await get('cawaale')).toBeNull();
  });
  it('rejects cross-tenant or blank branding and coalesces concurrent requests', async () => {
    const lookup = vi.fn(async () => brand('marwaan','Marwaan Data'));
    const get = createPwaBrandingCache(lookup);
    expect(await Promise.all([get('cawaale'),get('cawaale')])).toEqual([null,null]);
    expect(lookup).toHaveBeenCalledTimes(1);
    expect(await get('../cawaale')).toBeNull();
    lookup.mockResolvedValue(brand('cawaale',' '));
    expect(await get('cawaale')).toBeNull();
  });
  it('returns a non-cacheable temporary error, not replacement metadata', async () => {
    const r = pwaBrandingUnavailable();
    expect(r.status).toBe(503);
    expect(r.headers.get('Cache-Control')).toBe('no-store');
    expect(await r.text()).toBe('');
    expect(adminManifestIdentity('cawaale')).toEqual({id:'/t/cawaale/admin-pwa',scope:'/t/cawaale/dashboard/',start_url:'/t/cawaale/dashboard/'});
    const source=readFileSync(new URL('../src/routes/api/public/manifest.ts',import.meta.url),'utf8');
    expect(source).toContain('if (slug && !tenant) return pwaBrandingUnavailable()');
    const icon=readFileSync(new URL('../src/routes/api/public/tenant-icon.ts',import.meta.url),'utf8');
    expect(icon).toContain('if (slug && !tenant) return pwaBrandingUnavailable()');
  });
});
