import { createClient } from 'https://esm.sh/@supabase/supabase-js@2.112.3';
const endpoint='https://topup.amtelevc.com:3000/payment/services/SYNCAPIRequestMgrService';
const json=(value:unknown,status=200)=>new Response(JSON.stringify(value),{status,headers:{'Content-Type':'application/json','Cache-Control':'no-store'}});
const esc=(value:unknown)=>String(value??'').replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;').replace(/"/g,'&quot;').replace(/'/g,'&apos;');
function tag(xml:string,name:string){
 const re=new RegExp('<(?:[\\w.-]+:)?'+name+'(?:\\s[^>]*)?>\\s*([^<>]*?)\\s*</(?:[\\w.-]+:)?'+name+'\\s*>','g');
 const result=[...xml.matchAll(re)];return result.length===1?result[0][1].trim():null;
}
function reference(xml:string,key:string){
 const values=[];
 for(const match of xml.matchAll(/<(?:[\w.-]+:)?ReferenceItem(?:\s[^>]*)?>[\s\S]*?<\/(?:[\w.-]+:)?ReferenceItem\s*>/g)){
  if(tag(match[0],'Key')===key)values.push(tag(match[0],'Value'));
 }
 return values.length===1?values[0]:null;
}
function envelope(c:any){
 const ts=new Date(Date.now()+3*3600000).toISOString().replace(/\D/g,'').slice(0,14);
 return '<soapenv:Envelope xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/" xmlns:api="http://cps.huawei.com/synccpsinterface/api_requestmgr" xmlns:req="http://cps.huawei.com/synccpsinterface/request" xmlns:com="http://cps.huawei.com/synccpsinterface/common" xmlns:cus="http://cps.huawei.com/cpsinterface/customizedrequest"><soapenv:Header/><soapenv:Body><api:Request><req:Header><req:Version>1.0</req:Version><req:CommandID>InitTrans_EVCBuyBundle</req:CommandID><req:OriginatorConversationID>'+esc(c.conversation_id)+'</req:OriginatorConversationID><req:Caller><req:CallerType>2</req:CallerType><req:ThirdPartyID>'+esc(c.third_party_id)+'</req:ThirdPartyID><req:Password>'+esc(c.password)+'</req:Password></req:Caller><req:KeyOwner>1</req:KeyOwner><req:Timestamp>'+ts+'</req:Timestamp></req:Header><req:Body><req:Identity><req:Initiator><req:IdentifierType>12</req:IdentifierType><req:Identifier>'+esc(c.account_phone)+'</req:Identifier><req:SecurityCredential>'+esc(c.security_credential)+'</req:SecurityCredential><req:ShortCode>'+esc(c.account_phone)+'</req:ShortCode></req:Initiator><req:ReceiverParty><req:IdentifierType>4</req:IdentifierType><req:Identifier>'+esc(c.receiver_party)+'</req:Identifier></req:ReceiverParty></req:Identity><req:TransactionRequest><req:Parameters><req:Parameter><com:Key>RechargedMSISDN</com:Key><com:Value>'+esc(c.receiver_phone)+'</com:Value></req:Parameter><req:Amount>'+Number(c.amount).toFixed(2)+'</req:Amount><req:Currency>USD</req:Currency></req:Parameters></req:TransactionRequest><req:ReferenceData><req:ReferenceItem><com:Key>OfferingId</com:Key><com:Value>'+esc(c.offer_id)+'</com:Value></req:ReferenceItem></req:ReferenceData><req:Remark>'+esc(c.conversation_id)+'</req:Remark></req:Body></api:Request></soapenv:Body></soapenv:Envelope>';
}
async function buy(c:any){
 const r=await fetch(endpoint,{method:'POST',headers:{'Content-Type':'text/xml; charset=utf-8',SOAPAction:'""'},body:envelope(c),redirect:'error',signal:AbortSignal.timeout(20000)});
 if(!r.ok)return {outcome:'verification_required',message:'Amtel HTTP '+r.status+'; verify carrier before resending',transaction_id:null};
 const xml=await r.text();
 if(xml.length>500000||/<!DOCTYPE|<!ENTITY/i.test(xml)||!/<(?:[\w.-]+:)?Result(?:\s|>)/.test(xml)||tag(xml,'OriginatorConversationID')!==c.conversation_id)return {outcome:'verification_required',message:'Amtel response identity unverified',transaction_id:null};
 const code=tag(xml,'ResultCode'),type=tag(xml,'ResultType'),tx=tag(xml,'TransactionID');
 const returnedOffer=reference(xml,'OfferingId'),returnedPhone=reference(xml,'RechargedMSISDN');
 if(code==='0'&&type==='0'&&tx&&/^[A-Za-z0-9_-]{1,100}$/.test(tx)&&(!returnedOffer||returnedOffer===String(c.offer_id))&&(!returnedPhone||returnedPhone.replace(/^252/,'')===String(c.receiver_phone).replace(/^252/,'')))return {outcome:'delivered',message:'Amtel API delivery confirmed',transaction_id:tx};
 // An undocumented carrier result never licenses a second charge.
 return {outcome:'verification_required',message:'Amtel result needs verification'+(code&&/^\d{1,10}$/.test(code)?' (code '+code+')':''),transaction_id:null};
}
Deno.serve(async(req)=>{
 if(req.method!=='POST')return json({error:'method_not_allowed'},405);
 const admin=createClient(Deno.env.get('SUPABASE_URL')!,Deno.env.get('SUPABASE_SERVICE_ROLE_KEY')!,{auth:{persistSession:false,autoRefreshToken:false}});
 const supplied=req.headers.get('x-amtel-dispatch-secret');
 if(!supplied)return json({error:'unauthorized'},401);
 const expected=await admin.rpc('amtel_dispatch_secret');
 if(expected.error||typeof expected.data!=='string'||expected.data!==supplied)return json({error:'unauthorized'},401);
 let id='';
 try{id=String((await req.json()).queue_id??'');}catch{return json({error:'invalid_request'},400);}
 if(!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(id))return json({error:'invalid_queue'},400);
 const claim=await admin.rpc('amtel_claim_delivery',{p_queue_id:id});
 if(claim.error)return json({error:'claim_failed'},503);
 if(!claim.data)return json({accepted:false,reason:'not_claimable'},202);
 const c=claim.data;
 let result:{outcome:string;message:string;transaction_id:string|null};
 try{
  if(!/^25271\d{7}$/.test(c.receiver_phone)||!Number.isInteger(c.offer_id)||!Number.isFinite(Number(c.amount))||Number(c.amount)<=0)throw new Error('invalid_claim');
  result=await buy(c);
 }catch{result={outcome:'verification_required',message:'Amtel outcome unknown; verify carrier before resending',transaction_id:null};}
 const finished=await admin.rpc('amtel_finish_delivery',{p_queue_id:id,p_outcome:result.outcome,p_transaction_id:result.transaction_id,p_message:result.message});
 if(finished.error)return json({error:'finish_failed; do not retry carrier'},503);
 return json({success:result.outcome==='delivered',outcome:result.outcome});
});
