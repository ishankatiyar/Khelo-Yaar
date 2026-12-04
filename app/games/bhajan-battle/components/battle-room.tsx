"use client";
import { KickPlayerButton } from "../../shared/kick-player-button";
import { track } from "../../shared/analytics";

import Link from "next/link";
import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { AnimatePresence, motion, useReducedMotion } from "motion/react";
import { ArrowRight, Check, CheckCheck, Clock3, Copy, Crown, LogOut, Radio, Settings2, Share2, Trophy, Users, Wifi, WifiOff } from "lucide-react";
import { useRoom } from "../lib/use-room";
import { request } from "../lib/api";
import { categoryNames, type Category, type GameView, type Guest, type Player, type Settings } from "../lib/types";
import { Avatar } from "./devotional-art";
import { RoomForm } from "./room-form";

function useSeconds(deadline: string | null | undefined, offset: number) {
  const [now, setNow] = useState(0);
  useEffect(() => {
    const tick = () => setNow(Date.now() + offset);
    const id = window.setInterval(tick, 100); tick();
    return () => window.clearInterval(id);
  }, [offset]);
  return deadline && now ? Math.max(0, Math.ceil((Date.parse(deadline) - now) / 1000)) : 0;
}
function Leaderboard({ state, me }: { state: GameView; me: string }) {
  return <aside className="bb-leaderboard"><div className="bb-board-title"><Trophy size={17}/><h2>THE BHAKTI BOARD</h2><span>LIVE</span></div><ol>{state.players.map(p => <li className={p.id === me ? "is-me" : ""} key={p.id}><span className="bb-rank">{p.rank.toString().padStart(2, "0")}</span><Avatar kind={p.avatar} size={32}/><div><strong>{p.name}{p.id === me ? " (you)" : ""}</strong><small>{p.left ? "Left the room" : p.connected ? `${p.questionsWon} questions won` : "Reconnecting…"}</small></div><b key={`${p.id}-${p.score}`} className="bb-score-pop">{p.score}</b></li>)}</ol><p>One correct answer. One winner.<br/>Every question is a fresh chance.</p></aside>;
}
function SettingsEditor({ state, guest, onError }: { state: GameView; guest: Guest; onError: (message: string) => void }) {
  const [settings, setSettings] = useState<Settings>(state.settings);
  const [categories, setCategories] = useState<Category[]>([]);
  const [busy, setBusy] = useState(false);
  useEffect(() => { request<Category[]>("/categories").then(setCategories).catch(e => onError(e.message)); }, [onError]);
  async function save() { setBusy(true); try { await request(`/rooms/${state.roomCode}/settings`, "PATCH", settings, guest.token); } catch (e) { onError(e instanceof Error ? e.message : "Could not update settings."); } finally { setBusy(false); } }
  return <details className="bb-settings"><summary><Settings2 size={15}/> Room settings</summary><div className="bb-room-form"><label>Category<select value={settings.category} onChange={e => {const category = categories.find(c => c.id === e.target.value)!;setSettings({ ...settings, category: category.id, questionsPerRound: Math.min(settings.questionsPerRound, category.maxQuestionsPerRound) });}}>{categories.map(c => <option key={c.id} value={c.id} disabled={!c.enabled}>{c.name}{!c.enabled ? " (unavailable)" : ""}</option>)}</select></label><div className="bb-field-row"><label>Questions per round<input type="number" min={1} max={categories.find(c => c.id === settings.category)?.maxQuestionsPerRound || 15} value={settings.questionsPerRound} onChange={e => setSettings({ ...settings, questionsPerRound: +e.target.value })}/></label><label>Seconds per question<input type="number" min={5} max={30} value={settings.questionSeconds} onChange={e => setSettings({ ...settings, questionSeconds: +e.target.value })}/></label></div><label>Player limit<input type="number" min={2} max={20} value={settings.maxPlayers} onChange={e => setSettings({ ...settings, maxPlayers: +e.target.value })}/></label><button type="button" className="button outline" disabled={busy} onClick={save}>{busy ? "SAVING…" : "SAVE SETTINGS"}</button><p className="bb-form-note">Changing settings resets everyone’s readiness.</p></div></details>;
}

export function BattleRoom({ code }: { code: string }) {
  const room = useRoom(code);
  const { guest, loaded, state, connection, error, setError, offset, command, answer, selectedOptionId } = room;
  const [notice, setNotice] = useState("");
  const [leaving, setLeaving] = useState(false);
  const seconds = useSeconds(state?.deadline, offset);
  const router = useRouter();
  const reduced = useReducedMotion();
  const me = state?.players.find(p => p.id === guest?.playerId);
  const isHost = state?.hostId === guest?.playerId;

  async function share(results = false) {
    try {
      const text = results && state ? `Bhajan Battle: ${state.players.filter(p => state.winners.includes(p.id)).map(p => p.name).join(" & ")} won! ${me?.name}: ${me?.score} points.` : "Join my Bhajan Battle circle on Khelo Yaar!";
      const url = window.location.href;
      if (navigator.share) await navigator.share({ title: "Bhajan Battle", text, url });
      else { await navigator.clipboard.writeText(`${text}\n${url}`); setNotice(results ? "Results copied!" : "Invitation copied!"); }
    } catch (e) { if (!(e instanceof DOMException && e.name === "AbortError")) setNotice("Sharing is unavailable. Copy the room code or browser address instead."); }
  }
  async function copy() { try { await navigator.clipboard.writeText(window.location.href); track("INVITATION_SHARED", { gameType: "BHAJAN_BATTLE", roomCode: code }); setNotice("Invitation link copied!"); } catch { setNotice("Copy the browser address or share the room code shown here."); } }
  async function leave() {
    if (!guest || leaving) return;
    if (!window.confirm("Leave this room? Your seat will be released. You can only rejoin while the lobby is open.")) return;
    setLeaving(true);
    try { await request(`/rooms/${code}/leave`, "POST", undefined, guest.token); sessionStorage.removeItem(`bhajan:${code}`); router.push("/games/bhajan-battle"); }
    catch (e) { setError(e instanceof Error ? e.message : "Could not leave the room."); setLeaving(false); }
  }
  if (!loaded) return <main className="bb-main bb-loading">Finding your bhakti circle…</main>;
  if (!/^[A-Z2-9]{6}$/.test(code)) return <main className="bb-main bb-join-page"><h1>INVALID INVITATION</h1><p>Ask your host for the six-character room code.</p><Link href="/games/bhajan-battle" className="button primary">BACK TO THE GAME</Link></main>;
  if (!guest) return <main className="bb-main bb-join-page"><Avatar kind="lotus" size={64}/><p className="bb-eyebrow">YOU’RE INVITED / {code}</p><h1>JOIN THE CIRCLE.</h1><p>Your next round of bhakti and masti starts here.</p><RoomForm mode="join" initialCode={code}/></main>;
  if (!state || !me) return <main className="bb-main bb-join-page"><Avatar kind="diya" size={64}/><h1>{connection === "expired" ? "CONNECTION PAUSED" : "OPENING YOUR ROOM…"}</h1><p>{error || "Connecting to the live game server."}</p><button className="button outline" onClick={() => window.location.reload()}>RETRY CONNECTION</button><Link href="/games/bhajan-battle">Back to game landing</Link></main>;
  const readyCount = state.players.filter(p => p.ready && p.connected && !p.left).length;
  const activePlayers = state.players.filter(p => !p.left);
  const allReady = activePlayers.length >= 2 && readyCount === activePlayers.length;
  const question = state.question;
  const reveal = state.state === "QUESTION_REVEAL";
  const canAnswer = connection === "live" && state.state === "QUESTION_ACTIVE" && !selectedOptionId && seconds > 0 && (state.round !== 3 || state.contenders.includes(me.id));
  const winner = state.players.find(p => p.id === question?.winnerId);

  return <main className="bb-main bb-room-main">
    <div className="bb-room-top"><Link href="/games/bhajan-battle">BHAJAN <span>BATTLE</span></Link><div className={`bb-connection ${connection !== "live" ? "offline" : ""}`}>{connection === "live" ? <Wifi size={14}/> : <WifiOff size={14}/>} {connection === "live" ? "Connected" : connection === "expired" ? "Session ended" : "Reconnecting…"}</div><button className="bb-text-button" onClick={leave} disabled={leaving}><LogOut size={15}/> Leave room</button></div>
    {error && <div role="alert" className="bb-error bb-room-alert">{error}<button aria-label="Dismiss error" onClick={() => setError("")}>Dismiss</button></div>}
    {connection !== "live" && <div className="bb-reconnect-banner" role="status">{connection === "expired" ? "This session cannot reconnect. Return to the game landing to create or join another room." : "Reconnecting to your circle. Your score and answer are safe; the server timer continues."}</div>}
    {notice && <div role="status" className="bb-notice">{notice}<button onClick={() => setNotice("")}>Dismiss</button></div>}

    {state.state === "WAITING_FOR_PLAYERS" ? <>
      <section className="bb-lobby-heading"><p className="bb-eyebrow">THE BHAKTI CIRCLE</p><h1>GOOD COMPANY.<br/><span>GREAT COMPETITION.</span></h1><p>Invite your people. Choose your pace. Let the bhakti begin.</p></section>
      <div className="bb-lobby-grid"><section className="bb-panel bb-roster"><div className="bb-panel-heading"><h2><Users size={20}/> YOUR CIRCLE</h2><span>{activePlayers.length} / {state.settings.maxPlayers} PLAYERS</span></div><div className="bb-players">{activePlayers.map(p => <div className={`bb-player ${p.id === me.id ? "is-me" : ""}`} key={p.id}><div className="bb-avatar-frame"><Avatar kind={p.avatar}/></div><div><h3>{p.name}{p.id === me.id && <small>YOU</small>}</h3><p>{p.id === state.hostId ? <><Crown size={12}/> Room host</> : p.connected ? "In the circle" : "Connecting…"}</p></div><span className={`bb-ready ${p.ready && p.connected ? "yes" : ""}`}>{p.ready && p.connected ? <><Check size={13}/> Ready</> : "Not ready"}</span><KickPlayerButton roomCode={code} token={guest.token} viewerId={me.id} hostId={state.hostId} player={p} lobby={state.state === "WAITING_FOR_PLAYERS"}/></div>)}{activePlayers.length < 2 && <div className="bb-empty-seat"><Avatar kind="flute" size={35}/><span>There’s room for your favourite people.<br/><small>Invite at least one friend to begin.</small></span></div>}</div><div className="bb-lobby-controls"><button className={`button ${me.ready ? "outline" : "primary"}`} disabled={connection !== "live"} onClick={() => command("ready", { ready: !me.ready })}>{me.ready ? <><CheckCheck size={18}/> I’M READY</> : "MARK ME READY"}</button>{isHost ? <button className="button primary" disabled={!allReady || connection !== "live"} onClick={() => command("start")}>START THE BATTLE <ArrowRight size={17}/></button> : <span>The host will start when everyone is ready.</span>}</div><p className="bb-form-note">{allReady ? "Everyone is ready. Your next memory is one click away." : `${readyCount} of ${activePlayers.length} ready · At least 2 connected players required`}</p></section>
      <aside className="bb-lobby-sidebar"><div className="bb-panel bb-invite"><p className="bb-eyebrow">YOUR PRIVATE ROOM</p><strong className="bb-room-code">{code}</strong><p>Send the code. Bring the circle together.</p><button className="button primary bb-full" onClick={copy}><Copy size={16}/> COPY INVITE LINK</button><button className="bb-text-button" onClick={() => share()}><Share2 size={15}/> Share invitation</button></div><div className="bb-panel bb-room-rules"><h3>TONIGHT’S BHAKTI MIX</h3><p>{categoryNames[state.settings.category]}</p><div><span>Rounds <b>02</b></span><span>Questions / round <b>{state.settings.questionsPerRound}</b></span><span>Time / question <b>{state.settings.questionSeconds}s</b></span><span>First correct answer <b>+100</b></span></div>{isHost && <SettingsEditor key={`${state.settings.category}-${state.settings.questionsPerRound}-${state.settings.questionSeconds}-${state.settings.maxPlayers}`} state={state} guest={guest} onError={setError}/>}</div></aside></div>
    </> : state.state === "GAME_COMPLETED" ? <Results state={state} me={me} isHost={isHost} connected={connection === "live"} again={() => command("play-again")} share={() => share(true)}/> : state.state === "CANCELLED" ? <section className="bb-transition"><Avatar kind="diya" size={70}/><h1>THE CIRCLE HAS PAUSED.</h1><p>This game was cancelled. Saved scores will remain in the game record.</p>{isHost && <button className="button primary" onClick={() => command("play-again")}>RETURN TO LOBBY</button>}</section> : <>
      <div className="bb-game-meta"><div><span className="bb-eyebrow">{state.round === 3 ? "THE FINAL CHALLENGE" : `ROUND 0${state.round} / 02`}</span><h1>{state.round === 1 ? "BHAJAN PEHCHANO" : state.round === 2 ? "BHAKTI MAHAYUDH" : "SUDDEN DEATH"}</h1></div><div className="bb-player-stat"><span>YOUR SCORE <b>{me.score}</b></span><span>YOUR RANK <b>#{me.rank}</b></span></div></div>
      <div className="bb-play-grid"><div>
        {state.state === "STARTING" || state.state === "ROUND_TRANSITION" || state.state === "TIE_BREAK" || state.state === "ROUND_IN_PROGRESS" ? <section className="bb-panel bb-transition"><Avatar kind={state.state === "ROUND_TRANSITION" ? "lotus" : "diya"} size={72}/><p className="bb-eyebrow">{state.state === "ROUND_TRANSITION" ? "ROUND 1 COMPLETE" : state.round === 3 ? "TIED AT THE TOP" : "TAKE A BREATH. FIND YOUR RHYTHM."}</p><h2>{state.state === "ROUND_TRANSITION" ? "THE BATTLE CONTINUES." : state.round === 3 ? "ONE MORE MOMENT TO SHINE." : "READY YOUR BHAKTI."}</h2><p>{state.round === 3 ? "Only tied leaders can answer. First correct answer wins. If all tie-breakers expire, the leaders share the win." : state.state === "ROUND_TRANSITION" ? `You’re #${me.rank} with ${me.score} points. Your score carries into Bhakti Mahayudh.` : "The server is bringing everyone into the same question."}</p><strong className="bb-big-count">{seconds}</strong><span>{state.state === "ROUND_TRANSITION" ? "UNTIL ROUND 2" : "UNTIL THE NEXT QUESTION"}</span></section> : question && <AnimatePresence mode="wait"><motion.section key={question.id} initial={reduced ? false : { opacity: 0, y: 8 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0 }} transition={{ duration: .18 }} className="bb-panel bb-question-panel">
          <div className="bb-question-top"><span>QUESTION {state.questionNumber.toString().padStart(2, "0")} {state.round < 3 ? `/ ${state.settings.questionsPerRound.toString().padStart(2, "0")}` : "· TIE-BREAK"}</span><span className={`bb-timer ${seconds <= 5 && !reveal ? "urgent" : ""}`}><Clock3 size={19}/><b>{seconds.toString().padStart(2, "0")}</b><small>{reveal ? "NEXT" : "SEC"}</small></span></div><div className="bb-timer-track"><div style={{ width: `${reveal ? 100 : Math.min(100,seconds / state.settings.questionSeconds * 100)}%` }}/></div>
          <div className="bb-question-copy"><span className="bb-category-tag">{categoryNames[question.category]} <b>✦</b> {question.difficulty.toLowerCase()}</span><p className="bb-question-instruction">Complete the familiar line</p><h2 className="bb-hindi" lang={question.language}>{question.text}</h2><span className="bb-gold-rule">✦</span></div>
          <div className="bb-options">{question.options.map((option, i) => <button key={option.id} className={`bb-option ${selectedOptionId === option.id ? "chosen" : ""} ${reveal && question.correctOptionId === option.id ? "correct" : ""} ${reveal && selectedOptionId === option.id && question.correctOptionId !== option.id ? "incorrect" : ""}`} disabled={!canAnswer} onClick={() => answer(option.id)}><span>{String.fromCharCode(65 + i)}</span><strong className="bb-hindi" lang={question.language}>{option.text}</strong>{reveal && question.correctOptionId === option.id && <Check size={19}/>}</button>)}</div>
          {reveal ? <div className="bb-reveal" aria-live="polite"><strong>{winner ? `${winner.name} found it first! +100 points` : "Time’s up — no points this question."}</strong><p>{question.explanation}</p>{question.sourceReference && <a href={question.sourceReference} target="_blank" rel="noreferrer">{question.sourceTitle} · Source & attribution ↗</a>}<small>{question.sourceAuthor} · {question.rightsStatus === "CC_BY_SA_4_0" ? "CC BY-SA 4.0" : question.rightsStatus}</small></div> : <p className="bb-answer-status" aria-live="polite">{selectedOptionId ? "Answer locked. Waiting for the first correct answer or the timer." : state.round === 3 && !state.contenders.includes(me.id) ? "You’re watching the tied leaders compete." : seconds === 0 ? "Waiting for the server to close this question…" : "Choose carefully. One answer per question. First correct answer wins."}</p>}
        </motion.section></AnimatePresence>}
      </div><Leaderboard state={state} me={me.id}/></div>
    </>}
    <p className="bb-fair-play"><Radio size={12}/> Server-verified scores · First correct answer received wins · Network latency can affect order</p>
  </main>;
}

function Results({ state, me, isHost, connected, again, share }: { state: GameView; me: Player; isHost: boolean; connected: boolean; again: () => void; share: () => void }) {
  const winners = state.players.filter(p => state.winners.includes(p.id));
  return <section className="bb-results"><p className="bb-eyebrow">TWO ROUNDS. ONE UNFORGETTABLE CIRCLE.</p><div className="bb-trophy"><Avatar kind="lotus" size={87}/></div><h1>{winners.length > 1 ? "SHARED GLORY!" : "BHAKTI CHAMPION!"}</h1><p className="bb-winner-name">{winners.map(p => p.name).join(" & ")}</p><p>{state.winners.includes(me.id) ? "That was your moment. Savour it — and share the joy." : `You finished #${me.rank} with ${me.score} points. There’s always another round.`}</p><div className="bb-podium">{state.players.slice(0, 3).map((p, i) => <div key={p.id} className={`bb-podium-place place-${i}`}><Avatar kind={p.avatar} size={52}/><strong>{p.name}</strong><span>#{p.rank}</span><b>{p.score}<small>POINTS</small></b></div>)}</div><div className="bb-result-table"><h2>EVERY PLAYER, EVERY POINT</h2><table><thead><tr><th>Rank</th><th>Player</th><th>Correct / won</th><th>Score</th></tr></thead><tbody>{state.players.map(p => <tr key={p.id}><td>#{p.rank}</td><th scope="row">{p.name}{p.id === me.id ? " (you)" : ""}</th><td>{p.correctAnswers} / {p.questionsWon}</td><td>{p.score}</td></tr>)}</tbody></table></div><div className="bb-actions">{isHost ? <><button className="button primary" disabled={!connected || !state.resultsSaved} onClick={again}>PLAY AGAIN <ArrowRight size={18}/></button><button className="button outline" disabled={!connected || !state.resultsSaved} onClick={again}>RETURN TO LOBBY</button></> : <p>Your host can bring everyone back to the lobby for another game.</p>}<button className="button outline" onClick={share}><Share2 size={17}/> SHARE RESULTS</button></div><p className="bb-form-note">{state.resultsSaved ? "Final scores and accepted answers saved." : "Saving your results… Please keep this room open."}</p><Leaderboard state={state} me={me.id}/></section>;
}
