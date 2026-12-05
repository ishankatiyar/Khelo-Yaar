"use client";

import { useRef, useState, type CSSProperties, type FormEvent } from "react";
import { ArrowDown, ArrowRight, Check, Copy, Gamepad2, LockKeyhole, Mail, Plus, Users, Volume2, VolumeX, X, Zap } from "lucide-react";
import { ArcadeScene, GameArt, Joystick } from "./pixel-art";
import Link from "next/link";

const games = [
  { art: 7, name: "Dots & Boxes", color: "#ac82ff", description: "Connect the dots. Claim the boxes. Outsmart your friend.", players: "2", tag: "STRATEGY · ONE MORE LINE. ONE MORE WIN.", href: "/games/dots-and-boxes" },
  { art: 9, name: "Ultimate Tic-Tac-Toe", color: "#9b5cff", description: "Nine interconnected boards. Every move shapes your opponent's next move.", players: "2", tag: "STRATEGY & LOGIC", href: "/games/ultimate-tic-tac-toe" },
  { art: 10, name: "Code Breaker", color: "#ac82ff", description: "Crack your opponent’s secret code before they crack yours.", players: "2", tag: "STRATEGY & LOGIC", href: "/games/code-breaker" },
  { art: 8, name: "Maths Mayhem", color: "#ffe45e", description: "Think fast. Calculate faster. Outsmart your friends.", players: "2–20", tag: "BRAIN GAMES · THINK FAST. WIN BIG.", href: "/games/maths-mayhem" },
  { art: 5, name: "Rapid Fire", color: "#ffa66b", description: "Think fast. Answer first. Beat your gang.", players: "2–20", tag: "15 CATEGORIES · FASTEST FINGER WINS.", href: "/games/rapid-fire" },
  { art: 6, name: "Bhajan Battle", color: "#ffd568", description: "Know the next line? Let your bhakti shine.", players: "2–20", tag: "BHAKTI MEETS GAME NIGHT.", href: "/games/bhajan-battle" },
  { art: 0, name: "Dumb Charades", color: "#ac7aff", description: "Big gestures. Wild guesses. Zero words.", players: "4–12", tag: "THE GANG CLASSIC" },
  { art: 1, name: "Draw & Guess", color: "#ffe45e", description: "Bad drawings make the best memories.", players: "3–8", tag: "ART OPTIONAL. CHAOS GUARANTEED." },
  { art: 2, name: "The Imposter", color: "#ff6b9f", description: "One of you is faking it. But who?", players: "4–10", tag: "TRUST ABSOLUTELY NO ONE." },
  { art: 3, name: "Emoji Movies", color: "#64e0ed", description: "Tiny clues. Big Bollywood energy.", players: "2–12", tag: "LIGHTS. CAMERA. CONFUSION." },
  { art: 4, name: "Who Am I?", color: "#a5df8b", description: "Ask the right questions. Find yourself.", players: "3–10", tag: "A LITTLE IDENTITY CRISIS." },
];
type Modal = "choose" | "create" | "join" | "room" | "privacy" | "terms" | "social";
const liveGames = games.filter(game => game.href);

export default function ArcadeHome() {
  const [sound, setSound] = useState(false); const [isOpen, setIsOpen] = useState(false);
  const [modal, setModal] = useState<Modal>("create");
  const [code, setCode] = useState("");
  const [error, setError] = useState("");
  const [name, setName] = useState("");
  const [roomCode, setRoomCode] = useState("");
  const [copied, setCopied] = useState(false);
  const dialog = useRef<HTMLDialogElement>(null);
  const audio = useRef<AudioContext | null>(null);
  const trigger = useRef<HTMLElement | null>(null);

  function beep(enabled = sound) {
    if (!enabled) return;
    try {
      audio.current ??= new AudioContext();
      const ctx = audio.current;
      void ctx.resume();
      const osc = ctx.createOscillator(); const gain = ctx.createGain();
      osc.type = "square"; osc.frequency.setValueAtTime(440, ctx.currentTime); osc.frequency.setValueAtTime(660, ctx.currentTime + .07);
      gain.gain.setValueAtTime(.035, ctx.currentTime); gain.gain.exponentialRampToValueAtTime(.001, ctx.currentTime + .16);
      osc.connect(gain); gain.connect(ctx.destination); osc.start(); osc.stop(ctx.currentTime + .17);
    } catch { /* Audio is optional when unsupported. */ }
  }
  function open(type: Modal) { if (!dialog.current?.open) trigger.current = document.activeElement as HTMLElement; setIsOpen(true); setModal(type); setError(""); setCopied(false); beep(); dialog.current?.showModal(); }
  function close() { setIsOpen(false); setError(""); dialog.current?.close(); trigger.current?.focus(); }
  function join(event: FormEvent) {
    event.preventDefault();
    if (!/^[A-Z0-9]{6}$/.test(code.trim().toUpperCase())) { setError("Enter a 6-character room code using letters and numbers."); return; }
    setCode(code.trim().toUpperCase()); setError("");
    if (dialog.current?.open) setModal("choose"); else open("choose");
  }
  function create(event: FormEvent) {
    event.preventDefault();
    if (!name.trim()) { setError("Enter a nickname so your gang knows it's you."); return; }
    const chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    const values = crypto.getRandomValues(new Uint8Array(6));
    setRoomCode(Array.from(values, v => chars[v % chars.length]).join("")); setModal("room"); setError(""); beep();
  }
  async function copy() { try { await navigator.clipboard.writeText(roomCode); setCopied(true); } catch { setError("Copy the room code shown above to share it."); } }

  return <>
    <a className="skip-link" href="#main">Skip to content</a>
    <header className="header"><nav className="container navigation" aria-label="Main navigation">
      <a className="brand" href="#" aria-label="Khelo Yaar home"><Joystick/><span>KHELO<span className="brand-yellow">YAAR</span><small>GOOD FRIENDS. GREAT GAMES.</small></span></a>
      <div className="nav-links"><a href="#games">Games</a><a href="#how-to-play">How to Play</a></div>
      <div className="nav-actions"><button className="sound-toggle" onClick={() => { setSound(!sound); beep(!sound); }} aria-label={sound ? "Mute arcade sounds" : "Enable arcade sounds"} aria-pressed={sound}>{sound ? <Volume2 size={17}/> : <VolumeX size={17}/>}<span>SOUND {sound ? "ON" : "OFF"}</span></button><button className="button small outline" onClick={() => open("join")}>JOIN ROOM <ArrowRight size={15}/></button></div>
    </nav></header>
    <main id="main">
      <section className="hero container">
        <div className="hero-copy"><div className="eyebrow"><span className="status-dot"/> PLAYER 1, READY?</div><h1>BOREDOM.<br/><span>GAME OVER.</span></h1><p className="hero-description">Bring your gang together. Challenge your friends.<br className="desktop-break"/> Let the madness begin.</p><div className="hero-buttons"><button className="button primary" onClick={() => { setCode(""); open("choose"); }}><Plus size={19}/> CREATE A ROOM</button><button className="button outline" onClick={() => open("join")}>JOIN A ROOM <ArrowRight size={18}/></button></div><p className="no-download"><span>✓</span> No downloads. <span>✓</span> No sign-ups. <span>✓</span> Just fun.</p><div className="hero-note"><span className="mini-avatars" aria-hidden="true"><i>▰</i><i>▰</i><i>▰</i></span><span>Same gang. New core memories.<br/><strong>Your next game night starts here.</strong></span></div></div>
        <div className="hero-art"><span className="art-coordinate">EST. FOR THE GOOD TIMES / 001</span><ArcadeScene/><span className="insert-coin">NO COINS NEEDED. JUST YOUR GANG.</span></div>
        <a className="scroll-cue" href="#games"><ArrowDown size={14}/> SCROLL TO SELECT YOUR GAME</a>
      </section>
      <div className="ticker" aria-hidden="true"><div>LESS SCROLLING <span>✦</span> MORE PLAYING <span>✦</span> FULL MASTI <span>✦</span> ZERO BORING PLANS <span>✦</span> ALL YOUR YAARS <span>✦</span> LESS SCROLLING <span>✦</span> MORE PLAYING</div></div>
      <section className="games-section container" id="games"><div className="section-heading"><div><p className="eyebrow muted">THE GAME SHELF</p><h2>CHOOSE YOUR GAME<span className="yellow">.</span></h2><p>Every gang has its own kind of chaos.</p></div><span className="shelf-label"><span className="status-dot"/> 6 LIVE <span>/</span> 1 DEMO <span>/</span> 4 LOADING</span></div>
        <div className="games-grid">{games.map((game, index) => <article className={`game-card ${(game.art === 0 || game.href) ? "featured" : ""}`} style={{ "--game-color": game.color } as CSSProperties} key={game.name}>
          <div className="cartridge-top"><span>KY — 00{index + 1}</span><span className="cartridge-lines"/></div><div className="game-art"><div className={`game-badge ${(game.art === 0 || game.href) ? "live" : ""}`}>{(game.art === 0 || game.href) ? <><span/> {game.href ? "LIVE MULTIPLAYER" : "PLAYABLE DEMO"}</> : "COMING SOON"}</div><GameArt type={game.art}/></div>
          <div className="game-info"><p className="game-tag">{game.tag}</p><h3>{game.name}</h3><p className="game-description">{game.description}</p><div className="game-bottom"><span><Users size={14}/>{game.players} players</span>{game.href ? <Link className="game-button play" href={game.href} aria-label={`Play ${game.name}`}>PLAY NOW <ArrowRight size={15}/></Link> : <button className={`game-button ${game.art === 0 ? "play" : ""}`} disabled={game.art !== 0} onClick={() => open("create")}>{game.art === 0 ? <>LET’S PLAY <ArrowRight size={15}/></> : <><LockKeyhole size={12}/> SOON</>}</button>}</div></div>
        </article>)}</div><p className="shelf-note"><Zap size={14}/> More games in the making. More excuses to get the gang together.</p>
      </section>
      <section className="container quick-join" aria-labelledby="quick-title"><div className="panel-bolt top-left"/><div className="panel-bolt top-right"/><div className="panel-bolt bottom-left"/><div className="panel-bolt bottom-right"/><div className="join-heading"><div className="join-icon"><Gamepad2 size={30}/></div><div><h2 id="quick-title">GOT A ROOM CODE?</h2><p>Your gang is waiting.</p></div></div><form onSubmit={join} className="quick-form" noValidate><label className="sr-only" htmlFor="quick-code">Room code</label><input id="quick-code" value={code} maxLength={6} onChange={e => {setCode(e.target.value.toUpperCase()); setError("");}} placeholder="ENTER CODE" autoComplete="off" spellCheck={false} aria-describedby={error && !isOpen ? "quick-error" : undefined}/><button className="button primary" type="submit">JOIN GAME <ArrowRight size={17}/></button>{error && !isOpen && <p className="form-error" id="quick-error" role="alert">{error}</p>}</form></section>
      <section className="how-section container" id="how-to-play"><div className="section-heading centered"><p className="eyebrow muted">NO TUTORIAL REQUIRED</p><h2>3 STEPS TO MASTI<span className="pink">.</span></h2><p>From “kya karein?” to “one more round!”</p></div><div className="steps">{[{ title: "Create a Room", text: "Pick your game. Make it your adda.", icon: <Plus/> }, { title: "Invite Your Gang", text: "Drop the code in the group chat.", icon: <Users/> }, { title: "Start Playing", text: "Bring your A-game. And your trash talk.", icon: <Gamepad2/> }].map((step, i) => <div className="step" key={step.title}><div className={`level-icon level-${i}`}>{step.icon}</div><span className="level-label">LEVEL 0{i + 1}</span><h3>{step.title}</h3><p>{step.text}</p></div>)}</div></section>
      <section className="final-cta"><div className="container"><span className="cta-spark left" aria-hidden="true">✦</span><p className="eyebrow">GOOD TIMES ARE A MULTIPLAYER GAME.</p><h2>READY, PLAYER ONE?</h2><p>The best plans don’t need a plan. Just your people.</p><button className="button primary" onClick={() => { setCode(""); open("choose"); }}><Gamepad2 size={19}/> PRESS START <ArrowRight size={18}/></button><span className="cta-spark right" aria-hidden="true">✦</span></div></section>
    </main>
    <footer className="container footer"><div className="footer-main"><a className="brand" href="#"><Joystick/><span>KHELO<span className="brand-yellow">YAAR</span></span></a><p>Made for your gang. Built for the good times.</p><div className="footer-social"><a href="mailto:hello@kheloyaar.com" aria-label="Contact Khelo Yaar"><Mail size={18}/></a><button onClick={() => open("social")} aria-label="Khelo Yaar community"><Gamepad2 size={19}/></button></div></div><div className="footer-bottom"><span>© 2026 Khelo Yaar. All play, all day.</span><div><a href="mailto:hello@kheloyaar.com">Contact</a><button onClick={() => open("privacy")}>Privacy</button><button onClick={() => open("terms")}>Terms</button><span className="made-in">MADE WITH ♥ IN INDIA</span></div></div></footer>
    <dialog ref={dialog} className="arcade-dialog" aria-label="Khelo Yaar arcade dialog" onCancel={close} onClick={e => { if(e.target === dialog.current) close(); }} onClose={() => {document.body.style.overflow = "";}}>
      <div className="dialog-inner"><button className="close-dialog" onClick={close} aria-label="Close dialog"><X size={21}/></button><p className="eyebrow">KHELO YAAR / {modal === "room" ? "DEMO LOBBY" : "PLAYER SELECT"}</p>
      {modal === "choose" && <><h2>PICK YOUR GAME.</h2><p>{code ? <>Which game is room <strong>{code}</strong> for?</> : "Choose where your gang’s playing tonight."}</p>
        <div className="choose-game-list">{liveGames.map(game => <Link key={game.name} className="choose-game-option" style={{ "--game-color": game.color } as CSSProperties} href={code ? `${game.href}?code=${code}` : game.href!} onClick={close}><Gamepad2 size={18}/><span className="choose-game-copy"><strong>{game.name}</strong><small>{game.description}</small></span><span className="choose-game-meta"><Users size={13}/>{game.players}</span><ArrowRight size={16}/></Link>)}</div>
        <button type="button" className="button outline full-width" onClick={() => setModal("create")}><LockKeyhole size={14}/> Try the Dumb Charades demo instead</button>
      </>}
      {modal === "create" && <><h2>YOUR GANG. YOUR ROOM.</h2><p>Dumb Charades is on the menu. Bring the drama.</p><form onSubmit={create} noValidate><label htmlFor="nickname">YOUR NICKNAME</label><input id="nickname" placeholder="What should we call you?" maxLength={24} value={name} onChange={e => setName(e.target.value)} autoComplete="nickname"/><div className="selected-game"><Gamepad2/> Dumb Charades <span>4–12 players</span></div><button className="button primary" type="submit">CREATE DEMO ROOM <ArrowRight size={17}/></button></form><p className="demo-note">Homepage preview · No real room will be created.</p></>}
      {modal === "join" && <><h2>THE GANG’S WAITING.</h2><p>Got an invite? Enter your six-character room code.</p><form onSubmit={join} noValidate><label htmlFor="modal-code">ROOM CODE</label><input id="modal-code" placeholder="E.G. YAAR42" value={code} maxLength={6} onChange={e => { setCode(e.target.value.toUpperCase()); setError(""); }} autoComplete="off" spellCheck={false}/><button className="button primary" type="submit">FIND MY ROOM <ArrowRight size={17}/></button></form><p className="demo-note">We’ll check which game that code belongs to next.</p></>}
      {modal === "room" && <><h2>YOU’RE ON THE LIST!</h2><p>{name.trim() ? `Hey ${name.trim()}! ` : ""}Here’s a little preview of your next game night.</p><div className="room-code"><span>DEMO ROOM CODE</span><strong>{roomCode}</strong><button className="button outline small" onClick={copy}>{copied ? <Check size={15}/> : <Copy size={15}/>} {copied ? "COPIED" : "COPY CODE"}</button></div><p className="demo-note">This is a mock lobby. Codes aren’t saved, friends can’t connect, and gameplay isn’t available in this preview.</p><button className="button primary" onClick={close}>BACK TO THE ARCADE</button></>}
      {modal === "privacy" && <><h2>PRIVACY, PLAYER.</h2><p>The homepage demo keeps its nickname, room code, and sound preference in temporary page memory. Bhajan Battle and Dots and Boxes both connect to a game server: your name, avatar and match results are saved with game results, and your guest token is stored in this browser tab.</p><p>Room members can see your name, avatar and score. Copy/share actions use your device’s clipboard or sharing controls. A full retention and privacy policy will be published before public launch.</p></>}
      {modal === "terms" && <><h2>THE HOUSE RULES.</h2><p>The homepage’s Dumb Charades rooms are simulations. Bhajan Battle and Dots and Boxes offer real multiplayer play; the server determines answer order, moves and scores, and network latency can affect results.</p><p>Full service terms will be available before a public launch. Until then: play respectfully, use a suitable display name, and keep it friendly.</p></>}
      {modal === "social" && <><h2>FIND YOUR GANG.</h2><p>Our community channels are still loading. Say hello or share a game idea — we’d love to hear it.</p><a className="button primary" href="mailto:hello@kheloyaar.com">SAY HELLO <Mail size={18}/></a></>}
      {error && <p className="form-error" role="alert">{error}</p>}</div>
    </dialog>
  </>;
}




