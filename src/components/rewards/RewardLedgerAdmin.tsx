import {useState,useRef} from 'react';
import {useQuery,useQueryClient} from '@tanstack/react-query';
import {supabase} from '@/integrations/supabase/client';
import {Dialog,DialogContent,DialogTitle,DialogDescription} from '@/components/ui/dialog';
import {toast} from 'sonner';
type Customer={phone:string;earned:number|null;used:number};
type Earning={order_id:string;package_name:string;points:number;value:number;unit:string;status:string;created_at:string};
type Payout={id:string;kind:string;amount:number;label:string;points:number;status:string;created_at:string;finished_at:string|null};
const rpc=async(action:string,args:Record<string,unknown>={})=>{const {data,error}=await (supabase as any).rpc('tenant_reward_admin',{p_action:action,...args});if(error)throw error;return data;};
const input='w-full rounded-lg border bg-background p-2.5 text-sm';
export function RewardLedgerAdmin({tenantId}:{tenantId:string}){
 const client=useQueryClient();
 const [search,setSearch]=useState(''),[phone,setPhone]=useState(''),[open,setOpen]=useState(false),[code,setCode]=useState(''),[busy,setBusy]=useState(false);
 const [kind,setKind]=useState<'cash'|'internet'>('cash'),[points,setPoints]=useState(''),[amount,setAmount]=useState(''),[provider,setProvider]=useState(''),[category,setCategory]=useState(''),[pkg,setPkg]=useState(''),[review,setReview]=useState(false);
 const request=useRef<string|null>(null),locked=useRef(false);
 const list=useQuery({queryKey:['tenant-reward-customers',tenantId,search],queryFn:async()=>((await rpc('list',{p_phone:search||null})).customers??[]) as Customer[],refetchInterval:10000});
 const detail=useQuery({queryKey:['tenant-reward-detail',tenantId,phone],enabled:!!phone,queryFn:async()=>await rpc('detail',{p_phone:phone}) as {earnings:Earning[];payouts:Payout[]},refetchInterval:5000});
 const providers=useQuery({queryKey:['tenant-reward-providers',tenantId],enabled:open&&kind==='internet',queryFn:async()=>{const {data,error}=await supabase.from('providers_config').select('id,provider_name').eq('tenant_id',tenantId).eq('is_active',true).order('display_order');if(error)throw error;return data??[];}});
 const cats=useQuery({queryKey:['tenant-reward-categories',tenantId,provider],enabled:open&&!!provider&&kind==='internet',queryFn:async()=>{const {data,error}=await supabase.from('package_categories').select('id,category_name').eq('tenant_id',tenantId).eq('provider_id',provider).eq('is_active',true).order('display_order');if(error)throw error;return data??[];}});
 const packages=useQuery({queryKey:['tenant-reward-payout-packages',tenantId,provider,category],enabled:open&&!!provider&&!!category&&kind==='internet',queryFn:async()=>{const {data,error}=await supabase.from('data_packages_config').select('id,package_name,data_amount,selling_price').eq('tenant_id',tenantId).eq('provider_id',provider).eq('category_id',category).eq('is_active',true).eq('is_discovery_root',false).order('display_order');if(error)throw error;return data??[];}});
 const selected=packages.data?.find(p=>p.id===pkg);
 const customer=list.data?.find(c=>c.phone===phone);
 const available=Math.max(0,Number(customer?.earned||0)-Number(customer?.used||0));
 const reserved=detail.data?.payouts.some(p=>p.status==='reserved');
 const n=Number(points),a=Number(amount);
 const valid=Number.isInteger(n)&&n>0&&n<=available&&n<=1000000&&(kind==='cash'?Number.isFinite(a)&&a>0&&a<=1000000:!!selected);
 async function run(action:string,args:Record<string,unknown>){if(locked.current)return false;locked.current=true;setBusy(true);try{const result=await rpc(action,{p_phone:phone,...args});if(action==='access')setCode(result.token);await Promise.all([client.invalidateQueries({queryKey:['tenant-reward-customers',tenantId]}),client.invalidateQueries({queryKey:['tenant-reward-detail',tenantId,phone]})]);toast.success(action==='pay'&&kind==='internet'?'Xirmada waa la queue-gareeyay':'Waa la kaydiyay');return true;}catch(e:any){toast.error(e?.message||'Khalad ayaa dhacay');return false;}finally{locked.current=false;setBusy(false);}}
 const start=()=>{setKind('cash');setPoints(String(available));setAmount('');setProvider('');setCategory('');setPkg('');setReview(false);request.current=null;setOpen(true);};
 const submit=async()=>{if((!valid&&!request.current)||!review||locked.current)return;request.current??=crypto.randomUUID();if(await run('pay',{p_request:request.current,p_points:n,p_kind:kind,p_amount:kind==='cash'?a:null,p_package:kind==='internet'?pkg:null})){setOpen(false);request.current=null;}};
 return <section className="space-y-3">
  <h2 className="font-bold">Reward Points — Customers</h2>
  <input className={input} placeholder="Raadi lambarka macmiilka..." value={search} onChange={e=>{setSearch(e.target.value.replace(/[^0-9]/g,''));setPhone('');setCode('');}}/>
  {list.isError&&<p className="text-destructive text-sm">Xogta rewards-ka lama helin.</p>}
  {list.data?.map(c=><button key={c.phone} className={'w-full rounded-xl border p-3 flex justify-between '+(phone===c.phone?'bg-primary/10':'bg-card')} onClick={()=>{setPhone(c.phone);setCode('');}}><b>+252{c.phone}</b><span>{Math.max(0,Number(c.earned||0)-Number(c.used||0))} Points</span></button>)}
  {phone&&<div className="rounded-xl border p-3 space-y-3">
   <h3 className="font-semibold">+252{phone} · {available} Points available</h3>
   {detail.data?.earnings.map(e=><div key={e.order_id} className="border rounded-lg p-2 text-sm"><div>{e.package_name} · +{e.points} Points · {e.value} {e.unit}</div><div>{e.status==='earned'?'Confirmed':'Awaiting review'}</div>{e.status==='pending'&&<button className="rounded bg-primary text-primary-foreground px-3 py-1" disabled={busy} onClick={()=>{if(window.confirm('Ma hubtaa inaad hubisay lacagta, account-ka iyo in xirmadii la gaarsiiyay?'))void run('approve',{p_order:e.order_id});}}>Approve points</button>}</div>)}
   <button className="w-full rounded-lg bg-primary text-primary-foreground py-2 disabled:opacity-50" disabled={busy||available<=0||!!reserved} onClick={start}>Bixi Abaalmarin</button>
   <button className="w-full rounded-lg border py-2" disabled={busy} onClick={()=>{if(window.confirm('Hubi qofka leh lambarkan. Code-kan gaarka ah wuxuu beddelayaa kii hore.'))void run('access',{});}}>Samee Rewards Access Code</button>
   {code&&<div className="rounded bg-muted p-2 break-all text-xs">Si gaar ah u sii macmiilka: {code}<button className="block underline mt-2" onClick={()=>void navigator.clipboard.writeText(code)}>Copy code</button></div>}
   <h4 className="font-semibold">Reward History</h4>
   {detail.data?.payouts.map(p=><div key={p.id} className="rounded-lg border p-2 text-sm"><div>{p.label} · -{p.points} Points</div><div>{p.status==='fulfilled'?'Received':p.status==='reserved'?'Delivery pending / verification': 'Cancelled'} · {new Date(p.created_at).toLocaleDateString()}</div>{p.status==='reserved'&&<button className="underline text-xs" disabled={busy} onClick={()=>{if(window.confirm('Ma hubtaa inaan xirmada la dirin?'))void run('cancel',{p_request:p.id});}}>Cancel failed delivery</button>}</div>)}
  </div>}
  {open&&<Dialog open onOpenChange={v=>{if(!v&&!busy&&!request.current)setOpen(false);}}><DialogContent className="max-w-sm rounded-2xl"><DialogTitle>{review?'Ma hubtaa?':'Bixi Abaalmarin'}</DialogTitle><DialogDescription>+252{phone} · {available} Points</DialogDescription>
   {review?<div className="space-y-3"><p>{kind==='cash'?'Lacag $'+a:selected?.package_name+' · '+selected?.data_amount} · {n} Points</p><p className="text-sm">{kind==='cash'?'Ma xaqiijinaysaa in lacagta aad siisay?':'Ma hubtaa inaad xirmada si automatic ah u dirto? Points-ka waxaa laga jarayaa marka delivery-gu guuleysto.'}</p><div className="grid grid-cols-2 gap-2"><button className="border rounded p-2" disabled={busy} onClick={()=>{if(request.current){setOpen(false);request.current=null;void detail.refetch();void list.refetch();}else setReview(false);}}>Ka noqo</button><button className="bg-green-600 text-white rounded p-2" disabled={busy||(!valid&&!request.current)} onClick={()=>void submit()}>OK</button></div></div>:<div className="space-y-3"><div className="grid grid-cols-2 gap-2">{(['cash','internet'] as const).map(k=><button key={k} className={'rounded border p-2 '+(kind===k?'bg-primary text-primary-foreground':'')} onClick={()=>setKind(k)}>{k==='cash'?'Lacag':'Internet'}</button>)}</div><label className="text-sm">Points laga jarayo<input type="number" min="1" max={available} className={input} value={points} onChange={e=>setPoints(e.target.value)}/></label>
   {kind==='cash'?<label className="text-sm">Lacagta aad bixisay ($)<input type="number" min="0.01" step="0.01" className={input} value={amount} onChange={e=>setAmount(e.target.value)}/></label>:<><select className={input} value={provider} onChange={e=>{setProvider(e.target.value);setCategory('');setPkg('');}}><option value="">Dooro shirkadda</option>{providers.data?.filter(p=>['hormuud','somnet','somtel','amtel'].includes(p.provider_name.toLowerCase())).map(p=><option key={p.id} value={p.id}>{p.provider_name}</option>)}</select><select className={input} value={category} onChange={e=>{setCategory(e.target.value);setPkg('');}}><option value="">Dooro category</option>{cats.data?.map(c=><option key={c.id} value={c.id}>{c.category_name}</option>)}</select><select className={input} value={pkg} onChange={e=>setPkg(e.target.value)}><option value="">Dooro package</option>{packages.data?.map(p=><option key={p.id} value={p.id}>{p.package_name} · {p.data_amount} · ${p.selling_price}</option>)}</select></>}
   <button className="w-full bg-primary text-primary-foreground rounded-lg p-3 disabled:opacity-50" disabled={!valid} onClick={()=>setReview(true)}>{kind==='internet'?'Dir Xirmada':'Xaqiiji Bixinta'}</button></div>}
   </DialogContent></Dialog>}
 </section>;
}
