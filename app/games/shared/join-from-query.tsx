"use client";
import { useEffect,useRef } from "react";
import { useSearchParams } from "next/navigation";
export function JoinFromQuery({onCode}:{onCode:(code:string)=>void}){const params=useSearchParams();const handled=useRef(false);useEffect(()=>{if(handled.current)return;const code=params.get("code");if(code){handled.current=true;onCode(code.toUpperCase());}},[params,onCode]);return null;}
