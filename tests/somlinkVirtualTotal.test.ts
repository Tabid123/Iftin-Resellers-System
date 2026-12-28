import { describe, expect, it } from 'vitest';
import { readFileSync } from 'node:fs';

const read = (path: string) => readFileSync(new URL('../' + path, import.meta.url), 'utf8');

describe('Somlink virtual wallet counts in Wadarta Lacagta', () => {
  const hook = read('src/hooks/useSomlinkVirtualBalance.ts');
  const dashboard = read('src/components/pages/SimpleAdminDashboard.tsx');
  const analytics = read('src/components/admin/AnalyticsDashboard.tsx');

  it('reads the same tenant-scoped status as the Somlink API card', () => {
    expect(hook).toContain("queryKey: ['somlink-api-device', tenantId]");
    expect(hook).toContain("'somlink_manual_device_status'");
    expect(hook).toContain('p_tenant_id: tenantId');
  });

  it('adds the virtual balance to the dashboard E-Voucher total', () => {
    expect(dashboard).toContain('useSomlinkVirtualBalance()');
    expect(dashboard).toContain('sim.evoucher_balance, 0), 0) + (somlinkVirtual.balance ?? 0)');
    expect(dashboard).toContain('deviceCards.length > 0 || somlinkVirtual.configured');
  });

  it('adds the virtual balance to the analytics total and provider list', () => {
    expect(analytics).toContain('useSomlinkVirtualBalance()');
    expect(analytics).toContain('totalEvoucher + (somlinkVirtual.balance ?? 0) + totalEvcPlus');
    expect(analytics).toContain("provider_name: 'Somlink'");
    expect(analytics).toContain("'Virtual API'");
  });
});
