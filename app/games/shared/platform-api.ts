export function apiBase(){return process.env.NEXT_PUBLIC_BATTLE_API_URL||`${window.location.protocol}//${window.location.hostname}:8080`;}
export function socketUrl(){return process.env.NEXT_PUBLIC_BATTLE_WS_URL||apiBase().replace(/^http/,"ws")+"/ws";}
export class ApiError extends Error {constructor(public code:string,message:string,public status:number){super(message);}}
type Identity={token:string;id:string;expiresAt:string;server:string};
let issuing:Promise<Identity>|null=null;
function storedIdentity():Identity|null{try{const g=JSON.parse(localStorage.getItem("khelo:guest")||"null") as Identity|null;return g?.server===apiBase()&&Date.parse(g.expiresAt)>Date.now()?g:null;}catch{return null;}}
async function identity():Promise<Identity>{
  const stored=storedIdentity();if(stored)return stored;
  if(!issuing){const issue=async()=>{const existing=storedIdentity();if(existing)return existing;const r=await fetch(`${apiBase()}/api/v1/guest-sessions`,{method:"POST",signal:AbortSignal.timeout(12000)});if(!r.ok)throw new ApiError("GUEST_UNAVAILABLE","Could not create your guest identity. Try again shortly.",r.status);const g={...await r.json(),server:apiBase()} as Identity;localStorage.setItem("khelo:guest",JSON.stringify(g));return g;};issuing=Promise.resolve(navigator.locks?navigator.locks.request("khelo-yaar-guest",issue):issue()).finally(()=>{issuing=null;});}
  return issuing;
}
export async function platformRequest<T>(path:string,method="GET",body?:unknown,token?:string,guestIdentity=false,retry=true):Promise<T>{
  let response:Response;
  try{const guest=guestIdentity?await identity():null;response=await fetch(`${apiBase()}${path}`,{method,headers:{"Content-Type":"application/json",...(token?{Authorization:`Bearer ${token}`}:{}),...(guest?{"X-Guest-Token":guest.token}:{})},...(body===undefined?{}:{body:JSON.stringify(body)}),signal:AbortSignal.timeout(12000),cache:"no-store"});}
  catch(e){if(e instanceof ApiError)throw e;throw new ApiError("OFFLINE","The game server is unavailable. Check your connection and try again.",0);}
  if(!response.ok){const error=await response.json().catch(()=>({}));if(guestIdentity&&retry&&error.code==="GUEST_IDENTITY_EXPIRED"){localStorage.removeItem("khelo:guest");return platformRequest(path,method,body,token,true,false);}throw new ApiError(error.code||"REQUEST_FAILED",error.message||"Could not complete that request.",response.status);}
  return response.status===204?undefined as T:response.json();
}
