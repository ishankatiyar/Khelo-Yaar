import assert from 'node:assert/strict';
import {randomUUID} from 'node:crypto';
import {writeFileSync,mkdirSync} from 'node:fs';
import {Client} from '@stomp/stompjs';
const base=process.env.BATTLE_API_URL||'http://localhost:8080',clients=[],violations=[];
let publicEvents=0,privateEvents=0;
const sleep=ms=>new Promise(r=>setTimeout(r,ms));
async function http(path,body,token,identity,method=body===undefined?'GET':'POST'){
  const r=await fetch(base+path,{method,headers:{'Content-Type':'application/json',...(token?{Authorization:`Bearer ${token}`} :{}),...(identity?{'X-Guest-Token':identity}:{})},...(body===undefined?{}:{body:JSON.stringify(body)})});
  assert.ok(r.ok,`${method} ${path}: ${r.status}`);return r.status===204?null:r.json();
}
const api=(path,...args)=>http('/api/v1/code-breaker'+path,...args);
async function identity(){return (await http('/api/v1/guest-sessions',{})).token;}
async function wait(fn,label){const until=Date.now()+12000;while(Date.now()<until){const value=await fn();if(value)return value;await sleep(400);}throw Error(`Timed out: ${label}`);}
const state=r=>api(`/rooms/${r.state.roomCode}`,undefined,r.token);
function send(r,action,body={}){r.client.publish({destination:`/app/rooms/${r.state.roomCode}/${action}`,body:JSON.stringify(body)});}
async function connect(r){r.events=[];return new Promise((resolve,reject)=>{const c=new Client({brokerURL:base.replace(/^http/,'ws')+'/ws',connectHeaders:{Authorization:`Bearer ${r.token}`},reconnectDelay:0,connectionTimeout:5000,onWebSocketClose:()=>reject(Error('Socket closed before connection')),onStompError:()=>reject(Error('STOMP rejected')),onConnect:()=>{
  c.subscribe(`/topic/rooms/${r.state.roomCode}`,message=>{try{const s=JSON.parse(message.body).state;if(!s)return;publicEvents++;assert.equal(s.ownCode,null);assert.deepEqual(s.history,[]);assert.deepEqual(s.revealedCodes,{});assert.deepEqual(s.finalHistories,{});}catch(e){violations.push(e.message);}});
  c.subscribe('/user/queue/game-events',message=>{try{const e=JSON.parse(message.body);r.events.push(e);const s=e.state;if(!s)return;privateEvents++;if(!['COMPLETED','CANCELLED'].includes(s.status)){assert.deepEqual(s.revealedCodes,{});assert.deepEqual(s.finalHistories,{});if(r.secret)assert.ok(s.ownCode===null||s.ownCode===r.secret);for(const g of s.history)assert.ok(r.guesses?.includes(g.code)||g.status==='TIMEOUT');}}catch(e){violations.push(e.message);}});r.client=c;resolve();}});clients.push(c);c.activate();});}
async function match(difficulty,selectionMode){console.log('Match',difficulty,selectionMode);const host=await api('/rooms',{name:'Protocol Host',avatar:'calculator',settings:{difficulty,selectionMode,turnSeconds:0,maxTurns:10}},undefined,await identity());const guest=await api(`/rooms/${host.state.roomCode}/join`,{name:'Protocol Guest',avatar:'cube'},undefined,await identity());await connect(host);await connect(guest);send(guest,'ready',{ready:true});await wait(async()=>{const s=await state(host);return s.players.every(p=>p.ready&&p.connected);},'ready');send(host,'start');await wait(async()=>{const s=await state(host);return s.gameId&&s;},'start');return [host,guest];}
async function submission(r,code){const s=await state(r);return {gameId:s.gameId,turnId:s.turnId,expectedVersion:s.version,submissionId:randomUUID(),code};}
async function reject(r,body,code){const start=r.events.length;send(r,'code-breaker/guess',body);await wait(()=>r.events.slice(start).some(e=>e.type==='GUESS_REJECTED'&&e.data.code===code),code);}
async function guess(r,code){r.guesses??=[];r.guesses.push(code);const body=await submission(r,code);send(r,'code-breaker/guess',body);await wait(()=>r.events.some(e=>e.type==='GUESS_ACCEPTED'&&e.data.submissionId===body.submissionId),'guess ack');return body;}
try{
  const [a,b]=await match('CLASSIC','MANUAL');a.secret='0123';b.secret='4567';
  send(a,'code-breaker/secret',await submission(a,a.secret));await wait(async()=>(await state(a)).ownCode===a.secret,'first secret');send(b,'code-breaker/secret',await submission(b,b.secret));
  console.log('Manual secrets locked');const initial=await wait(async()=>{const s=await state(a);return s.status==='IN_PROGRESS'&&s;},'countdown');const first=initial.starterId===a.playerId?a:b,second=first===a?b:a;
  await reject(second,await submission(second,'9876'),'NOT_YOUR_TURN');await reject(first,{...await submission(first,'9876'),gameId:randomUUID()},'STALE_GAME');await reject(first,{...await submission(first,'9876'),turnId:randomUUID()},'STALE_TURN');
  const accepted=await guess(first,'9876');send(first,'code-breaker/guess',accepted);await sleep(100);assert.equal((await state(first)).history.length,1);
  await guess(second,'9876');await reject(first,await submission(first,'9876'),'DUPLICATE_GUESS');await guess(first,second.secret);assert.equal((await state(first)).status,'FINAL_GUESS');await guess(second,'2345');let result=await state(first);assert.equal(result.winnerId,first.playerId);assert.equal(result.resultsSaved,true);
  console.log('Manual fairness and validation passed');const outsider=await api('/rooms',{name:'Outsider',avatar:'pi',settings:{difficulty:'EASY',selectionMode:'RANDOM',turnSeconds:0,maxTurns:10}},undefined,await identity());
  const denied=await fetch(`${base}/api/v1/code-breaker/games/${result.gameId}/results`,{headers:{Authorization:`Bearer ${outsider.token}`}});assert.equal(denied.status,403);
  await new Promise((resolve,reject)=>{const timer=setTimeout(()=>reject(Error('Cross-room subscription accepted')),6000);const c=new Client({brokerURL:base.replace(/^http/,'ws')+'/ws',connectHeaders:{Authorization:`Bearer ${a.token}`},reconnectDelay:0,onConnect:()=>c.subscribe(`/topic/rooms/${outsider.state.roomCode}`,()=>reject(Error('Cross-room data leaked'))),onStompError:()=>{clearTimeout(timer);void c.deactivate();resolve();}});clients.push(c);c.activate();});
  console.log('Access checks passed');for(const [difficulty,length] of [['EASY',3],['CLASSIC',4],['HARD',5],['EXPERT',6]]){
    const [x,y]=await match(difficulty,'RANDOM');const s=await wait(async()=>{const v=await state(x);return v.status==='IN_PROGRESS'&&v;},difficulty);x.secret=s.ownCode;y.secret=(await state(y)).ownCode;for(const r of [x,y]){assert.equal(r.secret.length,length);assert.equal(new Set(r.secret).size,length);assert.match(r.secret,/^[0-9]+$/);}
    const f=s.starterId===x.playerId?x:y,t=f===x?y:x;await guess(f,t.secret);await guess(t,f.secret);result=await state(x);assert.equal(result.completionReason,'BOTH_CRACKED');assert.equal(result.winnerId,null);assert.equal(Object.keys(result.revealedCodes).length,2);
  }
  await sleep(200);assert.deepEqual(violations,[]);const report={publicEvents,privateEvents,activeSecretsPrivate:true,publicResultsPrivate:true,crossRoomDenied:true,outsiderResultsDenied:true,idempotency:true,staleGameAndTurnRejected:true,duplicateGuessRejected:true,outOfTurnRejected:true,firstPlayerWinAfterFinalChance:true,randomDifficultyDraws:4};mkdirSync('artifacts/code-breaker',{recursive:true});writeFileSync('artifacts/code-breaker/protocol-report.json',JSON.stringify(report,null,2));console.log(JSON.stringify(report));
}finally{await Promise.all(clients.map(c=>c.deactivate({force:true})));}
