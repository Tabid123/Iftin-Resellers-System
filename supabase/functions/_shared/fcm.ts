const PROJECT = "iftin-resellers-system";
const TOKEN_URL = "https://oauth2.googleapis.com/token";
const enc = new TextEncoder();
function b64url(bytes: Uint8Array) {
  return btoa(String.fromCharCode(...bytes)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}
const encode = (v: unknown) => b64url(enc.encode(JSON.stringify(v)));
export class FcmError extends Error {
  constructor(public stage: string, public status: number) { super(stage); }
}
let cached: { token: string; expires: number } | undefined;
async function accessToken(): Promise<string> {
  if (cached && cached.expires > Date.now() + 60000) return cached.token;
  let c: { project_id: string; client_email: string; private_key: string };
  try { c = JSON.parse(Deno.env.get("FCM_SERVICE_ACCOUNT_JSON") || ""); } catch { throw new FcmError("secret_missing_or_invalid", 503); }
  if (c.project_id !== PROJECT || !c.client_email || !c.private_key?.includes("BEGIN PRIVATE KEY")) throw new FcmError("credential_project_or_fields_invalid", 503);
  const now = Math.floor(Date.now() / 1000);
  const input = encode({ alg: "RS256", typ: "JWT" }) + "." + encode({
    iss: c.client_email, scope: "https://www.googleapis.com/auth/firebase.messaging",
    aud: TOKEN_URL, iat: now, exp: now + 3600,
  });
  const pem = c.private_key.replace(/-----BEGIN PRIVATE KEY-----|-----END PRIVATE KEY-----|\s/g, "");
  const key = await crypto.subtle.importKey("pkcs8", Uint8Array.from(atob(pem), x => x.charCodeAt(0)), {name: "RSASSA-PKCS1-v1_5", hash: "SHA-256"}, false, ["sign"]);
  const signature = await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, enc.encode(input));
  const res = await fetch(TOKEN_URL, { method: "POST", headers: {"Content-Type":"application/x-www-form-urlencoded"},
    body: new URLSearchParams({grant_type:"urn:ietf:params:oauth:grant-type:jwt-bearer", assertion:input+"."+b64url(new Uint8Array(signature))}), signal: AbortSignal.timeout(12000) });
  if (!res.ok) throw new FcmError("oauth_rejected", res.status);
  const data = await res.json();
  if (typeof data.access_token !== "string") throw new FcmError("oauth_invalid_response", 502);
  cached = { token: data.access_token, expires: Date.now() + Math.min(Number(data.expires_in) || 300,3600)*1000 };
  return cached.token;
}
export async function sendFcm(message: Record<string, unknown>, validateOnly: boolean) {
  const token = await accessToken();
  const res = await fetch("https://fcm.googleapis.com/v1/projects/"+PROJECT+"/messages:send", {
    method:"POST", headers:{Authorization:"Bearer "+token, "Content-Type":"application/json"},
    body:JSON.stringify({validate_only:validateOnly,message}), signal:AbortSignal.timeout(12000)
  });
  if (!res.ok) throw new FcmError("fcm_rejected",res.status);
  const data = await res.json();
  if (typeof data.name !== "string" || !data.name.startsWith("projects/")) throw new FcmError("fcm_invalid_response",502);
  return { accepted:true, validate_only:validateOnly };
}
