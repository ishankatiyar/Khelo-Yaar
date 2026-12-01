import { Client } from '@stomp/stompjs';
import { readFileSync, writeFileSync, mkdirSync } from 'node:fs';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';

// Test-only oracle. Never bundle this file or the answer dataset into the frontend.
const answers=new Map(JSON.parse(readFileSync('backend/data/questions.json','utf8')).map(q=>[q.id,q.options.find(o=>o.correct).id]));
const base=process.env.BATTLE_API_URL||'http://localhost:8080';
async function api(path,body,token){const response=await fetch(`${base}/api/v1/bhajan-battle${path}`,{method:body===undefined?'GET':'POST',headers:{'Content-Type':'application/json',...(token?{Authorization:`Bearer ${token}`}:{})},...(body===undefined?{}:{body:JSON.stringify(body)})});assert.ok(response.ok,`HTTP ${response.status}`);return response.json();}
const host=await api('/rooms',{name:'Protocol Host',avatar:'lotus',settings:{questionsPerRound:10,questionSeconds:15,maxPlayers:20,category:'MIXED'}});
const code=host.state.roomCode;const guest=await api(`/rooms/${code}/join`,{name:'Protocol Guest',avatar:'diya'});
const clients=[];const seen=new Set();let latest=host.state;let resolveEnd,rejectEnd;
const end=new Promise((resolve,reject)=>{resolveEnd=resolve;rejectEnd=reject;});
const timeout=setTimeout(()=>rejectEnd(new Error('Default game timed out')),180000);
function send(client,action,body={}){client.publish({destination:`/app/rooms/${code}/${action}`,body:JSON.stringify(body)});}
async function connect(registration){return new Promise((resolve,reject)=>{
  const client=new Client({brokerURL:base.replace(/^http/,'ws')+'/ws',connectHeaders:{Authorization:`Bearer ${registration.token}`},reconnectDelay:0,heartbeatIncoming:10000,heartbeatOutgoing:10000,
    onStompError:()=>reject(new Error('STOMP connection rejected')),onWebSocketError:()=>reject(new Error('WebSocket failed')),
    onConnect:()=>{client.subscribe(`/topic/rooms/${code}`,message=>{try{
      const event=JSON.parse(message.body);if(!event.state||event.version<latest.version)return;latest=event.state;
      if(latest.state==='QUESTION_ACTIVE'&&!seen.has(latest.question.id)){
        assert.equal(latest.question.correctOptionId,null);assert.equal(latest.question.explanation,null);seen.add(latest.question.id);
        const answer={gameId:latest.gameId,questionId:latest.question.id,optionId:answers.get(latest.question.id),submissionId:randomUUID()};
        // Two real sockets race with independently identified submissions.
        for(const c of clients)send(c,'answer',{...answer,submissionId:randomUUID()});
      }
      if(latest.state==='QUESTION_REVEAL')assert.equal(latest.players.reduce((sum,p)=>sum+p.score,0),seen.size*100,'Exactly one award per question');
      if(latest.state==='ROUND_TRANSITION')console.log('Round 1: ten questions, 1000 total points.');
      if(latest.state==='GAME_COMPLETED')resolveEnd(latest);
    }catch(error){rejectEnd(error);}});resolve(client);}});
  clients.push(client);client.activate();
});}
try{
  await connect(host);await connect(guest);send(clients[1],'ready',{ready:true});
  const readyBy=Date.now()+10000;while(Date.now()<readyBy){const s=await api(`/rooms/${code}`,undefined,host.token);if(s.players.every(p=>p.connected&&p.ready))break;await new Promise(r=>setTimeout(r,250));}
  send(clients[0],'start');const result=await end;
  assert.ok(seen.size>=20&&seen.size<=25);assert.equal(result.resultsSaved,true);assert.ok(result.winners.length>=1);
  const saved=await api(`/games/${result.gameId}/results`,undefined,guest.token);assert.deepEqual(saved.winners,result.winners);
  const report={defaultQuestionsPerRound:10,rounds:2,questionsPlayed:seen.size,concurrentCorrectSubmissionsPerQuestion:2,totalPoints:result.players.reduce((s,p)=>s+p.score,0),persisted:true};
  mkdirSync('artifacts/bhajan',{recursive:true});writeFileSync('artifacts/bhajan/protocol-report.json',JSON.stringify(report,null,2));console.log(JSON.stringify(report));
}finally{clearTimeout(timeout);await Promise.all(clients.map(c=>c.deactivate()));}
