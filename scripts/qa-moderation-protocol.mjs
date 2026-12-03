import {Client} from '@stomp/stompjs';
import assert from 'node:assert/strict';
import {mkdirSync,writeFileSync} from 'node:fs';
const base=process.env.BATTLE_API_URL||'http://localhost:8080',clients=[],report=[];
const delay=ms=>new Promise(r=>setTimeout(r,ms));
async function api(path,method='GET',body,token,identity,status=200){const r=await fetch(`${base}/api/v1${path}`,{method,headers:{'Content-Type':'application/json',...(token?{Authorization:`Bearer ${token}`} :{}),...(identity?{'X-Guest-Token':identity}:{})},...(body?{body:JSON.stringify(body)}:{})});assert.equal(r.status,status,`${method} ${path}: ${await r.clone().text()}`);return r.status===204?null:r.json();}
async function until(check){const end=Date.now()+7000;while(Date.now()<end){if(await check())return;await delay(50);}throw Error('Timed out waiting for authoritative event');}
async function connect(reg){const events=[];const client=new Client({brokerURL:base.replace(/^http/,'ws')+'/ws',connectHeaders:{Authorization:`Bearer ${reg.token}`},reconnectDelay:0});clients.push(client);await new Promise((resolve,reject)=>{const timer=setTimeout(()=>reject(Error('Connect timeout')),6000);client.onStompError=f=>{clearTimeout(timer);reject(Error(f.headers.message));};client.onConnect=()=>{client.subscribe(`/topic/rooms/${reg.state.roomCode}`,m=>events.push(JSON.parse(m.body)));client.subscribe('/user/queue/game-events',m=>events.push(JSON.parse(m.body)));clearTimeout(timer);resolve();};client.activate();});return {client,events};}
try{for(const game of ['bhajan-battle','maths-mayhem','dots-and-boxes']){
  const prefix=`/${game}`,identities=await Promise.all([0,1,2].map(()=>api('/guest-sessions','POST',undefined,undefined,undefined,201)));
  const settings=game==='dots-and-boxes'?{rows:4,columns:4,turnSeconds:15}:game==='maths-mayhem'?{difficulty:'MIXED',categories:['ADDITION'],questionsPerRound:1,questionSeconds:15,maxPlayers:20}:{questionsPerRound:1,questionSeconds:15,maxPlayers:20,category:'MIXED'};
  const host=await api(`${prefix}/rooms`,'POST',{name:'Host',avatar:'sun',settings},undefined,identities[0].token,201),code=host.state.roomCode;
  const target=await api(`${prefix}/rooms/${code}/join`,'POST',{name:'Target',avatar:'diya'},undefined,identities[1].token,201);
  const remaining=game==='dots-and-boxes'?null:await api(`${prefix}/rooms/${code}/join`,'POST',{name:'Remaining',avatar:'lotus'},undefined,identities[2].token,201);
  const a=await connect(host),b=await connect(target),c=remaining?await connect(remaining):null;
  await delay(200);const endpoint=`/rooms/${code}/players/${target.playerId}`;
  await api(endpoint,'DELETE',undefined,undefined,undefined,401);
  await api(`/rooms/${code}/players/${host.playerId}`,'DELETE',undefined,host.token,undefined,400);
  await api(`/rooms/${code}/players/${host.playerId}`,'DELETE',undefined,target.token,undefined,403);
  await api(endpoint,'DELETE',undefined,host.token,undefined,204);
  await until(()=>b.events.some(e=>e.type==='REMOVED_FROM_ROOM'));
  await until(()=>a.events.some(e=>e.type==='PLAYER_KICKED')&&(!c||c.events.some(e=>e.type==='ROOM_UPDATED')));
  const removal=b.events.find(e=>e.type==='REMOVED_FROM_ROOM');assert.equal(removal.gameType,game.toUpperCase().replaceAll('-','_'));assert.ok(removal.roomId);assert.equal(removal.data.reason,'HOST_KICKED');
  await api(endpoint,'DELETE',undefined,host.token,undefined,404);
  await api(`${prefix}/rooms/${code}`,'GET',undefined,target.token,undefined,403);
  await api(`${prefix}/rooms/${code}/join`,'POST',{name:'Target Again',avatar:'sun'},undefined,identities[1].token,403);
  // Keep the malicious target's existing socket subscribed. Server must filter it.
  a.client.publish({destination:`/app/rooms/${code}/ready`,body:JSON.stringify({ready:false})});
  await delay(300);assert.equal(b.events.some(e=>e.state&&e.version>=removal.version),false,'Revoked subscriber received room data');
  const current=await api(`${prefix}/rooms/${code}`,'GET',undefined,host.token);assert.equal(current.players.length,remaining?2:1);assert.ok(!current.players.some(p=>p.id===target.playerId));
  await new Promise((resolve,reject)=>{const timer=setTimeout(()=>reject(Error('Revoked command accepted')),5000);b.client.onStompError=()=>{clearTimeout(timer);resolve();};b.client.publish({destination:`/app/rooms/${code}/ready`,body:JSON.stringify({ready:true})});});
  const other=await api(`${prefix}/rooms`,'POST',{name:'Other Host',avatar:'sun',settings},undefined,identities[2].token,201);
  await api(`${prefix}/rooms/${other.state.roomCode}/join`,'POST',{name:'Still Welcome',avatar:'diya'},undefined,identities[1].token,201);
  report.push({game,privateRemoval:true,revokedSubscriptions:true,revokedCommands:true,sameIdentityBanned:true,otherRoomAllowed:true,remainingPlayers:current.players.length});
  await Promise.all(clients.splice(0).map(client=>client.deactivate()));
}mkdirSync('artifacts/moderation',{recursive:true});writeFileSync('artifacts/moderation/protocol-report.json',JSON.stringify(report,null,2));console.log(JSON.stringify(report));}
finally{await Promise.all(clients.map(c=>c.deactivate()));}
