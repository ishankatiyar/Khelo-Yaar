"use client";
import {useCallback,useEffect,useRef,useState} from "react";
import {Client} from "@stomp/stompjs";
import {ApiError,loadGuest,request,socketUrl} from "./api";
import type {Guest,View,Event} from "./types";
import {roomRemoval} from "../../shared/room-removal";
import {setReportContext} from "../../shared/report-context";
import {moveId} from "../../dots-and-boxes/lib/api";
export function useRoom(code:string){
  const [guest,setGuest]=useState<Guest|null>(null),[loaded,setLoaded]=useState(false),[state,setState]=useState<View|null>(null),[error,setError]=useState(""),[live,setLive]=useState(false),[pending,setPending]=useState(false),[offset,setOffset]=useState(0);
  const client=useRef<Client|null>(null),current=useRef<View|null>(null),inFlight=useRef<string|null>(null),refreshRef=useRef<()=>Promise<void>>(async()=>{});
  useEffect(()=>{const restore=()=>{setGuest(loadGuest(code));setLoaded(true);};Promise.resolve().then(restore);window.addEventListener("code-session",restore);return()=>window.removeEventListener("code-session",restore);},[code]);
  useEffect(()=>{if(!guest)return;let active=true,refreshing=false;current.current=null;
    const removal=roomRemoval({code,game:"code-breaker",namespace:"code",dispose:()=>{active=false;client.current=null;current.current=null;inFlight.current=null;setPending(false);setState(null);setGuest(null);setReportContext(null);void stomp.deactivate();}});
    function accept(next:View){if(!active||next.roomCode!==code||(current.current&&next.version<current.current.version))return;const gap=current.current&&next.version>current.current.version+1;current.current=next;setState(next);inFlight.current=null;setPending(false);setReportContext({gameType:"CODE_BREAKER",roomCode:code,matchId:next.gameId,questionId:null,questionText:null,players:next.players,selfId:guest!.playerId});if(gap)void refresh();}
    async function refresh(){if(!active||refreshing)return;refreshing=true;try{const started=Date.now(),next=await request<View>(`/rooms/${code}`,"GET",undefined,guest!.token);if(active){setOffset(Date.parse(next.serverTime)-(started+Date.now())/2);accept(next);}}catch(e){if(!active||removal.error(e))return;setError(e instanceof Error?e.message:"Could not restore the room.");if(e instanceof ApiError&&[400,401,403,404].includes(e.status)){setLive(false);void stomp.deactivate();}}finally{refreshing=false;}}
    function receive(body:string,privateMessage:boolean){if(!active)return;const e=JSON.parse(body) as Event;if(removal.event(e))return;if(e.type==="ROOM_EXPIRED"){setError("This room expired. Return to the arcade to create a new room.");setLive(false);void stomp.deactivate();return;}
      // Public states intentionally omit private history/codes. Never replace a private state with one.
      if(e.state&&(privateMessage||!e.state.gameId))accept(e.state);if(e.type==="GUESS_REJECTED"){inFlight.current=null;setPending(false);setError(e.data?.message||"That action could not be accepted.");void refresh();}
    }
    const stomp=new Client({brokerURL:socketUrl(),connectHeaders:{Authorization:`Bearer ${guest.token}`},reconnectDelay:2000,heartbeatIncoming:10000,heartbeatOutgoing:10000,connectionTimeout:10000,
      onConnect:()=>{if(!active)return;stomp.subscribe(`/topic/rooms/${code}`,m=>receive(m.body,false));stomp.subscribe("/user/queue/game-events",m=>receive(m.body,true));setLive(true);setError("");void refresh();},
      onWebSocketClose:()=>{if(active){setLive(false);inFlight.current=null;setPending(false);}},onStompError:async()=>{await refresh();if(active){setLive(false);setError("Your connection could not be restored. Return to the game page.");void stomp.deactivate();}}});
    client.current=stomp;refreshRef.current=refresh;stomp.activate();return()=>{active=false;client.current=null;setReportContext(null);void stomp.deactivate();};
  },[code,guest]);
  useEffect(()=>{if(!pending)return;const timer=setTimeout(()=>{setError("Checking your submission with the server…");void refreshRef.current();},4500);return()=>clearTimeout(timer);},[pending]);
  const command=useCallback((action:string,payload:unknown={})=>{if(!client.current?.connected){setError("Wait for your connection to return.");return false;}setError("");client.current.publish({destination:`/app/rooms/${code}/${action}`,body:JSON.stringify(payload)});return true;},[code]);
  function submit(value:string,secret:boolean){const s=current.current;if(!s||inFlight.current)return;const id=moveId();inFlight.current=id;setPending(true);if(!command(`code-breaker/${secret?"secret":"guess"}`,{code:value,gameId:s.gameId,turnId:s.turnId,submissionId:id,expectedVersion:s.version})){inFlight.current=null;setPending(false);}}
  return {guest,loaded,state,error,setError,live,pending,offset,command,submit};
}
