"use client";
import { useEffect,useState } from "react";
export function useCountdown(deadline:string|null|undefined,offset:number){const [now,setNow]=useState(0);useEffect(()=>{const tick=()=>setNow(Date.now()+offset);tick();const timer=setInterval(tick,100);return()=>clearInterval(timer);},[offset]);return deadline&&now?Math.max(0,Math.ceil((Date.parse(deadline)-now)/1000)):0;}
