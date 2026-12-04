"use client";

import { useEffect, useState, type FormEvent } from "react";
import { ArrowRight, LoaderCircle, RefreshCw } from "lucide-react";
import { useRouter } from "next/navigation";
import { request, saveGuest } from "../lib/api";
import { offered, usePlatformDefaults } from "../../shared/platform-status";
import { avatarIds, type AvatarId, type Category, type Registration, type Settings } from "../lib/types";
import { Avatar } from "./devotional-art";

export function RoomForm({ mode, initialCode = "" }: { mode: "create" | "join"; initialCode?: string }) {
  const router = useRouter();
  const [name, setName] = useState("");
  const [avatar, setAvatar] = useState<AvatarId>("lotus");
  const [code, setCode] = useState(initialCode);
  const [settings, setSettings] = useState<Settings>({ questionsPerRound: 10, questionSeconds: 15, maxPlayers: 20, category: "MIXED" });
  usePlatformDefaults("BHAJAN_BATTLE", d => setSettings(s => ({ ...s, questionsPerRound: offered(d.questionsPerRound, Array.from({ length: 15 }, (_, i) => i + 1), s.questionsPerRound), questionSeconds: offered(d.questionSeconds, [5, 10, 15, 20, 25, 30], s.questionSeconds), maxPlayers: typeof d.maxPlayers === "number" ? Math.min(s.maxPlayers, d.maxPlayers) : s.maxPlayers })));
  const [categories, setCategories] = useState<Category[]>([]);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [retry, setRetry] = useState(0);
  useEffect(() => {
    if (mode !== "create") return;
    let active = true;
    request<Category[]>("/categories").then(data => { if (active) { setCategories(data); setError(""); } }).catch(e => { if (active) setError(e.message); });
    return () => { active = false; };
  }, [mode, retry]);
  async function submit(event: FormEvent) {
    event.preventDefault(); if (busy) return;
    const dialog = (event.currentTarget as HTMLFormElement).closest("dialog");
    if (!name.trim()) { setError("Enter your name before joining the circle."); return; }
    if (mode === "join" && !/^[A-Z2-9]{6}$/.test(code)) { setError("Use the six-character code from your invitation."); return; }
    setBusy(true); setError("");
    try {
      const result = await request<Registration>(mode === "create" ? "/rooms" : `/rooms/${code}/join`, "POST", { name: name.trim(), avatar, ...(mode === "create" ? { settings } : {}) });
      dialog?.close(); saveGuest(result); router.push(`/games/bhajan-battle/room/${result.state.roomCode}`);
    } catch (e) { setError(e instanceof Error ? e.message : "Unable to join. Please try again."); setBusy(false); }
  }
  const maxQuestions = categories.find(c => c.id === settings.category)?.maxQuestionsPerRound || 10;
  return <form className="bb-room-form" onSubmit={submit}>
    <label htmlFor="bb-name">YOUR NAME<input id="bb-name" name="name" autoComplete="nickname" maxLength={24} placeholder="What should we call you?" value={name} onChange={e => setName(e.target.value)} required/></label>
    <fieldset><legend>CHOOSE YOUR AVATAR</legend><div className="bb-avatar-picker">{avatarIds.map(id => <button type="button" aria-label={`${id} avatar`} aria-pressed={avatar === id} className={avatar === id ? "selected" : ""} key={id} onClick={() => setAvatar(id)}><Avatar kind={id} size={35}/></button>)}</div></fieldset>
    {mode === "join" ? <label htmlFor="bb-room-code">ROOM CODE<input className="bb-code-input" id="bb-room-code" maxLength={6} placeholder="ABC234" value={code} onChange={e => setCode(e.target.value.toUpperCase().replace(/\s/g, ""))} autoComplete="off" spellCheck={false} required/></label> : <>
      <label htmlFor="bb-category">YOUR BHAKTI MIX<select id="bb-category" value={settings.category} onChange={e => { const cat = categories.find(c => c.id === e.target.value)!; setSettings({ ...settings, category: cat.id, questionsPerRound: Math.min(settings.questionsPerRound, cat.maxQuestionsPerRound) }); }} disabled={!categories.length}>{categories.length ? categories.map(c => <option key={c.id} value={c.id} disabled={!c.enabled}>{c.name}{!c.enabled ? " · More questions needed" : ""}</option>) : <option>Loading available categories…</option>}</select></label>
      <div className="bb-field-row"><label htmlFor="bb-questions">QUESTIONS / ROUND<select id="bb-questions" value={settings.questionsPerRound} onChange={e => setSettings({ ...settings, questionsPerRound: +e.target.value })}>{Array.from({ length: maxQuestions }, (_, i) => i + 1).map(n => <option key={n} value={n}>{n} questions</option>)}</select></label><label htmlFor="bb-timer">TIME / QUESTION<select id="bb-timer" value={settings.questionSeconds} onChange={e => setSettings({ ...settings, questionSeconds: +e.target.value })}>{[5,10,15,20,25,30].map(n => <option key={n} value={n}>{n} seconds</option>)}</select></label></div>
    </>}
    {error && <div className="bb-error" role="alert">{error}{mode === "create" && !categories.length && <button type="button" onClick={() => setRetry(r => r + 1)}><RefreshCw size={14}/> Retry connection</button>}</div>}
    <button className="button primary bb-full" disabled={busy || (mode === "create" && !categories.length)}>{busy ? <><LoaderCircle className="bb-spin" size={18}/> CONNECTING…</> : <>{mode === "create" ? "CREATE YOUR ROOM" : "JOIN THE CIRCLE"}<ArrowRight size={18}/></>}</button>
    <p className="bb-form-note">No account needed. Your session stays in this browser tab.</p>
  </form>;
}
