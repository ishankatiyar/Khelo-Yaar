"use client";

import { Suspense, useRef, useState } from "react";
import { ArrowRight, Check, Clock3, Layers, Users, X } from "lucide-react";
import { DevotionalArt, Avatar } from "./devotional-art";
import { RoomForm } from "./room-form";
import { JoinFromQuery } from "../../shared/join-from-query";

export function BattleLanding() {
  const dialog = useRef<HTMLDialogElement>(null);
  const [mode, setMode] = useState<"create" | "join">("create");
  const [formKey, setFormKey] = useState(0);
  const [joinCode, setJoinCode] = useState("");
  function open(next: "create" | "join") { setMode(next); setFormKey(key => key + 1); dialog.current?.showModal(); }
  function joinFromCode(code: string) { setJoinCode(code); open("join"); }
  return <main className="bb-main"><section className="bb-landing-hero"><div className="bb-hero-copy"><p className="bb-eyebrow"><span/> A NEW WAY TO PLAY TOGETHER</p><div className="bb-title-kicker">BHAJAN PEHCHANO</div><h1>BHAJAN<br/><em>BATTLE<span>✦</span></em></h1><h2 lang="hi" className="bb-hindi">भजन की अगली पंक्ति पहचानो!</h2><p className="bb-intro">Apne doston ke saath bhakti aur masti ka anand lo.<br/>A familiar line. Four possibilities. One moment to shine.</p><div className="bb-actions"><button className="button primary" onClick={() => open("create")}>CREATE A ROOM <ArrowRight size={18}/></button><button className="button outline" onClick={() => open("join")}>JOIN A ROOM</button></div><p className="bb-perks"><Check size={13}/> No downloads <span>·</span> No sign-ups <span>·</span> Just good company</p></div><div className="bb-hero-illustration"><span className="bb-art-label">THE VRINDAVAN EDITION / 001</span><DevotionalArt/></div></section>
    <div className="bb-facts"><span><Users/> <b>2–20</b> friends</span><span><Layers/> <b>2</b> rounds of bhakti</span><span><Clock3/> <b>~7 min</b> per default game</span><span><Avatar kind="lotus" size={23}/><b>100 points</b> per winning answer</span></div>
    <section className="bb-how"><div><p className="bb-eyebrow">A LITTLE FRIENDLY COMPETITION</p><h2>FAMILIAR MELODIES.<br/><span>FRESH MEMORIES.</span></h2><p>You know the words. But can you remember the next line before your friends do?</p></div><ol><li><b>01</b><div><h3>Bring your bhakti circle</h3><p>Create a private room and share its invitation. Choose your name, avatar, and pace.</p></div></li><li><b>02</b><div><h3>Recognise the next line</h3><p>One answer per question. The first correct answer received by the server wins 100 points.</p></div></li><li><b>03</b><div><h3>Rise through two rounds</h3><p>Scores carry forward into Bhakti Mahayudh. Tied leaders face a sudden-death finale.</p></div></li></ol></section>
    <div className="bb-respect-note"><Avatar kind="diya" size={30}/><p><strong>Rooted in tradition. Made for togetherness.</strong> Our questions use attributed traditional compositions. Recitation variants exist; each answer includes its source.</p></div>
    <dialog className="bb-dialog" ref={dialog} aria-labelledby="bb-dialog-title" onClick={e => { if (e.target === dialog.current) dialog.current.close(); }}><button className="bb-dialog-close" aria-label="Close room dialog" onClick={() => dialog.current?.close()}><X size={22}/></button><p className="bb-eyebrow">YOUR BHAKTI CIRCLE STARTS HERE</p><h2 id="bb-dialog-title">{mode === "create" ? "MAKE ROOM FOR JOY." : "YOUR FRIENDS AWAIT."}</h2><RoomForm key={`${mode}-${formKey}`} mode={mode} initialCode={joinCode}/></dialog>
    <Suspense fallback={null}><JoinFromQuery onCode={joinFromCode}/></Suspense>
  </main>;
}
