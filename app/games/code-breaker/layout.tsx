import Link from "next/link";
import {ArrowLeft,ShieldCheck} from "lucide-react";
import {Joystick} from "../../components/pixel-art";
import "./code-breaker.css";
export default function Layout({children}:{children:React.ReactNode}){return <div className="cb-app"><a className="skip-link" href="#code-main">Skip to game</a><header className="cb-header"><Link href="/" className="brand"><Joystick/><span>KHELO<span className="brand-yellow">YAAR</span></span></Link><span><ShieldCheck size={14}/> TWO MINDS. TWO VAULTS.</span><Link href="/#games"><ArrowLeft size={14}/> Back to the arcade</Link></header>{children}<footer className="cb-footer"><span>CODE BREAKER <b>✦</b> LOGIC IS YOUR SUPERPOWER.</span><Link href="/#games">More games ↗</Link></footer></div>;}
