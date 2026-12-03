import { createClient } from 'https://esm.sh/@supabase/supabase-js@2.112.3';
const endpoint='https://topup.amtelevc.com:3000/payment/services/SYNCAPIRequestMgrService';
const headers={'Access-Control-Allow-Origin':'*','Access-Control-Allow-Headers':'authorization, x-client-info, apikey, content-type, x-tenant-id','Access-Control-Allow-Methods':'POST, OPTIONS','Content-Type':'application/json','Cache-Control':'no-store'};
const json=(body:unknown,status=200)=>new Response(JSON.stringify(body),{status,headers});
const esc=(v:unknown)=>String(v??'').replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;').replace(/"/g,'&quot;').replace(/'/g,'&apos;');
const uuid=/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
function tag(xml:string,name:string){
 const pattern=new RegExp('<(?:[\\w.-]+:)?'+name+'(?:\\s[^>]*)?>\\s*([^<>]*?)\\s*</(?:[\\w.-]+:)?'+name+'\\s*>','g');
 const found=[...xml.matchAll(pattern)];
 return found.length===1?found[0][1].trim():null;
}
function param(key:string,value:unknown){return '<req:Parameter><com:Key>'+esc(key)+'</com:Key><com:Value>'+esc(value)+'</com:Value></req:Parameter>';}
function ref(key:string,value:unknown){return '<req:ReferenceItem><com:Key>'+esc(key)+'</com:Key><com:Value>'+esc(value)+'</com:Value></req:ReferenceItem>';}
function queryEnvelope(c:any,id:string){
 const time=new Date(Date.now()+3*3600000).toISOString().replace(/\D/g,'').slice(0,14);
 return '<soapenv:Envelope xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/" xmlns:api="http://cps.huawei.com/synccpsinterface/api_requestmgr" xmlns:req="http://cps.huawei.com/synccpsinterface/request" xmlns:com="http://cps.huawei.com/synccpsinterface/common"><soapenv:Header/><soapenv:Body><api:Request><req:Header><req:Version>1.0</req:Version><req:CommandID>InitTrans_Query Airtime Inventory</req:CommandID><req:OriginatorConversationID>'+esc(id)+'</req:OriginatorConversationID><req:Caller><req:CallerType>2</req:CallerType><req:ThirdPartyID>'+esc(c.third_party_id)+'</req:ThirdPartyID><req:Password>'+esc(c.password)+'</req:Password></req:Caller><req:KeyOwner>1</req:KeyOwner><req:Timestamp>'+time+'</req:Timestamp></req:Header><req:Body><req:Identity><req:Initiator><req:IdentifierType>12</req:IdentifierType><req:Identifier>'+esc(c.account_phone)+'</req:Identifier><req:SecurityCredential>'+esc(c.security_credential)+'</req:SecurityCredential><req:ShortCode>'+esc(c.account_phone)+'</req:ShortCode></req:Initiator><req:ReceiverParty><req:IdentifierType>4</req:IdentifierType><req:Identifier>'+esc(c.account_phone)+'</req:Identifier></req:ReceiverParty></req:Identity><req:TransactionRequest><req:Parameters>'+param('AccountType','Airtime Account for Agent')+param('TargetOrgList',c.account_phone)+'</req:Parameters></req:TransactionRequest><req:ReferenceData>'+ref('POSDeviceID',c.pos_device_id)+'</req:ReferenceData></req:Body></api:Request></soapenv:Body></soapenv:Envelope>';
}
function transportError(error:unknown){
 const e=error instanceof Error?error:new Error('unknown');
 const cause=e.cause instanceof Error?e.cause.message:'';
 const detail=e.name+' '+e.message+' '+cause;
 if(/certificate|unknownissuer|invalid peer|cert verification|self.signed|notvalidforname/i.test(detail))return 'Amtel TLS certificate verification failed';
 if(/tls|ssl|handshake/i.test(detail))return 'Amtel TLS handshake failed';
 if(/dns|lookup|name resolution|resolve host|nodename/i.test(detail))return 'Amtel DNS resolution failed';
 if(/connection refused|econnrefused/i.test(detail))return 'Amtel TCP connection refused on port 3000';
 if(/network is unreachable|no route|enetunreach/i.test(detail))return 'Amtel network route unavailable';
 if(/reset|econnreset|unexpected eof|broken pipe/i.test(detail))return 'Amtel connection closed before HTTP response';
 if(/timeout|timed out|abort/i.test(detail))return 'Amtel connection timed out';
 return 'Amtel network transport failed before HTTP response';
}
async function queryBalance(c:any){
 const id='S_'+crypto.randomUUID().replace(/-/g,'');
 let response:Response;
 const started=Date.now();
 try{
  response=await fetch(endpoint,{method:'POST',headers:{'Content-Type':'text/xml; charset=utf-8',SOAPAction:'""'},body:queryEnvelope(c,id),redirect:'error',signal:AbortSignal.timeout(20000)});
 }catch(error){
  const message=transportError(error);
  console.warn('Amtel balance transport diagnostic',JSON.stringify({message,elapsed_ms:Date.now()-started}));
  throw new Error(message);
 }
 if(!response.ok)throw new Error('Amtel HTTP '+response.status);
 let xml:string;
 try{xml=await response.text();}catch(error){const message=transportError(error);console.warn('Amtel balance response diagnostic',JSON.stringify({message,elapsed_ms:Date.now()-started}));throw new Error(message);}
 console.info('Amtel balance HTTP diagnostic',JSON.stringify({http_status:response.status,elapsed_ms:Date.now()-started}));
 if(xml.length>500000||/<!DOCTYPE|<!ENTITY/i.test(xml)||!/<(?:[\w.-]+:)?Result(?:\s|>)/.test(xml)||tag(xml,'OriginatorConversationID')!==id)throw new Error('Amtel response could not be verified');
 const result=tag(xml,'ResultCode');
 if(result!=='0'||tag(xml,'ResultType')!=='0')throw new Error('Amtel rejected balance query'+(result&&/^\d{1,10}$/.test(result)?' (code '+result+')':''));
 // The supplied documentation includes the query request but not its response.
 // Only a single explicitly named, numeric airtime balance may be shown.
 const balances:string[]=[];
 for(const m of xml.matchAll(/<(?:[\w.-]+:)?ResultParameter(?:\s[^>]*)?>[\s\S]*?<\/(?:[\w.-]+:)?ResultParameter\s*>/g)){
  const k=tag(m[0],'Key'),v=tag(m[0],'Value');
  if(k&&['AirtimeBalance','AvailableAirtimeBalance','AirtimeInventoryBalance'].includes(k)&&v&&/^\d{1,14}(?:\.\d{1,4})?$/.test(v))balances.push(v);
 }
 return balances.length===1?Number(balances[0]):null;
}
Deno.serve(async(req)=>{
 if(req.method==='OPTIONS')return new Response(null,{headers});
 if(req.method!=='POST')return json({error:'method_not_allowed'},405);
 try{
  const url=Deno.env.get('SUPABASE_URL')!,key=Deno.env.get('SUPABASE_ANON_KEY')!,service=Deno.env.get('SUPABASE_SERVICE_ROLE_KEY')!;
  const auth=req.headers.get('Authorization');
  if(!auth?.startsWith('Bearer '))return json({error:'unauthorized'},401);
  const user=createClient(url,key,{global:{headers:{Authorization:auth}},auth:{persistSession:false,autoRefreshToken:false}});
  const {data:authData,error:authError}=await user.auth.getUser();
  if(authError||!authData.user)return json({error:'unauthorized'},401);
  const role=await user.rpc('is_super_admin');
  if(role.error||role.data!==true)return json({error:'super_admin_required'},403);
  const b=await req.json();const tid=String(b.tenant_id??'');
  if(!uuid.test(tid))return json({error:'invalid_tenant'},400);
  const admin=createClient(url,service,{auth:{persistSession:false,autoRefreshToken:false}});
  const tenant=await admin.from('tenants').select('id').eq('id',tid).maybeSingle();
  if(tenant.error||!tenant.data)return json({error:'tenant_not_found'},404);
  const rpc=async(name:string,params:Record<string,unknown>)=>{const r=await admin.rpc(name,params);if(r.error)throw new Error('Amtel operation rejected');return r.data;};
  const scope={p_tenant_id:tid};
  switch(b.action){
   case 'status':return json({integration:await rpc('amtel_admin_status',scope),catalog:await rpc('amtel_admin_catalog',scope)});
   case 'save':{
    const fields=['account_phone','receiver_party','third_party_id','pos_device_id'];
    if(fields.some(f=>typeof b[f]!=='string'||!b[f].trim()||b[f].length>100)||!/^25271\d{7}$/.test(b.account_phone)||!/^25271\d{7}$/.test(b.receiver_party))return json({error:'invalid_account_fields'},400);
    for(const k of ['password','security_credential'])if(b[k]!=null&&(typeof b[k]!=='string'||b[k].length>4096))return json({error:'invalid_credentials'},400);
    return json({integration:await rpc('amtel_admin_save',{...scope,p_account_phone:b.account_phone,p_receiver_party:b.receiver_party,p_third_party_id:b.third_party_id,p_password:b.password||null,p_security_credential:b.security_credential||null,p_pos_device_id:b.pos_device_id})});
   }
   case 'set_active':{
    if(typeof b.is_active!=='boolean')return json({error:'invalid_active_flag'},400);
    const r=await admin.rpc('amtel_admin_set_active',{...scope,p_is_active:b.is_active});
    if(r.error){
     const allowed=['credentials_not_configured','test_connection_required','dispatch_not_ready','tenant_not_eligible','valid_offer_mapping_required'];
     return json({error:allowed.includes(r.error.message)?r.error.message:'amtel_activation_rejected'},409);
    }
    return json({success:true,integration:r.data});
   }
   case 'map':{
    if(!uuid.test(String(b.package_id??''))||(b.offer_id!==null&&(!Number.isInteger(b.offer_id)||b.offer_id<=0)))return json({error:'invalid_mapping'},400);
    return json({catalog:await rpc('amtel_admin_map',{...scope,p_package_id:b.package_id,p_offer_id:b.offer_id})});
   }
   case 'test':{
    const c=await rpc('amtel_admin_credentials',scope);if(!c?.password||!c?.security_credential)return json({error:'credentials_not_configured'},400);
    let balance:number|null;
    try{balance=await queryBalance(c);}catch(e){
     const msg=e instanceof Error&&/^Amtel (HTTP|rejected|response|TLS|DNS|TCP|network|connection)/.test(e.message)?e.message:'Amtel network/TLS connection failed or timed out';
     const integration=await rpc('amtel_admin_record_test',{...scope,p_revision:c.revision,p_connected:false,p_balance:null,p_error:msg});
     return json({success:false,integration,error:msg});
    }
    const integration=await rpc('amtel_admin_record_test',{...scope,p_revision:c.revision,p_connected:true,p_balance:balance,p_error:null});
    return json({success:true,integration,balance_verified:balance!==null});
   }
   default:return json({error:'unknown_action'},400);
  }
 }catch{return json({error:'Amtel operation failed; check configuration and permissions'},400);}
});
