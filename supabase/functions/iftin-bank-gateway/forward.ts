// Fixed destination allowlist; credentials never come from bank payload.
const endpoints = {
  najax: "https://powpgjyjpitjdsgofasn.supabase.co/functions/v1/iftin-direct-bank-receipt",
  awdheegle: "https://xpqvfcmalgvrpoqwbqtv.supabase.co/functions/v1/iftin-direct-bank-receipt",
} as const;
export async function forwardStandalone(destination: string, payload: unknown): Promise<{state:"delivered"|"failed"|"review";note:string}> {
  if(destination!=="najax"&&destination!=="awdheegle")return {state:"review",note:"Unknown standalone application"};
  const secret=Deno.env.get(destination==="najax"?"IFTIN_NAJAX_DIRECT_SECRET":"IFTIN_AWDHEEGLE_DIRECT_SECRET");
  if(!secret||secret.length<32)return {state:"failed",note:"Direct gateway secret not configured"};
  try{
    const res=await fetch(endpoints[destination],{method:"POST",redirect:"error",headers:{"Content-Type":"application/json","Authorization":"Bearer "+secret},body:JSON.stringify(payload),signal:AbortSignal.timeout(25000)});
    const r=await res.json();
    if(res.ok&&r?.status===true&&["ignored","unmatched","staged","queued","review"].includes(r.receipt_state)){
      return {state:"delivered",note:"Receipt accepted; destination state: "+r.receipt_state+"; not a carrier delivery confirmation"};
    }
    return {state:"review",note:"Destination receipt not confirmed (HTTP "+res.status+")"};
  }catch{return {state:"review",note:"Destination receipt uncertain; reconcile before retry"};}
}
