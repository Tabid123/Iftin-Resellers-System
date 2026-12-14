import { createClient } from "https://esm.sh/@supabase/supabase-js@2.49.4";
import { sendFcm, FcmError } from "../_shared/fcm.ts";
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const response = (body: unknown, status=200) => Response.json(body,{status,headers:{"Cache-Control":"no-store"}});
Deno.serve(async(req) => {
  if(req.method!=="POST") return response({error:"method"},405);
  const body=await req.json().catch(()=>null);
  const id=typeof body?.id==="string"?body.id:"";
  const nonce=typeof body?.nonce==="string"?body.nonce:"";
  if(!uuid.test(id)||!uuid.test(nonce)) return response({error:"invalid_job"},400);
  const db=createClient(Deno.env.get("SUPABASE_URL")!,Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,{auth:{persistSession:false,autoRefreshToken:false}});
  const {data,error}=await db.rpc("claim_native_fcm_job",{p_id:id,p_nonce:nonce});
  if(error) return response({error:"claim_failed"},503);
  const job=Array.isArray(data)?data[0]:null;
  if(!job) return response({accepted:false,reason:"no_claim"});
  let state="unknown"; let providerStatus:number|null=null;
  try {
    await sendFcm({
      token:job.device_token,
      notification:{title:"✅ Xirmadaadii waa lagu guuleystay!",body:"Xirmadaada si guul leh ayaa laguugu shubay. Waad ku mahadsan tahay."},
      data:{kind:"order_delivered",notification_id:id,tenant_id:job.tenant_id},
      android:{priority:"HIGH",ttl:"3600s",notification:{channel_id:"tenant_service_updates",icon:"ic_tenant_notification",tag:"delivery_"+id,visibility:"PRIVATE"}}
    },false);
    state="sent"; providerStatus=200;
  }catch(e){
    if(e instanceof FcmError){providerStatus=e.status;state="failed";}
    console.warn("Order FCM attempt not accepted",{state,status:providerStatus});
  }
  const result=await db.rpc("finish_native_fcm_job",{p_id:id,p_nonce:nonce,p_status:state,p_provider_status:providerStatus});
  if(result.error) return response({accepted:state==="sent",recorded:false},503);
  return response({accepted:state==="sent",state});
});