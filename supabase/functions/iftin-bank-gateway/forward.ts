// Only fixed, reviewed destinations. No URL or credentials from incoming payload.
const endpoints = {
  najax: "https://iftinbanks.site/functions/v1",
  awdheegle: "https://awdheegle.iftinbanks.site/functions/v1",
} as const;
export async function forwardStandalone(destination: string, payload: unknown): Promise<{state:"delivered"|"failed"|"review";note:string}> {
  if (destination!=="najax" && destination!=="awdheegle") return {state:"review",note:"Unknown standalone application"};
  const prefix=destination==="najax"?"IFTIN_NAJAX":"IFTIN_AWDHEEGLE";
  const username=Deno.env.get(prefix+"_USERNAME"),password=Deno.env.get(prefix+"_PASSWORD");
  if(!username||!password)return {state:"failed",note:"Destination credentials not configured"};
  const base=endpoints[destination];
  let token:string;
  try{
    const login=await fetch(base+"/bank-login",{method:"POST",redirect:"error",headers:{"Content-Type":"application/json"},body:JSON.stringify({username,password}),signal:AbortSignal.timeout(8000)});
    const result=await login.json();
    if(!login.ok||result?.status!==true||typeof result?.token!=="string"||!result.token)return {state:"failed",note:"Destination authentication rejected"};
    token=result.token;
  }catch{return {state:"failed",note:"Destination authentication unavailable"};}
  // A timeout after submission is ambiguous. Do not retry blindly or claim success.
  try{
    const res=await fetch(base+"/bank-push-transaction",{method:"POST",redirect:"error",headers:{"Content-Type":"application/json","Authorization":"Bearer "+token},body:JSON.stringify(payload),signal:AbortSignal.timeout(15000)});
    const result=await res.json();
    if(res.ok&&result?.status===true)return {state:"delivered",note:"Destination acknowledged receipt; package status separate"};
    return {state:"review",note:"Destination did not confirm receipt (HTTP "+res.status+")"};
  }catch{return {state:"review",note:"Destination receipt uncertain; reconcile before retry"};}
}
