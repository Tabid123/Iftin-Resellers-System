import { useQuery } from '@tanstack/react-query';
import { supabase } from '@/integrations/supabase/client';
import { useTenant } from '@/contexts/TenantContext';

export type SomlinkVirtualStatus = {
  configured: boolean;
  ready: boolean;
  balance: number | null;
  balanceAt: string | null;
};

/**
 * Somlink API virtual-wallet status for the current tenant.
 * Shares the SomlinkApiDeviceCard query cache (same queryKey and shape),
 * so totals and the card always show the same balance. The RPC returns
 * balance=null unless the user has view_profit, matching the card.
 */
export function useSomlinkVirtualBalance() {
  const { tenant } = useTenant();
  const tenantId = tenant?.id || null;

  const status = useQuery({
    queryKey: ['somlink-api-device', tenantId],
    enabled: Boolean(tenantId),
    queryFn: async (): Promise<SomlinkVirtualStatus> => {
      const { data, error } = await (supabase as any).rpc('somlink_manual_device_status', {
        p_tenant_id: tenantId,
      });
      if (error) throw error;
      return {
        configured: data?.configured === true,
        ready: data?.ready === true,
        balance: typeof data?.balance === 'number' && Number.isFinite(data.balance) ? data.balance : null,
        balanceAt: data?.balance_at || null,
      };
    },
    staleTime: 15_000, refetchInterval: 30_000,
    refetchOnWindowFocus: true, refetchOnReconnect: true,
  });

  return {
    configured: status.data?.configured === true,
    balance: status.data?.balance ?? null,
    isLoading: status.isLoading,
  };
}
