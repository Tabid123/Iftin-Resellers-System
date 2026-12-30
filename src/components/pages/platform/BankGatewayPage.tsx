import { useState, type FormEvent } from 'react';
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { Landmark, Plus, RefreshCw, ShieldCheck } from 'lucide-react';
import { platformSupabase as db } from '@/integrations/supabase/client';
import { Button } from '@/components/ui/button';
import { BankUnmatchedList } from '@/components/admin/BankUnmatchedList';
type RouteRow={id:string;account_no:string;app_name:string;destination_type:string;tenant_id:string|null;standalone_key:string|null;enabled:boolean};
type EventRow={id:string;account_no:string;tran_no:string;state:string;received_at:string};
type Tenant={id:string;name:string;slug:string};
const field='w-full rounded-lg border border-input bg-background px-3 py-2 text-sm';
export default function BankGatewayPage(){
 const qc=useQueryClient();
 const [show,setShow]=useState(false);
 const [type,setType]=useState<'standalone'|'reseller_tenant'>('reseller_tenant');
 const [destination,setDestination]=useState('');
 const [account,setAccount]=useState('');
 const [search,setSearch]=useState('');
 const [tab,setTab]=useState<'routes'|'transactions'>('routes');
 const routes=useQuery({queryKey:['bank-gateway','routes'],queryFn:async()=>{const {data,error}=await db.from('iftin_bank_routes').select('id,account_no,app_name,destination_type,tenant_id,standalone_key,enabled').order('created_at',{ascending:false});if(error)throw error;return (data??[]) as RouteRow[];}});
 const tenants=useQuery({queryKey:['bank-gateway','tenants'],enabled:show&&type==='reseller_tenant',queryFn:async()=>{const {data,error}=await db.from('tenants').select('id,name,slug').order('name').limit(1000);if(error)throw error;return (data??[]) as Tenant[];}});
 const events=useQuery({queryKey:['bank-gateway','events'],queryFn:async()=>{const {data,error}=await db.from('iftin_bank_inbox').select('id,account_no,tran_no,state,received_at').order('received_at',{ascending:false}).limit(100);if(error)throw error;return (data??[]) as EventRow[];}});
 const add=useMutation({mutationFn:async()=>{
   if(!/^[0-9A-Za-z-]{1,80}$/.test(account.trim()))throw new Error('Enter a valid account number.');
   const selected=tenants.data?.find(t=>t.id===destination);
   const standalone=destination==='najax'?'Najax Data':destination==='awdheegle'?'Awdheegle Data':null;
   const name=type==='standalone'?standalone:selected?.name;
   if(!name)throw new Error('Choose an application.');
   const {error}=await db.from('iftin_bank_routes').insert({bank_code:'salaam',account_no:account.trim(),app_name:name,destination_type:type,tenant_id:type==='reseller_tenant'?destination:null,standalone_key:type==='standalone'?destination:null});
   if(error)throw error;
 },onSuccess:()=>{setAccount('');setDestination('');setShow(false);void qc.invalidateQueries({queryKey:['bank-gateway','routes']});}});
 const all=routes.data??[];const logs=events.data??[];
 const filtered=all.filter(r=>[r.app_name,r.account_no].some(v=>v.toLowerCase().includes(search.toLowerCase())));
 const visibleEvents=logs.filter(r=>[r.tran_no,r.account_no,r.state].some(v=>v.toLowerCase().includes(search.toLowerCase())));
 const error=routes.error||events.error;
 const cards=[['Registered accounts',all.length],['Enabled routes',all.filter(r=>r.enabled).length],['Independent apps',new Set(all.filter(r=>r.destination_type==='standalone').map(r=>r.standalone_key)).size],['Pending / failed (latest 100)',logs.filter(e=>['queued','failed','unmapped'].includes(e.state)).length]];
 const submit=(e:FormEvent)=>{e.preventDefault();if(!add.isPending)add.mutate();};
 return <div className="space-y-6 p-4 sm:p-7 lg:p-8">
  <div className="flex flex-wrap items-center justify-between gap-3"><div className="flex items-center gap-3"><span className="rounded-xl bg-blue-100 p-3 text-blue-700"><Landmark className="h-6 w-6"/></span><div><h1 className="text-2xl font-bold">Bank Gateway</h1><p className="text-sm text-muted-foreground">Salaam Bank · One API, multiple applications</p></div></div><div className="flex gap-2"><Button variant="outline" onClick={()=>{void routes.refetch();void events.refetch();}}><RefreshCw className="mr-2 h-4 w-4"/>Refresh</Button><Button onClick={()=>{add.reset();setShow(!show)}}><Plus className="mr-2 h-4 w-4"/>Add account</Button></div></div>
  <div className="flex items-start gap-2 rounded-xl border border-amber-300 bg-amber-50 p-3 text-sm text-amber-900"><ShieldCheck className="h-5 w-5 shrink-0"/>Staging setup: new account mappings are disabled until verified. Existing bank integrations are unaffected.</div>
  {error&&<p role="alert" className="rounded-lg border border-red-200 p-3 text-sm text-red-600">Unable to load gateway data. Refresh to retry.</p>}
  <div className="grid grid-cols-2 gap-3 xl:grid-cols-4">{cards.map(([label,count])=><div key={label} className="rounded-xl border bg-card p-4"><p className="text-xs text-muted-foreground">{label}</p><p className="mt-2 text-2xl font-bold">{error||routes.isLoading||events.isLoading?'—':count}</p></div>)}</div>
  {show&&<form onSubmit={submit} className="space-y-4 rounded-xl border bg-card p-4"><h2 className="font-semibold">Register bank account</h2><div className="grid gap-3 sm:grid-cols-3"><label className="space-y-1 text-sm">Application type<select className={field} value={type} onChange={e=>{setType(e.target.value as typeof type);setDestination('');}}><option value="reseller_tenant">Tenant app</option><option value="standalone">Independent app</option></select></label><label className="space-y-1 text-sm">Application<select className={field} required value={destination} onChange={e=>setDestination(e.target.value)}><option value="">Select application</option>{type==='standalone'?<><option value="najax">Najax Data</option><option value="awdheegle">Awdheegle Data</option></>:tenants.data?.map(t=><option key={t.id} value={t.id}>{t.name} ({t.slug})</option>)}</select>{tenants.isError&&type==='reseller_tenant'&&<span className="text-red-600">Unable to load tenants.</span>}</label><label className="space-y-1 text-sm">Salaam account number<input className={field} required maxLength={80} value={account} onChange={e=>setAccount(e.target.value)} autoComplete="off" placeholder="Beneficiary account number"/></label></div>{add.isError&&<p role="alert" className="text-sm text-red-600">{add.error instanceof Error?add.error.message:'Could not save. Check for duplicate account.'}</p>}<div className="flex gap-2"><Button type="submit" disabled={add.isPending||!destination||!account.trim()}>{add.isPending?'Saving…':'Save draft'}</Button><Button type="button" variant="outline" onClick={()=>setShow(false)}>Cancel</Button></div></form>}
  <BankUnmatchedList platform />
  <div className="rounded-xl border bg-card"><div className="flex flex-wrap items-center justify-between gap-3 border-b p-4"><div className="flex gap-2"><Button variant={tab==='routes'?'default':'outline'} onClick={()=>{setTab('routes');setSearch('')}}>Accounts</Button><Button variant={tab==='transactions'?'default':'outline'} onClick={()=>{setTab('transactions');setSearch('')}}>Transactions</Button></div><input className={field+' sm:w-64'} placeholder={tab==='routes'?'Search app or account':'Search transaction'} value={search} onChange={e=>setSearch(e.target.value)}/></div>
  <div className="overflow-x-auto">{tab==='routes'?<table className="w-full whitespace-nowrap text-left text-sm"><thead className="border-b text-muted-foreground"><tr>{['Application','Type','Bank account','Status'].map(x=><th key={x} className="p-3 font-medium">{x}</th>)}</tr></thead><tbody>{filtered.map(r=><tr key={r.id} className="border-b last:border-0"><td className="p-3 font-medium">{r.app_name}</td><td className="p-3">{r.destination_type==='standalone'?'Independent':'Tenant'}</td><td className="p-3 font-mono">{r.account_no}</td><td className="p-3">{r.enabled?'Enabled':'Draft · Disabled'}</td></tr>)}</tbody></table>:<table className="w-full whitespace-nowrap text-left text-sm"><thead className="border-b text-muted-foreground"><tr>{['Transaction','Account','Status','Received'].map(x=><th className="p-3 font-medium" key={x}>{x}</th>)}</tr></thead><tbody>{visibleEvents.map(e=><tr key={e.id} className="border-b last:border-0"><td className="p-3 font-mono">{e.tran_no}</td><td className="p-3 font-mono">{e.account_no}</td><td className="p-3">{e.state}</td><td className="p-3">{new Date(e.received_at).toLocaleString('en-GB',{timeZone:'Africa/Mogadishu'})}</td></tr>)}</tbody></table>}{(tab==='routes'?routes.isLoading:events.isLoading)?<p className="p-6 text-center text-sm text-muted-foreground">Loading…</p>:!error&&(tab==='routes'?filtered.length:visibleEvents.length)===0&&<p className="p-8 text-center text-sm text-muted-foreground">{tab==='routes'?'No matching accounts. Register an application to get started.':'No matching transactions.'}</p>}</div></div>
 </div>;
}
