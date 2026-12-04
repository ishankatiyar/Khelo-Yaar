import { Suspense } from "react";
import { GameRoom } from "../../components/game-room";
async function Room({ params }: { params: Promise<{ roomCode: string }> }) { const { roomCode } = await params; return <GameRoom key={roomCode} code={roomCode.toUpperCase()}/>; }
export default function Page({ params }: { params: Promise<{ roomCode: string }> }) { return <Suspense fallback={<main id="uttt-main" className="ut-main ut-loading">Setting up your boards…</main>}><Room params={params}/></Suspense>; }
