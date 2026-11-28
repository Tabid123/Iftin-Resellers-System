import { useQuery } from '@tanstack/react-query';
import { useTenant } from '@/contexts/TenantContext';
import { supabase } from '@/integrations/supabase/client';
export function useRewardsFeature(){
 const state=useTenant();
 const id=state.tenant?.id;
 const q=useQuery({queryKey:['tenant-rewards-enabled',id],enabled:state.status==='ready'&&!!id,queryFn:async()=>{const {data,error}=await (supabase as any).from('tenant_reward_features').select('enabled').eq('tenant_id',id).maybeSingle();if(error)throw error;return data?.enabled===true;},retry:false,staleTime:0,refetchInterval:15000,refetchOnMount:'always'});
 return {enabled:state.status==='ready'&&!!id&&q.data===true&&!q.isError,loading:q.isLoading,error:q.error};
}
