"use client";
import { useState, type FormEvent } from "react";
import { useRouter } from "next/navigation";
import { ArrowRight, LoaderCircle } from "lucide-react";
import { request, saveGuest } from "../lib/api";
import { offered, usePlatformDefaults } from "../../shared/platform-status";
import { avatars, type Registration, type Settings } from "../lib/types";
import { Identity } from "./identity";
import { Board } from "./board";

export function SettingsFields({ value, onChange }: { value: Settings; onChange: (settings: Settings) => void }) {
  return <><fieldset className="db-size-picker"><legend>CHOOSE YOUR BATTLEGROUND</legend><div>{[4,6,8].map((n, i) => <button type="button" aria-pressed={value.rows === n && value.columns === n} key={n} onClick={() => onChange({ ...value, rows: n, columns: n })}><b>{["SMALL", "MEDIUM", "LARGE"][i]}</b><span>{n} × {n} dots</span><small>{(n-1)**2} boxes</small></button>)}</div></fieldset><div className="db-settings-preview"><Board rows={value.rows} columns={value.columns} preview/><div><b>{(value.rows-1)*(value.columns-1)} boxes. Endless mind games.</b><p>Close a square to claim it. Score a box and go again.</p></div></div><label>TURN TIMER<select value={value.turnSeconds} onChange={e => onChange({ ...value, turnSeconds: +e.target.value })}>{[0,15,30,60].map(n => <option value={n} key={n}>{n ? `${n} seconds per move` : "No timer · Take your time"}</option>)}</select></label>{value.turnSeconds > 0 && <p className="db-fine">An expired turn passes to your friend. Repeated missed turns by a player lead to a forfeit.</p>}</>;
}
export function RoomForm({ mode, initialCode = "" }: { mode: "create" | "join"; initialCode?: string }) {
  const [name, setName] = useState(""), [avatar, setAvatar] = useState("lotus"), [code, setCode] = useState(initialCode);
  const [settings, setSettings] = useState<Settings>({ rows: 6, columns: 6, turnSeconds: 0 });
  usePlatformDefaults("DOTS_AND_BOXES", d => setSettings(s => { const size = offered(d.boardSize, [4, 6, 8], s.rows); return { ...s, rows: size, columns: size, turnSeconds: offered(d.turnSeconds, [0, 15, 30, 60], s.turnSeconds) }; }));
  const [error, setError] = useState(""), [busy, setBusy] = useState(false); const router = useRouter();
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); if (busy) return;
    if (!name.trim()) { setError("Enter your name to take a seat."); return; }
    if (mode === "join" && !/^[A-Z2-9]{6}$/.test(code)) { setError("Enter the six-character room code from your friend."); return; }
    const dialog = event.currentTarget.closest("dialog");setBusy(true);setError("");
    try {
      const result = await request<Registration>(mode === "create" ? "/rooms" : `/rooms/${code}/join`, "POST", { name: name.trim(), avatar, ...(mode === "create" ? { settings } : {}) });
      dialog?.close();saveGuest(result);router.push(`/games/dots-and-boxes/room/${result.state.roomCode}`);
    } catch (e) { setError(e instanceof Error ? e.message : "Could not join the room.");setBusy(false); }
  }
  return <form className="db-form" onSubmit={submit}><label>YOUR NAME<input name="name" autoComplete="nickname" placeholder="Your game-night name" maxLength={24} value={name} onChange={e => setName(e.target.value)} required/></label><fieldset><legend>PICK YOUR PLAYER ICON</legend><div className="db-avatar-picker">{avatars.map(id => <button key={id} type="button" aria-label={`${id} avatar`} aria-pressed={avatar === id} onClick={() => setAvatar(id)}><Identity avatar={id} size={30}/></button>)}</div></fieldset>{mode === "create" ? <SettingsFields value={settings} onChange={setSettings}/> : <label>ROOM CODE<input className="db-code-input" value={code} onChange={e => setCode(e.target.value.toUpperCase().replace(/\s/g, ""))} maxLength={6} placeholder="ABC234" spellCheck={false} autoComplete="off" required/></label>}{error && <p className="db-alert" role="alert">{error}</p>}<button className="button primary db-full" disabled={busy}>{busy ? <><LoaderCircle size={18} className="db-spin"/> CONNECTING…</> : <>{mode === "create" ? "CREATE YOUR ROOM" : "JOIN YOUR FRIEND"}<ArrowRight size={18}/></>}</button><p className="db-fine">No account. No downloads. Just one worthy opponent.</p></form>;
}
