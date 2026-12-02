import { constantEqual, issue, json } from "../iftin-bank-gateway/auth.ts";
Deno.serve(async(req)=>{
  if(req.method!=="POST")return json({token:"Method not allowed",status:false},405);
  const username=Deno.env.get("IFTIN_GATEWAY_USERNAME");
  const password=Deno.env.get("IFTIN_GATEWAY_PASSWORD");
  if(!username||!password||password.length<24)return json({token:"Service unavailable",status:false},503);
  try {
    const body=await req.json();
    if(typeof body?.username!=="string"||typeof body?.password!=="string"||body.username.length>256||body.password.length>512)return json({token:"un authorized",status:false},401);
    const [u,p]=await Promise.all([constantEqual(body.username,username),constantEqual(body.password,password)]);
    if(!u||!p)return json({token:"un authorized",status:false},401);
    return json({token:await issue(username),status:true});
  }catch{return json({token:"un authorized",status:false},401);}
});
