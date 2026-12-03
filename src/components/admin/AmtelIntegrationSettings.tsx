import { useCallback, useEffect, useState } from 'react';
import { PlugZap, ShieldCheck, RefreshCw } from 'lucide-react';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Badge } from '@/components/ui/badge';
import { Switch } from '@/components/ui/switch';
import { toast } from '@/hooks/use-toast';
import { supabase } from '@/integrations/supabase/client';

type Status = {configured:boolean;connection_status:string;is_active:boolean;account_phone?:string;receiver_party?:string;third_party_id?:string;pos_device_id?:string;balance?:number|null;last_tested_at?:string|null;last_error?:string|null;mapped_packages?:number};
type Offer={offer_id:number;category:string;description:string;amount:number};
type Package={id:string;name:string;amount:number;offer_id:number|null;category:string|null};
type Catalog={offers:Offer[];packages:Package[]};
const empty:Status={configured:false,connection_status:'untested',is_active:false};
const fields=[['account_phone','Agent account phone'],['receiver_party','Receiver party'],['third_party_id','Third Party ID'],['pos_device_id','POS Device ID'],['password','Caller Password'],['security_credential','Security Credential']] as const;
const initial={account_phone:'',receiver_party:'',third_party_id:'',pos_device_id:'',password:'',security_credential:''};
export default function AmtelIntegrationSettings({tenantId,client}:{tenantId:string;client:typeof supabase}){
 const [state,setState]=useState<Status>(empty),[form,setForm]=useState(initial),[catalog,setCatalog]=useState<Catalog>({offers:[],packages:[]}),[busy,setBusy]=useState(true),[error,setError]=useState('');
 const invoke=useCallback(async(body:Record<string,unknown>)=>{
  const {data,error}=await client.functions.invoke('amtel-integration',{body:{...body,tenant_id:tenantId}});
  if(error){
   let message=error.message||'Amtel request failed';
   const context=(error as {context?:Response}).context;
   if(context){try{const payload=await context.json();if(typeof payload.error==='string')message=payload.error;}catch{/* keep safe fallback */}}
   throw new Error(message);
  }
  return data;
 },[client,tenantId]);
 const apply=(s:Status)=>{setState(s);setForm({account_phone:s.account_phone||'',receiver_party:s.receiver_party||'',third_party_id:s.third_party_id||'',pos_device_id:s.pos_device_id||'',password:'',security_credential:''});};
 const load=useCallback(async()=>{
  setBusy(true);setError('');
  try{const d=await invoke({action:'status'});if(d.error)throw new Error(d.error);apply(d.integration||empty);setCatalog(d.catalog||{offers:[],packages:[]});}
  catch(e){setError(e instanceof Error?e.message:'Status unavailable');}finally{setBusy(false);}
 },[invoke]);
 useEffect(()=>{void load();},[load]);
 async function run(body:Record<string,unknown>){
  if(busy)return;setBusy(true);setError('');
  try{
   const d=await invoke(body);
   if(d.integration)apply(d.integration);
   if(d.catalog)setCatalog(d.catalog);
   if(d.error)throw new Error(d.error);
   toast({title:body.action==='test'?(d.balance_verified?'Connected — balance verified':'Connected — balance format unverified'): 'Amtel settings saved'});
  }catch(e){setError(e instanceof Error?e.message:'Request failed');}
  finally{setBusy(false);}
 }
 const matched=catalog.packages.filter(p=>p.offer_id!==null).length;
 const configured=state.configured;
 const canEnable=configured&&state.connection_status==='connected'&&catalog.packages.some(p=>p.offer_id!==null&&catalog.offers.some(o=>o.offer_id===p.offer_id&&Number(o.amount)===Number(p.amount)));
 return <div className="mx-auto w-full max-w-2xl space-y-4 pb-8">
 <Card><CardHeader><div className="flex items-center justify-between gap-3"><CardTitle className="flex items-center gap-2"><PlugZap className="h-5 w-5"/> Amtel API</CardTitle><Badge variant={state.connection_status==='connected'?'default':'secondary'}>{state.connection_status==='connected'?'Connected':state.connection_status==='failed'?'Failed':'Untested'}</Badge></div><CardDescription>Super Admin · Tenant gaar ah · Credentials-ka Vault ayaa lagu kaydiyaa.</CardDescription></CardHeader>
 <CardContent className="space-y-4">
 <form onSubmit={e=>{e.preventDefault();void run({action:'save',...form});}} className="space-y-4">
 <div className="grid gap-3 sm:grid-cols-2">{fields.map(([name,label])=>{const secret=name==='password'||name==='security_credential';return <div key={name} className="space-y-1.5"><Label htmlFor={'amtel-'+name}>{label}</Label><Input id={'amtel-'+name} type={secret?'password':'text'} autoComplete={secret?'new-password':'off'} value={form[name]} required={!secret||!configured} disabled={busy||state.is_active} placeholder={secret&&configured?'Saved — blank to keep':name.includes('phone')||name==='receiver_party'?'25271XXXXXXX':''} onChange={e=>setForm(old=>({...old,[name]:e.target.value}))}/></div>;})}</div>
 <div className="flex flex-wrap gap-2"><Button type="submit" disabled={busy||state.is_active}>Save Credentials</Button><Button type="button" variant="outline" disabled={busy||!configured} onClick={()=>void run({action:'test'})}><RefreshCw className="mr-2 h-4 w-4"/>Test Connection / Balance</Button><Button type="button" variant="ghost" disabled={busy} onClick={()=>void load()}>Refresh</Button></div>
 </form>
 <div className="grid grid-cols-2 gap-3 rounded-xl border p-3"><div><p className="text-xs text-muted-foreground">Last verified balance</p><strong>{state.balance==null?'—':'$'+Number(state.balance).toFixed(2)}</strong></div><div><p className="text-xs text-muted-foreground">Last test</p><strong className="text-sm">{state.last_tested_at?new Date(state.last_tested_at).toLocaleString('en-GB',{timeZone:'Africa/Mogadishu'}):'—'}</strong></div><div><p className="text-xs text-muted-foreground">API delivery</p><strong>{state.is_active?'ON':'OFF — USSD unchanged'}</strong></div><div><p className="text-xs text-muted-foreground">Mapped packages</p><strong>{matched}/{catalog.packages.length}</strong></div></div>
 <div className="rounded-xl border p-4 flex items-start justify-between gap-4"><div className="space-y-1"><Label htmlFor="amtel-api-enable" className="font-semibold">Enable Amtel API Delivery</Label><p className="text-xs text-muted-foreground">ON: dalabyada cusub ee lacagtooda la xaqiijiyey, xirmadooduna API mapping sax ah leedahay ayaa Amtel API adeegsanaya. Xirmooyinka kale USSD ayay ku sii shaqeynayaan.</p><p className="text-xs text-muted-foreground">OFF: dalabyada cusub USSD; dalab API hore loo diray dib looma dirayo.</p>{!state.is_active&&!canEnable&&<p className="text-xs text-amber-600">Save Credentials, Test Connection iyo Offer Mapping sax ah ayaa loo baahan yahay.</p>}</div><Switch id="amtel-api-enable" checked={state.is_active} disabled={busy||(!state.is_active&&!canEnable)} onCheckedChange={next=>{if(next&&!window.confirm('Enable real paid Amtel API delivery for this tenant?'))return;void run({action:'set_active',is_active:next});}} /></div>
 {error&&<p role="alert" className="rounded-lg bg-red-50 p-3 text-sm text-red-700">{error}</p>}
 {state.last_error&&state.last_error!==error&&<p className="text-sm text-red-600">{state.last_error}</p>}
 <p className="flex gap-2 text-xs text-muted-foreground"><ShieldCheck className="h-4 w-4 shrink-0"/> Test Connection ma iibsanayo xirmo. Password-yada dib looma soo bandhigo.</p>
 </CardContent></Card>
 <Card><CardHeader><CardTitle className="text-base">Amtel Offer Mapping</CardTitle><CardDescription>Dooro offer-ka saxda ah ee xirmada. Qiimaha iyo nooca xirmada hubi; mapping-ku ma beddelayo qiimaha.</CardDescription></CardHeader>
 <CardContent className="space-y-3">{catalog.packages.map(p=><div key={p.id} className="rounded-lg border p-3 space-y-2"><div className="flex justify-between gap-2"><strong className="text-sm">{p.name}</strong><span className="text-sm tabular-nums">${Number(p.amount).toFixed(2)}</span></div><p className="text-xs text-muted-foreground">{p.category||'—'}</p><select aria-label={'Offer for '+p.name} className="w-full rounded-md border bg-background p-2 text-sm" value={p.offer_id??''} disabled={busy||state.is_active} onChange={e=>{const v=e.target.value?Number(e.target.value):null;if(window.confirm('Save this offer mapping for '+p.name+'?'))void run({action:'map',package_id:p.id,offer_id:v});}}><option value="">Unmapped</option>{catalog.offers.filter(o=>Number(o.amount)===Number(p.amount)||o.offer_id===p.offer_id).map(o=><option key={o.offer_id} value={o.offer_id}>{o.offer_id} · {o.category} · {o.description}</option>)}</select></div>)}{!busy&&!catalog.packages.length&&<p className="text-sm text-muted-foreground">No active Amtel packages.</p>}</CardContent></Card></div>;
}
