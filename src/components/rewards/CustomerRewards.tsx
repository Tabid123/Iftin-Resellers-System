import {useEffect,useState} from 'react';
import {useQuery} from '@tanstack/react-query';
import {Gift,Share2,CheckCircle2} from 'lucide-react';
import {Dialog,DialogContent,DialogTitle,DialogDescription} from '@/components/ui/dialog';
import {useTenant} from '@/contexts/TenantContext';
import {supabase} from '@/integrations/supabase/client';
import {readVerifiedPhone} from '@/lib/verifiedPhone';
import {useRewardsFeature} from './useRewardsFeature';
import {toast} from 'sonner';
type Summary={points:number;usd:number;gb:number;held:number;history:{package_name:string;points:number;status:string;created_at:string}[];rewards:{label:string;kind:string;amount:number;points:number;finished_at:string}[]};
function RewardAccount({tenantId,brand,slug}:{tenantId:string;brand:string;slug:string}){
 const phone=readVerifiedPhone();
 const key='rewards:access:'+tenantId+':'+phone;
 const [token,setToken]=useState(()=>{try{return sessionStorage.getItem(key)||'';}catch{return '';}});
 const [draft,setDraft]=useState('');
 const q=useQuery({queryKey:['tenant-reward-wallet',tenantId,phone,token],enabled:!!phone&&!!token,refetchInterval:15000,retry:false,queryFn:async()=>{const {data,error}=await (supabase as any).rpc('tenant_reward_customer',{p_phone:phone,p_token:token});if(error)throw error;return data as Summary;}});
 const share=async(label:string)=>{const origin=location.protocol==='https:'&&!location.hostname.includes('localhost')?location.origin:'https://iftinagents.com';const url=origin+'/t/'+encodeURIComponent(slug);const text='🎁 Waxaan '+brand+' ka helay abaalmarin: '+label+'! Iibso xirmo, ururso Points, abaalmarin hel!';try{if(navigator.share){await navigator.share({title:brand+' Rewards',text,url});return;}}catch(e){if(e instanceof Error&&e.name==='AbortError')return;}try{await navigator.clipboard.writeText(text+' '+url);toast.success('Waa la copy-gareeyay');}catch{window.open('https://wa.me/?text='+encodeURIComponent(text+' '+url),'_blank','noopener,noreferrer');}};
 return <div className="space-y-3">
 {!phone?<p className="text-sm">Fadlan account-kaaga gal.</p>:!token||q.isError?<div className="space-y-2"><p className="text-sm">Geli Rewards Access Code-ka gaarka ah ee maamulka ku siiyay. Lambarka kaliya laguma furi karo xogta abaalmarinta.</p><input autoComplete="off" className="w-full border rounded p-2 bg-background" value={draft} onChange={e=>setDraft(e.target.value)} placeholder="Rewards access code"/><button className="w-full rounded-lg bg-primary text-primary-foreground p-2" disabled={!/^[0-9a-f-]{36}$/i.test(draft.trim())} onClick={()=>{try{sessionStorage.setItem(key,draft.trim());}catch{}setToken(draft.trim());}}>Fur Rewards</button>{q.isError&&<p className="text-xs text-destructive">Code-ka ama account-ka lama xaqiijin.</p>}</div>:q.isLoading?<p>Loading...</p>:q.data&&<>
 <div className="rounded-xl bg-primary/10 p-3"><p className="text-sm font-semibold">My Points</p><strong className="text-2xl text-amber-600">{q.data.points} Points</strong><p className="text-sm">Qiimaha: ${Number(q.data.usd).toFixed(2)}{q.data.gb>0?' · '+q.data.gb+' GB':''}</p>{q.data.held>0&&<p className="text-xs">{q.data.held} Points — Delivery pending</p>}</div>
 <h3 className="font-bold">Points History</h3>{q.data.history.map((h,i)=><div key={i} className="border-b py-2 text-sm flex justify-between"><span>{h.package_name}<small className="block text-muted-foreground">{new Date(h.created_at).toLocaleDateString()} · {h.status==='pending'?'Awaiting review':'Confirmed'}</small></span><b className="text-amber-600">+{h.points}</b></div>)}
 <h3 className="font-bold">Rewards History</h3>{!q.data.rewards.length&&<p className="text-sm text-muted-foreground">Weli abaalmarin ma aadan helin.</p>}{q.data.rewards.map((r,i)=><div key={i} className="rounded-lg border p-3 text-sm space-y-2"><b>{r.kind==='cash'?'Lacag $'+r.amount:r.label}</b><div className="flex items-center gap-1 text-green-600"><CheckCircle2 className="w-4 h-4"/> Received · {new Date(r.finished_at).toLocaleDateString()}</div><button className="flex gap-2 items-center text-primary" onClick={()=>void share(r.kind==='cash'?'Lacag $'+r.amount:r.label)}><Share2 className="w-4 h-4"/> Share Reward</button></div>)}
 </>}
 </div>;
}
export function CustomerRewards({announce=false}:{announce?:boolean}){
 const {tenant}=useTenant();const {enabled}=useRewardsFeature();const [open,setOpen]=useState(false),[promo,setPromo]=useState(false);
 useEffect(()=>{if(!announce||!enabled||!tenant?.id)return;const key='reward-promo:'+tenant.id;try{if(sessionStorage.getItem(key))return;sessionStorage.setItem(key,'1');}catch{}setPromo(true);const timer=setTimeout(()=>setPromo(false),10000);return()=>clearTimeout(timer);},[announce,enabled,tenant?.id]);
 if(!enabled||!tenant)return null;
 return <><button type="button" aria-label="Rewards" onClick={()=>{setPromo(false);setOpen(true);}} className={announce?'h-10 w-10 rounded-full bg-white/15 flex items-center justify-center text-amber-300 shrink-0':'w-full rounded-xl border border-amber-200 bg-card p-3 flex items-center gap-2 text-amber-600 font-bold'}><Gift className="w-5 h-5"/>{!announce&&'My Rewards'}</button>
 <Dialog open={promo} onOpenChange={setPromo}><DialogContent className="max-w-[350px] rounded-2xl bg-primary text-primary-foreground text-center"><Gift className="w-14 h-14 mx-auto text-amber-300"/><DialogTitle>{tenant.name} Rewards</DialogTitle><DialogDescription className="text-primary-foreground">Iibso Xirmo oo hel points kuu noqonaayo lacag ama internet.</DialogDescription><button className="rounded-full bg-white text-primary p-2 font-bold" onClick={()=>{setPromo(false);setOpen(true);}}>Eeg Points-kayga</button></DialogContent></Dialog>
 <Dialog open={open} onOpenChange={setOpen}><DialogContent className="max-w-sm max-h-[85vh] overflow-y-auto rounded-2xl"><DialogTitle>{tenant.name} Rewards</DialogTitle><DialogDescription>Iibso, ururso, abaalmarin hel!</DialogDescription>{open&&<RewardAccount key={tenant.id} tenantId={tenant.id} brand={tenant.name} slug={tenant.slug}/>}</DialogContent></Dialog></>;
}
export function useRewardPackagePoints(){const {tenant}=useTenant();const {enabled}=useRewardsFeature();const q=useQuery({queryKey:['reward-package-badges',tenant?.id],enabled:enabled&&!!tenant?.id,queryFn:async()=>{const {data,error}=await (supabase as any).from('tenant_reward_packages').select('package_id,points').eq('tenant_id',tenant!.id).gt('points',0);if(error)throw error;return data as {package_id:string;points:number}[];},retry:false});return enabled&&!q.isError?Object.fromEntries((q.data??[]).map(x=>[x.package_id,x.points])) as Record<string,number>:{};}
