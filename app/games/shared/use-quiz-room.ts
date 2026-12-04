"use client";
import { roomRemoval } from "./room-removal";
import { setReportContext } from "./report-context";
import { Client } from "@stomp/stompjs";
import { useCallback, useEffect, useRef, useState } from "react";
import { ApiError, socketUrl, request, loadGuest } from "../bhajan-battle/lib/api";
import type { GameView, Guest, GameEvent } from "../bhajan-battle/lib/types";
import { moveId } from "../dots-and-boxes/lib/api";

export function useQuizRoom<T extends GameView>(code: string, game: string, namespace: string) {
  const [guest,setGuest]=useState<Guest|null>(null),[loaded,setLoaded]=useState(false),[state,setState]=useState<T|null>(null);
  const [connection,setConnection]=useState<"connecting"|"live"|"reconnecting"|"expired">("connecting"),[error,setError]=useState("");
  const [selection,setSelection]=useState<{question:string;option:string;pending:boolean}|null>(null),[offset,setOffset]=useState(0);
  const client=useRef<Client|null>(null),current=useRef<T|null>(null),pending=useRef<string|null>(null),resync=useRef<()=>Promise<void>>(async()=>{});
  const answerEpoch=useRef(0);
  useEffect(()=>{let active=true;const restore=()=>{if(active){setGuest(loadGuest(code,namespace));setLoaded(true);}};Promise.resolve().then(restore);window.addEventListener(`${namespace}-session`,restore);return()=>{active=false;window.removeEventListener(`${namespace}-session`,restore);};},[code,namespace]);
  useEffect(()=>{
    if(!guest)return;let active=true,refreshing=false;current.current=null;
    const removal=roomRemoval({code,game,namespace,dispose:()=>{active=false;client.current=null;current.current=null;pending.current=null;resync.current=async()=>{};setSelection(null);setState(null);setGuest(null);void stomp.deactivate();}});
    function accept(next:T,checkGap=true){
      if(!active||next.roomCode!==code||(current.current&&next.version<current.current.version))return;
      const gap=current.current&&next.version>current.current.version+1;
      if(current.current?.gameId!==next.gameId||current.current?.question?.id!==next.question?.id){pending.current=null;setSelection(null);}
      current.current=next;setState(next);if(gap&&checkGap)void refresh();
      setReportContext({gameType:game.toUpperCase().replace(/-/g,"_"),roomCode:code,matchId:next.gameId??null,questionId:next.question?.id??null,questionText:next.question?.text??null,players:next.players.filter(p=>!p.left).map(p=>({id:p.id,name:p.name})),selfId:guest?.playerId??null});
    }
    async function refresh(){
      if(refreshing||!guest)return;refreshing=true;
      try{const start=Date.now(),epoch=answerEpoch.current;const restored=await request<{state:T;selectedOptionId:string|null;submitted:boolean}>(`/rooms/${code}/reconnect`,"POST",undefined,guest.token,game);
        if(!active)return;setOffset(Date.parse(restored.state.serverTime)-(start+Date.now())/2);accept(restored.state,false);
        if(answerEpoch.current===epoch&&current.current?.question?.id===restored.state.question?.id){pending.current=restored.submitted?restored.state.question?.id||null:null;setSelection(restored.selectedOptionId&&restored.state.question?{question:restored.state.question.id,option:restored.selectedOptionId,pending:false}:null);}
      }catch(e){if(!active||removal.error(e))return;setError(e instanceof Error?e.message:"Could not restore the room.");if(e instanceof ApiError&&[400,401,403,404].includes(e.status)){setConnection("expired");void stomp.deactivate();}}finally{refreshing=false;}
    }
    const stomp=new Client({brokerURL:socketUrl(),connectHeaders:{Authorization:`Bearer ${guest.token}`},reconnectDelay:2000,heartbeatIncoming:10000,heartbeatOutgoing:10000,connectionTimeout:10000,discardWebsocketOnCommFailure:true,
      onConnect:async()=>{if(!active)return;const receive=(body:string)=>{if(!active)return;const event=JSON.parse(body) as GameEvent&{state?:T};if(removal.event(event))return;if(event.state)accept(event.state);
        if(event.type==="ANSWER_ACCEPTED"&&event.data?.questionId&&event.data.questionId===current.current?.question?.id&&event.data.optionId){answerEpoch.current++;pending.current=event.data.questionId;setSelection({question:event.data.questionId,option:event.data.optionId,pending:false});}
        if(event.type==="ANSWER_REJECTED"){setError(event.data?.message||"That answer could not be accepted.");void refresh();}
        if(event.type==="ROOM_EXPIRED"){setError("This room expired. Create a new room to play again.");setConnection("expired");void stomp.deactivate();}
      };stomp.subscribe(`/topic/rooms/${code}`,message=>receive(message.body));stomp.subscribe("/user/queue/game-events",message=>receive(message.body));setConnection("live");setError("");await refresh();},
      onWebSocketClose:()=>{if(active)setConnection(c=>c==="expired"?c:"reconnecting");},onStompError:async()=>{await refresh();if(active){setError("Your session could not reconnect. Return to the game page to join a new room.");setConnection("expired");void stomp.deactivate();}}
    });client.current=stomp;resync.current=refresh;stomp.activate();return()=>{active=false;client.current=null;setReportContext(null);void stomp.deactivate();};
  },[code,guest,game,namespace]);
  useEffect(()=>{if(!selection?.pending)return;const timer=setTimeout(()=>{setError("Checking your answer with the server…");void resync.current();},5000);return()=>clearTimeout(timer);},[selection]);
  const command=useCallback((action:string,payload:unknown={})=>{if(connection!=="live"||!client.current?.connected){setError("Wait for your connection to return.");return false;}setError("");client.current.publish({destination:`/app/rooms/${code}/${action}`,body:JSON.stringify(payload)});return true;},[code,connection]);
  const answer=useCallback((optionId:string)=>{const view=current.current;if(!view?.question||view.state!=="QUESTION_ACTIVE"||!view.gameId||pending.current===view.question.id)return;
    if(command("answer",{gameId:view.gameId,questionId:view.question.id,optionId,submissionId:moveId()})){answerEpoch.current++;pending.current=view.question.id;setSelection({question:view.question.id,option:optionId,pending:true});}
  },[command]);
  return {guest,loaded,state,connection,error,setError,offset,command,answer,selectedOptionId:state?.question?.id===selection?.question?selection?.option:null,pendingAnswer:selection?.pending||false};
}
