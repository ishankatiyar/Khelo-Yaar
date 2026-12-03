"use client";
import { useId,useRef,useState } from "react";
import { LoaderCircle,UserMinus } from "lucide-react";
import { platformRequest } from "./platform-api";
import { notifyRoom } from "./room-removal";

export function KickPlayerButton({roomCode,token,viewerId,hostId,player,lobby}:{roomCode:string;token:string;viewerId:string;hostId:string|null;player:{id:string;name:string};lobby:boolean}){
  const dialog=useRef<HTMLDialogElement>(null),trigger=useRef<HTMLButtonElement>(null),inFlight=useRef(false);const [busy,setBusy]=useState(false),[error,setError]=useState("");const title=useId(),description=useId();
  if(!lobby||viewerId!==hostId||player.id===hostId)return null;
  function close(){if(inFlight.current)return;dialog.current?.close();trigger.current?.focus();}
  async function kick(){if(inFlight.current)return;inFlight.current=true;setBusy(true);setError("");try{await platformRequest(`/api/v1/rooms/${roomCode}/players/${player.id}`,"DELETE",undefined,token);dialog.current?.close();notifyRoom(`${player.name} has been removed from the room.`);}catch(e){setError(e instanceof Error?e.message:"Could not remove the player.");}finally{inFlight.current=false;setBusy(false);}}
  return <span className="room-player-actions"><button ref={trigger} type="button" className="room-kick-action" title="Kick player" aria-label={`Kick player ${player.name}`} onClick={()=>{setError("");dialog.current?.showModal();}}><UserMinus size={17}/></button><dialog className="room-kick-dialog" ref={dialog} aria-labelledby={title} aria-describedby={description} onCancel={e=>{if(busy)e.preventDefault();else trigger.current?.focus();}} onClick={e=>{if(e.target===e.currentTarget)close();}}><div className="room-kick-dialog-inner"><UserMinus size={28}/><h2 id={title}>Remove {player.name}?</h2><p id={description}>Are you sure you want to remove this player from the room?</p>{error&&<p className="room-kick-error" role="alert">{error}</p>}<div className="room-kick-actions"><button type="button" className="button outline" disabled={busy} onClick={close} autoFocus>Cancel</button><button type="button" className="button room-kick-confirm" disabled={busy} onClick={kick}>{busy?<><LoaderCircle size={16}/> Removing…</>:"Kick Player"}</button></div></div></dialog></span>;
}
