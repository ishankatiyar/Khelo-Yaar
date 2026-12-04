import Link from "next/link";
import { ArrowLeft } from "lucide-react";
import { Joystick } from "../../components/pixel-art";
import "./uttt.css";

export default function Layout({ children }: { children: React.ReactNode }) {
  return <div className="ut-app"><a className="skip-link" href="#uttt-main">Skip to game</a><header className="ut-header"><Link className="brand" href="/" aria-label="Khelo Yaar home"><Joystick/><span>KHELO<span className="brand-yellow">YAAR</span></span></Link><Link className="ut-back" href="/#games"><ArrowLeft size={14}/> BACK TO THE ARCADE</Link><span className="ut-header-tag"><i/> TWO PLAYERS. NINE BOARDS.</span></header>{children}<footer className="ut-footer"><span>ULTIMATE TIC-TAC-TOE <b>✦</b> NINE BOARDS. ONE WINNER.</span><span>Made for your favourite rival.</span><Link href="/#games">More games <span aria-hidden="true">↗</span></Link></footer></div>;
}
