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
  return <><div className="ut-settings-preview"><Board preview/><div><b>Nine boards. One ultimate winner.</b><p>Every move you make sends your opponent to their next board.</p></div></div>
    <label>TURN TIMER<select value={value.turnSeconds} onChange={e => onChange({ ...value, turnSeconds: +e.target.value })}>{[0,15,30,45,60,90].map(n => <option value={n} key={n}>{n ? `${n} seconds per move` : "No timer · Take your time"}</option>)}</select></label>
    {value.turnSeconds > 0 && <p className="ut-fine">An expired turn passes to your friend, in whichever board was already forced. Repeated missed turns lead to a forfeit.</p>}</>;
}
export function RoomForm({ mode, initialCode = "" }: { mode: "create" | "join"; initialCode?: string }) {
  const [name, setName] = useState(""), [avatar, setAvatar] = useState("lotus"), [code, setCode] = useState(initialCode);
  const [settings, setSettings] = useState<Settings>({ turnSeconds: 30 });
  usePlatformDefaults("ULTIMATE_TIC_TAC_TOE", d => setSettings(s => ({ ...s, turnSeconds: offered(d.turnSeconds, [0, 15, 30, 45, 60, 90], s.turnSeconds) })));
  const [error, setError] = useState(""), [busy, setBusy] = useState(false); const router = useRouter();
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); if (busy) return;
    if (!name.trim()) { setError("Enter your name to take a seat."); return; }
    if (mode === "join" && !/^[A-Z2-9]{6}$/.test(code)) { setError("Enter the six-character room code from your friend."); return; }
    const dialog = event.currentTarget.closest("dialog");setBusy(true);setError("");
    try {
      const result = await request<Registration>(mode === "create" ? "/rooms" : `/rooms/${code}/join`, "POST", { name: name.trim(), avatar, ...(mode === "create" ? { settings } : {}) });
      dialog?.close();saveGuest(result);router.push(`/games/ultimate-tic-tac-toe/room/${result.state.roomCode}`);
    } catch (e) { setError(e instanceof Error ? e.message : "Could not join the room.");setBusy(false); }
  }
  return <form className="ut-form" onSubmit={submit}><label>YOUR NAME<input name="name" autoComplete="nickname" placeholder="Your game-night name" maxLength={24} value={name} onChange={e => setName(e.target.value)} required/></label><fieldset><legend>PICK YOUR PLAYER ICON</legend><div className="ut-avatar-picker">{avatars.map(id => <button key={id} type="button" aria-label={`${id} avatar`} aria-pressed={avatar === id} onClick={() => setAvatar(id)}><Identity avatar={id} size={30}/></button>)}</div></fieldset>{mode === "create" ? <SettingsFields value={settings} onChange={setSettings}/> : <label>ROOM CODE<input className="ut-code-input" value={code} onChange={e => setCode(e.target.value.toUpperCase().replace(/\s/g, ""))} maxLength={6} placeholder="ABC234" spellCheck={false} autoComplete="off" required/></label>}{error && <p className="ut-alert" role="alert">{error}</p>}<button className="button primary ut-full" disabled={busy}>{busy ? <><LoaderCircle size={18} className="ut-spin"/> CONNECTING…</> : <>{mode === "create" ? "CREATE YOUR ROOM" : "JOIN YOUR FRIEND"}<ArrowRight size={18}/></>}</button><p className="ut-fine">No account. No downloads. Just one worthy opponent.</p></form>;
}
