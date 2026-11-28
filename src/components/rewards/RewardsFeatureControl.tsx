import { useEffect,useState } from 'react';
import { platformSupabase } from '@/integrations/supabase/client';
import { Gift } from 'lucide-react';
import { Card,CardContent,CardHeader,CardTitle } from '@/components/ui/card';
import { Button } from '@/components/ui/button';
import { toast } from '@/hooks/use-toast';
export function RewardsFeatureControl({tenantId,tenantName,canEnable}:{tenantId:string;tenantName:string;canEnable:boolean}){
 const [enabled,setEnabled]=useState(false),[busy,setBusy]=useState(true),[error,setError]=useState('');
 useEffect(()=>{let active=true;setBusy(true);setError('');setEnabled(false);void (async()=>{const {data,error}=await (platformSupabase as any).from('tenant_reward_features').select('enabled').eq('tenant_id',tenantId).maybeSingle();if(!active)return;if(error)setError(error.message);else setEnabled(data?.enabled===true);setBusy(false);})();return()=>{active=false;};},[tenantId]);
 async function save(next:boolean){if(busy||error||(next&&!canEnable))return;if(!window.confirm('Ma hubtaa inaad Rewards '+(next?'ON':'OFF')+' uga dhigto '+tenantName+'?'))return;setBusy(true);try{const {error}=await (platformSupabase as any).from('tenant_reward_features').upsert({tenant_id:tenantId,enabled:next},{onConflict:'tenant_id'});if(error)throw error;setEnabled(next);toast({title:'Rewards '+(next?'ON':'OFF')+' — '+tenantName});}catch(e:any){toast({title:'Lama kaydin',description:e?.message,variant:'destructive'});}finally{setBusy(false);}}
 return <Card className="rounded-2xl bg-white shadow-sm border-slate-200"><CardHeader><CardTitle className="flex items-center gap-2 text-base"><Gift className="w-5 h-5 text-amber-600"/> Rewards — {enabled?'ON':'OFF'}</CardTitle></CardHeader><CardContent className="space-y-3"><p className="text-sm text-slate-500">Feature gaar u ah {tenantName}. OFF ma tirtiro xogta rewards-ka.</p>{error&&<p className="text-sm text-red-600">{error}</p>}<div className="grid grid-cols-2 gap-2"><Button disabled={busy||!!error||!canEnable||enabled} onClick={()=>void save(true)}>ON — Fur Rewards</Button><Button variant="outline" disabled={busy||!!error||!enabled} onClick={()=>void save(false)}>OFF — Xir Rewards</Button></div></CardContent></Card>;
}
