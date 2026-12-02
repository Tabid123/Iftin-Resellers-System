import { create, verify } from "https://deno.land/x/djwt@v3.0.2/mod.ts";
const encoder = new TextEncoder();
export function json(body: unknown, status=200) {
  return new Response(JSON.stringify(body),{status,headers:{"Content-Type":"application/json","Cache-Control":"no-store"}});
}
export async function constantEqual(a:string,b:string) {
  const [x,y]=await Promise.all([crypto.subtle.digest("SHA-256",encoder.encode(a)),crypto.subtle.digest("SHA-256",encoder.encode(b))]);
  const xx=new Uint8Array(x),yy=new Uint8Array(y);
  let diff=0; for(let i=0;i<xx.length;i++)diff|=xx[i]^yy[i]; return diff===0;
}
async function key() {
  const secret=Deno.env.get("IFTIN_GATEWAY_JWT_SECRET");
  if(!secret||encoder.encode(secret).length<32)throw new Error("Gateway not configured");
  return crypto.subtle.importKey("raw",encoder.encode(secret),{name:"HMAC",hash:"SHA-256"},false,["sign","verify"]);
}
export async function issue(username:string) {
  const now=Math.floor(Date.now()/1000);
  return create({alg:"HS256",typ:"JWT"},{iss:"iftin-bank-gateway",aud:"salaam-push",sub:username,iat:now,exp:now+86400,jti:crypto.randomUUID()},await key());
}
export async function authorized(req:Request) {
  const token=req.headers.get("Authorization")?.match(/^Bearer\s+(\S+)$/i)?.[1];
  const username=Deno.env.get("IFTIN_GATEWAY_USERNAME");
  if(!token||!username)return false;
  try {
    const p=await verify(token,await key());
    const now=Math.floor(Date.now()/1000);
    return p.iss==="iftin-bank-gateway"&&p.aud==="salaam-push"&&p.sub===username&&typeof p.exp==="number"&&p.exp>now&&typeof p.iat==="number"&&p.iat<=now&&p.exp-p.iat<=86400;
  } catch {return false;}
}
