import Link from "next/link";
import { ArrowLeft } from "lucide-react";
import { Joystick } from "../../components/pixel-art";
import "./dots.css";

export default function Layout({ children }: { children: React.ReactNode }) {
  return <div className="db-app"><a className="skip-link" href="#dots-main">Skip to game</a><header className="db-header"><Link className="brand" href="/" aria-label="Khelo Yaar home"><Joystick/><span>KHELO<span className="brand-yellow">YAAR</span></span></Link><Link className="db-back" href="/#games"><ArrowLeft size={14}/> BACK TO THE ARCADE</Link><span className="db-header-tag"><i/> TWO PLAYERS. ONE CLASSIC.</span></header>{children}<footer className="db-footer"><span>DOTS & BOXES <b>✦</b> A LITTLE OLD-SCHOOL RIVALRY.</span><span>Made for your favourite opponent.</span><Link href="/#games">More games <span aria-hidden="true">↗</span></Link></footer></div>;
}
