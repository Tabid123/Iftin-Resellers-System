import { useQuery } from '@tanstack/react-query';
import { Server } from 'lucide-react';
import { supabase } from '@/integrations/supabase/client';
import { useTenant } from '@/contexts/TenantContext';
import { useAdminPermissions } from '@/hooks/useAdminPermissions';
import CachedImage from '@/components/CachedImage';
import { formatTimeAgo } from './simple/shared';

type Status={configured:boolean;ready:boolean;connection_status?:string;balance:number|null;balance_at:string|null};
export function AmtelApiDeviceCard({isSo}:{isSo:boolean}){
 const {tenant}=useTenant();
 const tenantId=tenant?.id||null;
 const {can,loadingPermissions}=useAdminPermissions();
 const status=useQuery({
  queryKey:['amtel-virtual-device',tenantId],
  enabled:!!tenantId&&!loadingPermissions&&can('manage_devices'),
  queryFn:async():Promise<Status>=>{
   const {data,error}=await (supabase as any).rpc('amtel_virtual_device_status',{p_tenant_id:tenantId});
   if(error)throw error;
   return {configured:data?.configured===true,ready:data?.ready===true,connection_status:data?.connection_status,balance:typeof data?.balance==='number'&&Number.isFinite(data.balance)?data.balance:null,balance_at:data?.balance_at||null};
  },
  staleTime:15000,refetchInterval:30000,refetchOnWindowFocus:true,refetchOnReconnect:true
 });
 if(!tenantId||loadingPermissions||!can('manage_devices')||!status.data?.configured)return null;
 const ready=!status.isError&&status.data.ready;
 return <section aria-label="Amtel API virtual device" className="bg-white dark:bg-gray-800 rounded-lg shadow border border-gray-200 dark:border-gray-700 overflow-hidden text-[11px]">
 <div className="bg-gradient-to-r from-blue-50 to-blue-100 dark:from-gray-700 dark:to-gray-750 px-2 py-1.5 border-b border-gray-200 dark:border-gray-600"><div className="flex items-center gap-1.5">
 <div className="w-7 h-7 bg-blue-500 rounded flex items-center justify-center shrink-0"><Server className="w-4 h-4 text-white"/></div><div className="min-w-0"><div className="flex items-center gap-1 flex-wrap"><span className="font-bold text-gray-900 dark:text-white text-xs">Amtel API</span><span className={'rounded-full px-1.5 py-px text-[8px] font-semibold '+(ready?'bg-green-100 text-green-700':'bg-slate-200 text-slate-600')}>{status.isError?'Unknown':ready?'Live':'Off'}</span></div><div className="text-[8px] text-gray-400">Virtual API · {status.isError?'Unavailable':status.data.connection_status||'Untested'}</div></div></div></div>
 <div className="p-2"><div className="rounded-lg border border-orange-300 overflow-hidden shadow-sm"><div className="bg-orange-600 px-2 py-1 flex items-center gap-1"><CachedImage src={null} alt="Amtel" bundledName="amtel" className="w-4 h-4 rounded-full object-contain bg-white"/><span className="text-white font-semibold text-[10px]">API: Amtel</span></div><div className="p-2"><div className="flex justify-between gap-1"><span className="text-gray-500">Balance:</span><strong className="tabular-nums">{can('view_profit')?(status.data.balance==null?'—':'$'+status.data.balance.toFixed(2)):(isSo?'Xaddidan':'Restricted')}</strong></div><div className="text-[8px] text-gray-400 mt-1">{isSo?'Haraagii ugu dambeeyay':'Last reported'}: {status.data.balance_at?formatTimeAgo(status.data.balance_at):'—'}</div></div></div></div>
 </section>;
}
