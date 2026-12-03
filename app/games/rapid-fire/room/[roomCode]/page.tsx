import { Suspense } from "react";
import { RapidFireRoom } from "../../components/rapid-fire-room";
async function Room({params}:{params:Promise<{roomCode:string}>}){const {roomCode}=await params;return <RapidFireRoom code={roomCode.toUpperCase()}/>;}
export default function Page({params}:{params:Promise<{roomCode:string}>}){return <Suspense fallback={<main className="rf-main rf-loading">Finding your gang…</main>}><Room params={params}/></Suspense>;}
