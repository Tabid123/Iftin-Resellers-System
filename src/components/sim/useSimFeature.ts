import { useQuery } from '@tanstack/react-query';
import { useTenant } from '@/contexts/TenantContext';
import { supabase } from '@/integrations/supabase/client';

export function useSimFeature() {
  const state = useTenant();
  const id = state.tenant?.id;
  const ready = state.status === 'ready' && !!id;
  const q = useQuery({
    queryKey: ['tenant-sim-checkout', id],
    enabled: ready,
    queryFn: async () => {
      const { data, error } = await (supabase as any).from('tenant_sim_features')
        .select('enabled,waafipay_enabled,whatsapp_number').eq('tenant_id', id).maybeSingle();
      if (error) throw error;
      return data;
    },
    retry: false, staleTime: 0, refetchInterval: 15000, refetchOnMount: 'always',
  });
  const enabled = ready && !q.isError && q.data?.enabled === true;
  return {
    enabled, loading: q.isLoading, error: q.error,
    waafipayEnabled: enabled && q.data?.waafipay_enabled === true,
    whatsapp: enabled ? q.data?.whatsapp_number as string | null : null,
  };
}
