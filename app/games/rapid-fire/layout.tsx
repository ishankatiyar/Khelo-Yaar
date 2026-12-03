import Link from "next/link";
import { ArrowLeft } from "lucide-react";
import { Joystick } from "../../components/pixel-art";
import "./rapid-fire.css";
export default function Layout({children}:{children:React.ReactNode}){return <div className="rf-app"><a className="skip-link" href="#rapid-fire-main">Skip to game</a><header className="rf-header"><Link className="brand" href="/" aria-label="Khelo Yaar home"><Joystick/><span>KHELO<span className="brand-yellow">YAAR</span></span></Link><Link className="rf-back" href="/#games"><ArrowLeft size={14}/> BACK TO THE ARCADE</Link><span className="rf-header-tag">+ FAST FINGERS × FASTER FRIENDS</span></header>{children}<footer className="rf-footer"><span>RAPID FIRE <b>✦</b> FASTEST FINGER WINS.</span><span>One question. Every player. No time to think twice.</span><Link href="/#games">More games ↗</Link></footer></div>;}
