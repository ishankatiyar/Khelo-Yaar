import Link from "next/link";
import { ArrowLeft, Radio } from "lucide-react";
import { Joystick } from "../../../components/pixel-art";

export function GameShell({ children }: { children: React.ReactNode }) {
  return <div className="bb-app"><header className="bb-header"><Link className="brand" href="/"><Joystick/><span>KHELO<span className="brand-yellow">YAAR</span></span></Link><Link className="bb-back" href="/"><ArrowLeft size={15}/> Back to the arcade</Link><span className="bb-live"><Radio size={14}/> REAL-TIME MULTIPLAYER</span></header>{children}<footer className="bb-footer"><span>BHAJAN BATTLE <b>✦</b> BHAKTI MEETS GAME NIGHT</span><Link href="/games/bhajan-battle/sources">Texts & attributions</Link><span>Play with respect. Win with joy.</span></footer></div>;
}
