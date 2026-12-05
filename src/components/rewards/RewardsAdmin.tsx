import {RewardLedgerAdmin} from './RewardLedgerAdmin';
import { useState } from 'react';
import { Settings, ArrowLeft } from 'lucide-react';
import { useQuery,useQueryClient } from '@tanstack/react-query';
import { useTenant } from '@/contexts/TenantContext';
import { supabase } from '@/integrations/supabase/client';
import { Button } from '@/components/ui/button';
import { toast } from '@/hooks/use-toast';
type Package={id:string;package_name:string;data_amount:string;selling_price:number};
type Rule={package_id:string;points:number;reward_value:number;unit:'USD'|'GB'};
function PackageRule({pkg,rule,tenantId}:{pkg:Package;rule?:Rule;tenantId:string}){
 const client=useQueryClient();
 const [points,setPoints]=useState(String(rule?.points??0)),[value,setValue]=useState(String(rule?.reward_value??0)),[unit,setUnit]=useState<'USD'|'GB'>(rule?.unit??'USD'),[busy,setBusy]=useState(false);
 const p=Number(points),v=Number(value);
 async function save(){if(busy||!Number.isInteger(p)||p<0||p>1000000||!Number.isFinite(v)||v<0||v>1000000)return;setBusy(true);try{const {error}=await (supabase as any).from('tenant_reward_packages').upsert({tenant_id:tenantId,package_id:pkg.id,points:p,reward_value:v,unit},{onConflict:'tenant_id,package_id'});if(error)throw error;await client.invalidateQueries({queryKey:['reward-rules',tenantId]});toast({title:'Waa la kaydiyay'});}catch(e:any){toast({title:'Lama kaydin',description:e?.message,variant:'destructive'});}finally{setBusy(false);}}
 return <div className="rounded-xl border bg-card p-3 space-y-2"><div className="font-semibold">{pkg.package_name} · {pkg.data_amount}</div><div className="grid grid-cols-2 gap-2 text-sm"><label>Reward points<input type="number" min="0" step="1" value={points} onChange={e=>setPoints(e.target.value)} className="w-full border rounded p-2 bg-background"/></label><label>Points value<input type="number" min="0" step="0.0001" value={value} onChange={e=>setValue(e.target.value)} className="w-full border rounded p-2 bg-background"/></label></div><div className="flex gap-2"><select value={unit} onChange={e=>setUnit(e.target.value as 'USD'|'GB')} className="border rounded p-2 bg-background"><option>USD</option><option>GB</option></select><Button disabled={busy} onClick={()=>void save()}>Save</Button></div></div>;
}
export default function RewardsAdmin(){
 const {tenant}=useTenant();const id=tenant?.id;const [search,setSearch]=useState('');const [settings,setSettings]=useState(false);
 const q=useQuery({queryKey:['reward-rules',id],enabled:!!id&&settings,queryFn:async()=>{const [p,r]=await Promise.all([supabase.from('data_packages_config').select('id,package_name,data_amount,selling_price').eq('tenant_id',id!).eq('is_active',true).eq('is_discovery_root',false).order('package_name'),(supabase as any).from('tenant_reward_packages').select('package_id,points,reward_value,unit').eq('tenant_id',id)]);if(p.error||r.error)throw p.error||r.error;return {packages:(p.data??[]) as Package[],rules:(r.data??[]) as Rule[]};}});
 if(!id)return null;
 if(!settings)return <section className="space-y-3"><div className="flex justify-end"><Button variant="ghost" size="sm" onClick={()=>setSettings(true)}><Settings className="w-4 h-4 mr-1"/> Package Settings</Button></div><RewardLedgerAdmin key={id} tenantId={id}/></section>;
 return <section className="space-y-3"><Button variant="ghost" size="sm" onClick={()=>setSettings(false)}><ArrowLeft className="w-4 h-4 mr-1"/> Reward Points</Button><h2 className="font-bold">Rewards — Package Settings</h2><p className="text-sm text-muted-foreground">Deji points-ka iyo qiimahooda xirmo kasta.</p><input placeholder="Raadi xirmo..." value={search} onChange={e=>setSearch(e.target.value)} className="w-full rounded-lg border p-3 bg-background"/>{q.isLoading&&<p>Loading...</p>}{q.isError&&<p className="text-destructive">Xogta lama helin.</p>}{q.data?.packages.filter(p=>(p.package_name+' '+p.data_amount).toLowerCase().includes(search.toLowerCase())).map(p=><PackageRule key={id+':'+p.id} pkg={p} rule={q.data.rules.find(r=>r.package_id===p.id)} tenantId={id}/>)}</section>;
}
