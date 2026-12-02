import { createClient } from "https://esm.sh/@supabase/supabase-js@2.57.4";
import { authorized,json } from "../iftin-bank-gateway/auth.ts";
import { forwardStandalone } from "../iftin-bank-gateway/forward.ts";
import { normalizeTransaction } from "../iftin-bank-gateway/contract.mjs";
Deno.serve(async(req)=>{
  if(req.method!=="POST")return json({message:"Method not allowed",status:false},405);
  if(!await authorized(req))return json({message:"Unauthorized",status:false},401);
  let tx;
  try{
    const raw=await req.text();
    if(raw.length>65536)return json({message:"Payload too large",status:false},413);
    tx=normalizeTransaction(JSON.parse(raw));
  }catch(e){return json({message:e instanceof Error?e.message:"Invalid transaction",status:false},400);}
  try{
    const db=createClient(Deno.env.get("SUPABASE_URL")!,Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,{auth:{persistSession:false}});
    const {data,error}=await db.rpc("iftin_bank_ingest",{p_account:tx.AccNo,p_tran:tx.TranNo,p_payload:tx});
    if(error)return json({message:"Server error",status:false},500);
    if(data?.state==="conflict")return json({message:"Conflicting transaction",status:false},409);
    if(data?.state==="unmapped")return json({message:"Account not configured",status:false},422);
    if(data?.state==="ignored"||data?.state==="delivered")return json({message:"Success",status:true});
    // Explicit cutover switch. The existing app APIs remain untouched.
    if(Deno.env.get("IFTIN_GATEWAY_DELIVERY_ENABLED")!=="true")return json({message:"Delivery pending",status:false},503);
    const {data:claim,error:claimError}=await db.rpc("iftin_bank_claim",{p_account:tx.AccNo,p_tran:tx.TranNo});
    if(claimError)return json({message:"Server error",status:false},500);
    if(claim?.state==="delivered")return json({message:"Success",status:true});
    if(!claim?.id||!claim?.attempt_id||claim.state!=="processing")return json({message:"Delivery pending or requires review",status:false},503);
    if(claim.tenant_id&&!claim.standalone_key){
      // Record receipt with tenant isolation, but do not activate packages until
      // the separate tenant-scoped matching workflow has been verified.
      const {data:state,error:deliveryError}=await db.rpc("iftin_bank_deliver_tenant",{p_id:claim.id,p_attempt:claim.attempt_id});
      if(!deliveryError&&state==="delivered")return json({message:"Success",status:true});
      if(deliveryError)await db.rpc("iftin_bank_finish",{p_id:claim.id,p_attempt:claim.attempt_id,p_state:"review",p_note:"Tenant receipt requires reconciliation"});
      return json({message:"Delivery requires review",status:false},503);
    }
    const result=await forwardStandalone(claim.standalone_key,claim.payload);
    const {data:finished,error:finishError}=await db.rpc("iftin_bank_finish",{p_id:claim.id,p_attempt:claim.attempt_id,p_state:result.state,p_note:result.note});
    if(!finishError&&finished===true&&result.state==="delivered")return json({message:"Success",status:true});
    return json({message:"Delivery pending or requires review",status:false},503);
  }catch{return json({message:"Server error",status:false},500);}
});
