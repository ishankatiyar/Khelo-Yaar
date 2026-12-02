import { Suspense } from "react";
import { MathsRoom } from "../../components/maths-room";
async function Room({params}:{params:Promise<{roomCode:string}>}){const {roomCode}=await params;return <MathsRoom code={roomCode.toUpperCase()}/>;}
export default function Page({params}:{params:Promise<{roomCode:string}>}){return <Suspense fallback={<main className="mm-main mm-loading">Finding your brain gang…</main>}><Room params={params}/></Suspense>;}
