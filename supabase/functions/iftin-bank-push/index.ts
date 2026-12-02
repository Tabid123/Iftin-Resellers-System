import { createClient } from "https://esm.sh/@supabase/supabase-js@2.57.4";
import { authorized,json } from "../iftin-bank-gateway/auth.ts";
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
    // Do not acknowledge credits as successful before a delivery worker is verified.
    return json({message:"Delivery pending",status:false},503);
  }catch{return json({message:"Server error",status:false},500);}
});
