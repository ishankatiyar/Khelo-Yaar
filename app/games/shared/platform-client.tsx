"use client";
import { useEffect, useRef, useState, type FormEvent } from "react";
import { usePathname } from "next/navigation";
import { AlertTriangle, Megaphone, MessageSquareWarning, Wrench, X } from "lucide-react";
import { apiBase } from "./platform-api";
import { flush, sessionId, track } from "./analytics";
import { gameTypeFromPath, usePlatformStatus } from "./platform-status";
import { getReportContext, type ReportContext } from "./report-context";

const SESSION_NAMESPACES: Record<string, string> = { "bhajan-battle": "bhajan", "dots-and-boxes": "dots", "maths-mayhem": "maths", "rapid-fire": "rapidfire" };
const OPENED = "khelo:invites-opened";

/** Page-view, heartbeat and invitation instrumentation. Renders nothing; disabled on admin pages. */
export function AnalyticsTracker() {
  const pathname = usePathname();
  const first = useRef(true);
  useEffect(() => {
    if (pathname.startsWith("/admin")) return;
    const params = new URLSearchParams(window.location.search);
    const isNewSession = (() => { try { return !sessionStorage.getItem("khelo:analytics-session"); } catch { return false; } })();
    sessionId();
    if (first.current) {
      first.current = false;
      if (isNewSession) track("SESSION_STARTED", { referrer: document.referrer, utmSource: params.get("utm_source") ?? undefined, utmMedium: params.get("utm_medium") ?? undefined });
    }
    track("PAGE_VIEWED", { referrer: document.referrer, utmSource: params.get("utm_source") ?? undefined, utmMedium: params.get("utm_medium") ?? undefined });
    const gameType = gameTypeFromPath(pathname);
    const room = pathname.match(/^\/games\/([a-z-]+)\/room\/([A-Z2-9]{6})$/);
    if (gameType && /^\/games\/[a-z-]+\/?$/.test(pathname)) track("GAME_PAGE_VIEWED", { gameType });
    // An invitation is a room link (or ?code=) opened by a tab that holds no seat in that room.
    const code = room?.[2] ?? params.get("code")?.toUpperCase();
    const slug = room?.[1] ?? pathname.match(/^\/games\/([a-z-]+)/)?.[1];
    if (code && /^[A-Z2-9]{6}$/.test(code) && slug && SESSION_NAMESPACES[slug]) {
      try {
        const seated = sessionStorage.getItem(`${SESSION_NAMESPACES[slug]}:${code}`);
        const opened = JSON.parse(sessionStorage.getItem(OPENED) || "[]") as string[];
        if (!seated && !opened.includes(`${slug}:${code}`)) { opened.push(`${slug}:${code}`); sessionStorage.setItem(OPENED, JSON.stringify(opened.slice(-20))); track("INVITATION_OPENED", { gameType, roomCode: code }); }
      } catch { /* storage unavailable */ }
    }
  }, [pathname]);
  useEffect(() => {
    const beat = window.setInterval(() => { if (document.visibilityState === "visible") track("SESSION_HEARTBEAT"); }, 60_000);
    const leave = () => { if (document.visibilityState === "hidden") flush(true); };
    // A seat saved after an invitation was opened in this tab is a converted invitation.
    const joined = () => {
      try {
        const opened = JSON.parse(sessionStorage.getItem(OPENED) || "[]") as string[];
        const remaining = opened.filter(entry => { const [slug, code] = entry.split(":"); if (sessionStorage.getItem(`${SESSION_NAMESPACES[slug]}:${code}`)) { track("INVITATION_JOINED", { gameType: gameTypeFromPath(`/games/${slug}`), roomCode: code }); return false; } return true; });
        sessionStorage.setItem(OPENED, JSON.stringify(remaining));
      } catch { /* storage unavailable */ }
    };
    const events = Object.values(SESSION_NAMESPACES).map(ns => `${ns}-session`);
    events.forEach(e => window.addEventListener(e, joined));
    document.addEventListener("visibilitychange", leave);
    window.addEventListener("pagehide", () => flush(true));
    return () => { window.clearInterval(beat); document.removeEventListener("visibilitychange", leave); events.forEach(e => window.removeEventListener(e, joined)); };
  }, []);
  return null;
}

/** Maintenance notices and live announcements. Content is rendered as plain text only. */
export function PlatformNotice() {
  const pathname = usePathname();
  const status = usePlatformStatus();
  const [dismissed, setDismissed] = useState<string[]>([]);
  useEffect(() => { try { const saved = JSON.parse(localStorage.getItem("khelo:dismissed-announcements") || "[]"); if (Array.isArray(saved)) Promise.resolve().then(() => setDismissed(saved)); } catch { /* storage unavailable */ } }, []);
  if (!status || pathname.startsWith("/admin")) return null;
  const gameType = gameTypeFromPath(pathname);
  const game = gameType ? status.games.find(g => g.type === gameType) : null;
  const gameNotice = game && game.status !== "ENABLED" ? game.status === "MAINTENANCE" ? game.message || `${game.name} is under maintenance. Matches already in progress can finish.` : game.status === "COMING_SOON" ? `${game.name} is coming soon.` : `${game.name} is temporarily unavailable.` : null;
  const announcements = status.announcements.filter(a => !dismissed.includes(a.id) && (!a.targetGame || a.targetGame === gameType));
  function dismiss(id: string) { const next = [...dismissed, id].slice(-50); setDismissed(next); try { localStorage.setItem("khelo:dismissed-announcements", JSON.stringify(next)); } catch { /* storage unavailable */ } }
  if (!status.maintenance && !gameNotice && !announcements.length) return null;
  return <div className="platform-notices">
    {status.maintenance && <div className="platform-notice maintenance" role="alert"><Wrench size={18} aria-hidden /><p><strong>Maintenance</strong>{status.maintenanceMessage}</p></div>}
    {!status.maintenance && gameNotice && <div className="platform-notice maintenance" role="alert"><AlertTriangle size={18} aria-hidden /><p><strong>Heads up</strong>{gameNotice}</p></div>}
    {announcements.slice(0, 2).map(a => <div key={a.id} className={`platform-notice ${a.priority === "CRITICAL" || a.priority === "HIGH" ? "important" : ""}`} role="status">
      <Megaphone size={18} aria-hidden /><p><strong>{a.title}</strong>{a.message}</p>
      <button onClick={() => dismiss(a.id)} aria-label={`Dismiss announcement: ${a.title}`}><X size={16} /></button></div>)}
  </div>;
}

const REPORT_TYPES: [string, string, (c: ReportContext | null) => boolean][] = [
  ["GAMEPLAY_BUG", "Something broke in the game", () => true],
  ["INCORRECT_QUESTION", "This question's answer is wrong", c => !!c?.questionId],
  ["AMBIGUOUS_QUESTION", "This question is confusing", c => !!c?.questionId],
  ["OFFENSIVE_NAME", "A player's name is offensive", c => !!c && c.players.length > 1],
  ["ABUSIVE_BEHAVIOUR", "A player is being abusive", c => !!c && c.players.length > 1],
  ["CONNECTION_PROBLEM", "Connection problems", () => true],
  ["UI_ISSUE", "Something looks wrong", () => true],
  ["GAME_SUGGESTION", "Suggest a game or feature", () => true],
  ["GENERAL_FEEDBACK", "General feedback", () => true],
];

/** Feedback & reporting dialog available on every public page (when enabled by the administrator). */
export function FeedbackButton() {
  const pathname = usePathname();
  const status = usePlatformStatus(300_000);
  const dialog = useRef<HTMLDialogElement>(null);
  const [context, setContext] = useState<ReportContext | null>(null), [type, setType] = useState("GAMEPLAY_BUG"), [description, setDescription] = useState(""), [playerId, setPlayerId] = useState("");
  const [state, setState] = useState<"idle" | "sending" | "sent">("idle"), [error, setError] = useState("");
  if (pathname.startsWith("/admin") || (status && !status.feedbackEnabled)) return null;
  function open() {
    const c = getReportContext();
    setContext(c && pathname.includes(c.roomCode) ? c : null); setType("GAMEPLAY_BUG"); setDescription(""); setPlayerId(""); setState("idle"); setError("");
    dialog.current?.showModal();
  }
  async function submit(e: FormEvent) {
    e.preventDefault();
    if (description.trim().length < 5) { setError("Tell us a little more (at least 5 characters)."); return; }
    setState("sending"); setError("");
    let token: string | null = null;
    try { const g = JSON.parse(localStorage.getItem("khelo:guest") || "null"); if (g?.server === apiBase() && Date.parse(g.expiresAt) > Date.now()) token = g.token; } catch { /* no identity */ }
    const questionReport = type.endsWith("_QUESTION"), playerReport = type === "OFFENSIVE_NAME" || type === "ABUSIVE_BEHAVIOUR";
    const body = { type, description: description.trim(), gameType: context?.gameType ?? gameTypeFromPath(pathname), roomCode: context?.roomCode, matchId: context?.matchId ?? undefined,
      questionId: questionReport ? context?.questionId : undefined, playerId: playerReport ? playerId || undefined : undefined };
    try {
      const r = await fetch(`${apiBase()}/api/v1/reports`, { method: "POST", headers: { "Content-Type": "application/json", ...(token ? { "X-Guest-Token": token } : {}) }, body: JSON.stringify(body), signal: AbortSignal.timeout(10000) });
      if (!r.ok) { const j = await r.json().catch(() => ({})); throw new Error(j.message || "Could not send your report."); }
      setState("sent");
    } catch (err) { setError(err instanceof Error ? err.message : "Could not send your report."); setState("idle"); }
  }
  const options = REPORT_TYPES.filter(([, , show]) => show(context));
  const others = context?.players.filter(p => p.id !== context.selfId) ?? [];
  return <>
    <button className="feedback-button" onClick={open} aria-haspopup="dialog"><MessageSquareWarning size={15} aria-hidden /><span>Report a Bug</span></button>
    <dialog ref={dialog} className="feedback-dialog" aria-labelledby="feedback-title" onClick={e => { if (e.target === dialog.current) dialog.current?.close(); }}>
      <div className="feedback-inner">
        <button className="feedback-close" onClick={() => dialog.current?.close()} aria-label="Close"><X size={18} /></button>
        <h2 id="feedback-title">{state === "sent" ? "THANKS, YAAR!" : "REPORT OR SUGGEST"}</h2>
        {state === "sent" ? <><p>We received your report. Thank you for helping keep Khelo Yaar fun and fair.</p><button className="button primary" onClick={() => dialog.current?.close()}>CLOSE</button></>
          : <form onSubmit={submit}>
            {context && <p className="feedback-context">About room <strong>{context.roomCode}</strong>{context.questionText ? <> · question: “{context.questionText.length > 70 ? context.questionText.slice(0, 70) + "…" : context.questionText}”</> : null}</p>}
            <label>WHAT&apos;S UP?<select value={type} onChange={e => setType(e.target.value)}>{options.map(([v, l]) => <option key={v} value={v}>{l}</option>)}</select></label>
            {(type === "OFFENSIVE_NAME" || type === "ABUSIVE_BEHAVIOUR") && <label>WHICH PLAYER?<select value={playerId} onChange={e => setPlayerId(e.target.value)} required><option value="">Choose a player</option>{others.map(p => <option key={p.id} value={p.id}>{p.name}</option>)}</select></label>}
            <label>DETAILS<textarea value={description} onChange={e => setDescription(e.target.value)} maxLength={2000} rows={4} required placeholder="What happened? Please don't include personal information." /></label>
            {error && <p className="form-error" role="alert">{error}</p>}
            <button className="button primary" disabled={state === "sending"}>{state === "sending" ? "SENDING…" : "SEND"}</button>
            <p className="feedback-fine">No account needed. We store your report and the room it refers to — nothing else.</p>
          </form>}
      </div>
    </dialog>
  </>;
}
