import {useEffect,useState} from 'react';
import {useQuery} from '@tanstack/react-query';
import {Gift,Share2,CheckCircle2,RefreshCw,ArrowLeft,MessageCircle,ChevronRight,X} from 'lucide-react';
import * as Dialog from '@radix-ui/react-dialog';
import {useTenant} from '@/contexts/TenantContext';
import {supabase} from '@/integrations/supabase/client';
import {readVerifiedPhone} from '@/lib/verifiedPhone';
import {useRewardsFeature} from './useRewardsFeature';
import {toast} from 'sonner';
import {useNavigate} from '@/lib/router-compat';
import {useSupportPhone} from '@/hooks/useSupportPhone';
import {BottomNavigation} from '@/components/BottomNavigation';
type Summary={points:number;usd:number;gb:number;paid:{points:number;usd:number;gb:number};history:{package_name:string;points:number;created_at:string}[];rewards:{label:string;finished_at:string}[]};
function RewardAccount({tenantId,brand,slug}:{tenantId:string;brand:string;slug:string}){
 const phone=readVerifiedPhone();
 const q=useQuery({queryKey:['tenant-reward-wallet',tenantId,phone],enabled:!!phone,refetchInterval:30000,refetchOnMount:'always',retry:false,queryFn:async()=>{const {data,error}=await (supabase as any).rpc('tenant_reward_preview',{p_phone:phone});if(error)throw error;return data as Summary;}});
 const share=async(label:string)=>{const origin=location.protocol==='https:'&&!location.hostname.includes('localhost')?location.origin:'https://iftinagents.com';const url=origin+'/t/'+encodeURIComponent(slug);const text='🎁 Waxaan '+brand+' ka helay abaalmarin: '+label+'! Iibso xirmo, ururso Points, abaalmarin hel!';try{if(navigator.share){await navigator.share({title:brand+' Rewards',text,url});return;}}catch(e){if(e instanceof Error&&e.name==='AbortError')return;}try{await navigator.clipboard.writeText(text+' '+url);toast.success('Waa la copy-gareeyay');}catch{window.open('https://wa.me/?text='+encodeURIComponent(text+' '+url),'_blank','noopener,noreferrer');}};
 return <div className="space-y-3">
 {!phone?<p className="text-sm">Fadlan account-kaaga gal.</p>:q.isError?<button className="text-sm text-destructive" onClick={()=>void q.refetch()}>Points-ka lama soo heli karin. Mar kale isku day.</button>:q.isLoading?<p>Loading...</p>:q.data&&<>
 <section className="rounded-xl border border-amber-200 bg-card p-4 space-y-3"><div className="flex items-center justify-between"><div className="flex items-center gap-2 font-semibold"><Gift className="h-5 w-5 text-amber-600"/> My Points</div><button aria-label="Refresh points" disabled={q.isFetching} onClick={()=>void q.refetch()}><RefreshCw className={'h-4 w-4 '+(q.isFetching?'animate-spin':'')}/></button></div><div className="text-2xl font-bold text-amber-600">{q.data.points.toLocaleString()} Points</div><div className="text-sm font-semibold text-emerald-600">Qiimaha Points-ka: {'$'+Number(q.data.usd).toLocaleString('en-US',{minimumFractionDigits:2,maximumFractionDigits:4})}{q.data.gb>0?' · '+q.data.gb+' GB':''}</div><p className="text-xs text-muted-foreground">Abaalmarinta waxaa bixiya maamulka kadib xaqiijinta points-ka.</p>
 <div className="border-t pt-2 space-y-2"><h3 className="text-sm font-semibold">Points History</h3>{q.data.history.map((h,i)=><div key={i} className="flex justify-between gap-2 text-sm"><span>{h.package_name}<small className="block text-muted-foreground">{new Date(h.created_at).toLocaleDateString()}</small></span><b className="text-amber-600">+{h.points}</b></div>)}{!q.data.history.length&&<p className="text-xs text-muted-foreground">Weli points ma aadan helin.</p>}</div><div className="border-t pt-3 space-y-1"><h3 className="flex items-center gap-2 font-semibold"><Gift className="w-5 h-5 text-amber-600"/> Rewards</h3><p className="text-xs text-muted-foreground">La xiriir maamulka si aad u hesho abaalmarinta.</p></div></section>
 <section className="rounded-xl border bg-card p-4 space-y-3"><div className="flex items-center justify-between"><h3 className="flex items-center gap-2 font-bold"><Gift className="h-5 w-5 text-amber-600"/> Rewards History</h3><button aria-label="Refresh rewards history" disabled={q.isFetching} onClick={()=>void q.refetch()}><RefreshCw className={'h-4 w-4 '+(q.isFetching?'animate-spin':'')}/></button></div>{q.data.paid.points>0&&<div className="rounded-xl bg-emerald-50 dark:bg-emerald-950 p-3"><p className="text-xs font-semibold text-emerald-700 dark:text-emerald-300">Points-ka aad abaalmarin ku heshay</p><b className="text-xl text-emerald-600">{q.data.paid.points} Points</b><p className="text-xs">Qiimihii points-ka: {'$'+Number(q.data.paid.usd).toFixed(2)}{q.data.paid.gb>0?' · '+q.data.paid.gb+' GB':''}</p><button className="mt-2 flex w-full items-center justify-center gap-2 rounded-lg bg-primary text-primary-foreground p-2 text-xs font-bold" onClick={()=>void share(q.data.paid.points+' Points')}><Share2 className="w-4 h-4"/> La wadaag asxaabta</button></div>}{!q.data.rewards.length&&!q.data.paid.points&&<p className="text-sm text-muted-foreground">Weli abaalmarin ma aadan helin.</p>}{q.data.rewards.map((r,i)=><div key={i} className="rounded-lg border p-3 text-sm space-y-2"><b>{r.label}</b><div className="flex items-center gap-1 text-green-600"><CheckCircle2 className="w-4 h-4"/> Received · {new Date(r.finished_at).toLocaleDateString()}</div><button className="flex w-full justify-center gap-2 items-center rounded-lg border border-primary/25 py-2 text-xs font-semibold text-primary" onClick={()=>void share(r.label)}><Share2 className="w-4 h-4"/> Share Reward</button></div>)}</section>
 </>}
 </div>;
}
export function CustomerRewards({announce=false}:{announce?:boolean}){
 const {tenant}=useTenant();const {enabled}=useRewardsFeature();const navigate=useNavigate();const [promo,setPromo]=useState(false);
 useEffect(()=>{if(!announce||!enabled||!tenant?.id)return;const key='reward-promo:'+tenant.id;try{if(sessionStorage.getItem(key))return;sessionStorage.setItem(key,'1');}catch{}setPromo(true);const timer=setTimeout(()=>setPromo(false),10000);return()=>clearTimeout(timer);},[announce,enabled,tenant?.id]);
 if(!enabled||!tenant)return null;
 return <><button type="button" aria-label="Rewards" onClick={()=>{setPromo(false);navigate('/rewards');}} className={announce?'h-10 w-10 rounded-full bg-white/15 flex items-center justify-center text-amber-300 shrink-0':'w-full rounded-xl border border-amber-200 bg-card p-3 flex items-center gap-2 text-amber-600 font-bold'}><Gift className="w-5 h-5"/>{!announce&&'My Rewards'}</button>
 <Dialog.Root open={promo} onOpenChange={setPromo}>
  <Dialog.Portal>
   <Dialog.Overlay className="fixed inset-0 z-[100] bg-black/35 data-[state=open]:animate-in data-[state=open]:fade-in-0"/>
   <Dialog.Content className="fixed left-1/2 top-1/2 z-[101] w-[calc(100%-40px)] max-w-[350px] -translate-x-1/2 -translate-y-1/2 isolate overflow-hidden rounded-2xl bg-gradient-to-br from-[#102B9B] via-[#1236C0] to-[#254FD1] px-5 py-5 text-white shadow-2xl ring-1 ring-white/15 data-[state=open]:animate-in data-[state=open]:fade-in-0 data-[state=open]:zoom-in-95 duration-200">
    <div aria-hidden="true" className="pointer-events-none absolute -right-12 -top-12 h-48 w-48 rounded-full border-[25px] border-white/5"/>
    <Dialog.Close aria-label="Xir banner-ka" className="absolute z-10 top-2 right-2 rounded-full bg-white/15 p-2 text-white hover:bg-white/25"><X className="w-4 h-4"/></Dialog.Close>
    <div className="relative flex flex-col items-center text-center">
     <img src="/rewards-gift.svg" alt="" aria-hidden="true" className="w-24 h-auto select-none pointer-events-none"/>
     <div className="mt-1 inline-flex rounded-full bg-amber-300 px-2.5 py-1 text-[10px] font-extrabold tracking-wide text-[#172D80]">CUSUB · {tenant.name.toUpperCase()} REWARDS</div>
     <Dialog.Title className="mt-2 text-lg font-extrabold">Iibso xirmo, hel Points!</Dialog.Title>
     <Dialog.Description className="mt-1 text-sm leading-relaxed text-blue-50">Iibso Xirmo oo hel points kuu noqonaayo lacag ama internet</Dialog.Description>
     <button type="button" onClick={()=>{setPromo(false);navigate('/rewards');}} className="mt-3 inline-flex items-center justify-center gap-1.5 rounded-full bg-white px-4 py-2 text-xs font-bold text-[#1236C0]">Eeg Points-kayga <ChevronRight className="w-4 h-4"/></button>
    </div>
   </Dialog.Content>
  </Dialog.Portal>
 </Dialog.Root>
 </>;
}
export function RewardsPage(){
 const {tenant}=useTenant();const {enabled}=useRewardsFeature();const navigate=useNavigate();const support=useSupportPhone();
 if(!tenant)return null;
 const contact=support.whatsappHref+'?text='+encodeURIComponent('Salaan '+tenant.name+', waxaan rabaa inaan wax ka ogaado abaalmarinta points-kayga.');
 return <div className="min-h-screen bg-background pb-28">
  <header className="bg-primary text-primary-foreground px-4 pb-4" style={{paddingTop:'calc(1rem + env(safe-area-inset-top, 0px))'}}><div className="flex items-center gap-3"><button type="button" aria-label="Dib u noqo" onClick={()=>navigate('/providers')} className="p-2 rounded-full bg-white/10"><ArrowLeft className="w-5 h-5"/></button><Gift className="w-5 h-5 text-amber-300"/><h1 className="text-lg font-bold">{tenant.name} Rewards</h1></div></header>
  <main className="max-w-lg mx-auto px-3 py-4 space-y-4">
   {enabled?<><section className="rounded-2xl bg-primary text-primary-foreground p-5"><div className="flex items-center gap-2 text-amber-300 font-bold"><Gift className="w-6 h-6"/> {tenant.name} Rewards</div><h2 className="text-xl font-bold mt-2">Iibso, ururso, abaalmarin hel!</h2><p className="text-sm opacity-90 mt-1">Iibso xirmo oo hel points kuu noqonaayo lacag ama internet.</p></section><RewardAccount key={tenant.id} tenantId={tenant.id} brand={tenant.name} slug={tenant.slug}/><a href={contact} target="_blank" rel="noopener noreferrer" className="flex items-center justify-center gap-2 rounded-xl bg-[#128C4A] text-white font-semibold py-3 px-4"><MessageCircle className="w-5 h-5"/> Nala soo xiriir WhatsApp</a></>:<p className="text-sm text-muted-foreground">Rewards hadda lama heli karo.</p>}
  </main><BottomNavigation/>
 </div>;
}
export function useRewardPackagePoints(){const {tenant}=useTenant();const {enabled}=useRewardsFeature();const q=useQuery({queryKey:['reward-package-badges',tenant?.id],enabled:enabled&&!!tenant?.id,queryFn:async()=>{const {data,error}=await (supabase as any).from('tenant_reward_packages').select('package_id,points').eq('tenant_id',tenant!.id).gt('points',0);if(error)throw error;return data as {package_id:string;points:number}[];},retry:false});return enabled&&!q.isError?Object.fromEntries((q.data??[]).map(x=>[x.package_id,x.points])) as Record<string,number>:{};}
