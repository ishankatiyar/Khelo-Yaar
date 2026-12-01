import { Suspense } from "react";
import { BattleRoom } from "../../components/battle-room";

async function RoomContent({ params }: { params: Promise<{ roomCode: string }> }) {
  const { roomCode } = await params;
  return <BattleRoom code={roomCode.toUpperCase()}/>;
}
export default function RoomPage({ params }: { params: Promise<{ roomCode: string }> }) {
  return <Suspense fallback={<main className="bb-main bb-loading">Opening your bhakti circle…</main>}><RoomContent params={params}/></Suspense>;
}
