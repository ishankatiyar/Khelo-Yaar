"use client";
import { useEffect,useState } from "react";
import { X } from "lucide-react";
export function RoomNotification(){const [message,setMessage]=useState("");useEffect(()=>{const receive=()=>{try{const value=JSON.parse(sessionStorage.getItem("khelo:room-notice")||"null");if(value&&(!value.path||value.path===window.location.pathname)){setMessage(value.message);sessionStorage.removeItem("khelo:room-notice");}}catch{}};receive();window.addEventListener("khelo-room-notice",receive);return()=>window.removeEventListener("khelo-room-notice",receive);},[]);if(!message)return null;return <aside className="room-notification" role="status"><span>{message}</span><button onClick={()=>setMessage("")} aria-label="Dismiss notification"><X size={18}/></button></aside>;}
