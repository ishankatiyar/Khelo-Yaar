import Link from "next/link";
import { ArrowLeft } from "lucide-react";
import { Joystick } from "../../components/pixel-art";
import "./maths.css";
export default function Layout({children}:{children:React.ReactNode}){return <div className="mm-app"><a className="skip-link" href="#maths-main">Skip to game</a><header className="mm-header"><Link className="brand" href="/" aria-label="Khelo Yaar home"><Joystick/><span>KHELO<span className="brand-yellow">YAAR</span></span></Link><Link className="mm-back" href="/#games"><ArrowLeft size={14}/> BACK TO THE ARCADE</Link><span className="mm-header-tag">+ GOOD FRIENDS × QUICK MINDS</span></header>{children}<footer className="mm-footer"><span>MATHS MAYHEM <b>✦</b> FRIENDLY COMPETITION. MULTIPLIED.</span><span>A little brainpower goes a long way.</span><Link href="/#games">More games ↗</Link></footer></div>;}
