import {Client} from '@stomp/stompjs';
import {mkdirSync,writeFileSync} from 'node:fs';
import {randomUUID} from 'node:crypto';
import assert from 'node:assert/strict';
const base=process.env.BATTLE_API_URL||'http://localhost:8080';
async function api(path,body,token){const r=await fetch(`${base}/api/v1/maths-mayhem${path}`,{method:body===undefined?'GET':'POST',headers:{'Content-Type':'application/json',...(token?{Authorization:`Bearer ${token}`}:{})},...(body===undefined?{}:{body:JSON.stringify(body)})});assert.ok(r.ok,`HTTP ${r.status}`);return r.json();}
const host=await api('/rooms',{name:'Race Host',avatar:'sun',settings:{difficulty:'MIXED',categories:['ADDITION'],questionsPerRound:10,questionSeconds:15,maxPlayers:20}}),code=host.state.roomCode;
const guest=await api(`/rooms/${code}/join`,{name:'Race Guest',avatar:'diya'}),clients=[],seen=new Set(),texts=new Set(),rejections=new Set();let latest=host.state,resolveEnd,rejectEnd;
const done=new Promise((resolve,reject)=>{resolveEnd=resolve;rejectEnd=reject;}),timeout=setTimeout(()=>rejectEnd(new Error('Default maths match timed out')),180000);
function send(client,action,body={}){client.publish({destination:`/app/rooms/${code}/${action}`,body:JSON.stringify(body)});}
async function connect(reg){return new Promise((resolve,reject)=>{const client=new Client({brokerURL:base.replace(/^http/,'ws')+'/ws',connectHeaders:{Authorization:`Bearer ${reg.token}`},reconnectDelay:0,heartbeatIncoming:10000,heartbeatOutgoing:10000,onStompError:()=>reject(new Error('STOMP error')),onWebSocketError:()=>reject(new Error('WebSocket failed')),onConnect:()=>{
  client.subscribe('/user/queue/game-events',m=>{const e=JSON.parse(m.body);if(e.type==='ANSWER_REJECTED')rejections.add(e.data.code);});
  client.subscribe(`/topic/rooms/${code}`,m=>{try{const event=JSON.parse(m.body);if(!event.state||event.version<latest.version)return;latest=event.state;
    if(latest.state==='QUESTION_ACTIVE'&&!seen.has(latest.question.id)){
      const q=latest.question;for(const secret of ['correctOptionId','explanation','exactAnswer','seed','operands'])assert.equal(Object.hasOwn(q,secret),false);
      assert.equal(q.category,'ADDITION');assert.equal(texts.has(q.text),false);texts.add(q.text);seen.add(q.id);
      const correct=q.text.split(' + ').map(BigInt).reduce((a,b)=>a+b,0n).toString();const option=q.options.find(o=>o.text===correct);assert.ok(option);
      const answer={gameId:latest.gameId,questionId:q.id,optionId:option.id,submissionId:randomUUID()};
      void (async()=>{
        if(seen.size===1){
          for(const [kind,invalid] of [['STALE_GAME',{...answer,gameId:randomUUID(),submissionId:randomUUID()}],['INVALID_OPTION',{...answer,optionId:randomUUID(),submissionId:randomUUID()}]]){
            send(clients[0],'answer',invalid);const until=Date.now()+4000;while(!rejections.has(kind)&&Date.now()<until)await new Promise(r=>setTimeout(r,30));assert.ok(rejections.has(kind),`Missing ${kind}: ${[...rejections]}`);
          }
        }
      send(clients[0],'answer',answer);send(clients[1],'answer',{...answer,submissionId:randomUUID()});send(clients[0],'answer',answer);
      })().catch(rejectEnd);
    }
    if(latest.state==='QUESTION_REVEAL')assert.equal(latest.players.reduce((sum,p)=>sum+p.score,0),seen.size*100,'Only one award per question');
    if(latest.state==='GAME_COMPLETED')resolveEnd(latest);
  }catch(e){rejectEnd(e);}});resolve(client);}});clients.push(client);client.activate();});}
try{
  await connect(host);await connect(guest);send(clients[1],'ready',{ready:true});
  const until=Date.now()+10000;while(Date.now()<until){const s=await api(`/rooms/${code}`,undefined,host.token);if(s.players.every(p=>p.connected&&p.ready))break;await new Promise(r=>setTimeout(r,250));}
  send(clients[0],'start');const result=await done;assert.ok(seen.size>=20&&seen.size<=25);assert.equal(result.resultsSaved,true);assert.ok(rejections.has('STALE_GAME'));assert.ok(rejections.has('INVALID_OPTION'));
  assert.deepEqual((await api(`/games/${result.gameId}/results`,undefined,guest.token)).winners,result.winners);
  const crossed=await fetch(`${base}/api/v1/bhajan-battle/rooms/${code}`,{headers:{Authorization:`Bearer ${host.token}`}});assert.equal(crossed.status,404);
  // A valid player token still cannot subscribe to another room.
  await new Promise((resolve,reject)=>{const timer=setTimeout(()=>reject(new Error('Unauthorized subscription was not rejected')),6000);const intruder=new Client({brokerURL:base.replace(/^http/,'ws')+'/ws',connectHeaders:{Authorization:`Bearer ${host.token}`},reconnectDelay:0,onConnect:()=>intruder.subscribe('/topic/rooms/ZZZZZZ',()=>reject(new Error('Cross-room message delivered'))),onStompError:()=>{clearTimeout(timer);void intruder.deactivate();resolve();}});clients.push(intruder);intruder.activate();});
  const report={defaultQuestionsPerRound:10,rounds:2,questionsPlayed:seen.size,concurrentCorrectSubmissions:2,duplicateSubmission:true,invalidOptionRejected:true,staleMatchRejected:true,crossRoomSubscriptionRejected:true,crossGameRESTRejected:true,totalPoints:result.players.reduce((s,p)=>s+p.score,0),persisted:true};mkdirSync('artifacts/maths',{recursive:true});writeFileSync('artifacts/maths/protocol-report.json',JSON.stringify(report,null,2));console.log(JSON.stringify(report));
}finally{clearTimeout(timeout);await Promise.all(clients.map(c=>c.deactivate()));}
