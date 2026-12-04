"use client";
import { apiBase } from "./platform-api";

/**
 * Lightweight, first-party analytics for interactions only the browser can observe (page views, invitations,
 * visit duration). Gameplay statistics are recorded by the server, never from here. No cookies, no third parties,
 * no personal data: a random per-tab session id, the route template, and the referring site's host.
 */
type ClientEvent = { id: string; type: string; path?: string; gameType?: string | null; roomCode?: string | null; referrer?: string; utmSource?: string; utmMedium?: string };
const queue: ClientEvent[] = [];
let timer: number | null = null;

function uuid() { return crypto.randomUUID ? crypto.randomUUID() : Array.from(crypto.getRandomValues(new Uint8Array(16)), b => b.toString(16).padStart(2, "0")).join(""); }
export function sessionId() {
  try {
    let id = sessionStorage.getItem("khelo:analytics-session");
    if (!id) { id = uuid(); sessionStorage.setItem("khelo:analytics-session", id); }
    return id;
  } catch { return "ephemeral-" + uuid().slice(0, 12); }
}
function guestToken() {
  try { const g = JSON.parse(localStorage.getItem("khelo:guest") || "null") as { token?: string; server?: string; expiresAt?: string } | null; return g?.token && g.server === apiBase() && Date.parse(g.expiresAt ?? "") > Date.now() ? g.token : null; } catch { return null; }
}
function enabled() { return typeof window !== "undefined" && navigator.doNotTrack !== "1" && !window.location.pathname.startsWith("/admin"); }

export function track(type: string, data: Omit<ClientEvent, "id" | "type"> = {}) {
  if (!enabled()) return;
  queue.push({ id: uuid(), type, path: window.location.pathname, ...data });
  if (queue.length >= 10) flush();
  else if (timer === null) timer = window.setTimeout(flush, 4000);
}

export function flush(beacon = false) {
  if (timer !== null) { window.clearTimeout(timer); timer = null; }
  if (!queue.length) return;
  const events = queue.splice(0, 20);
  const body = JSON.stringify({ sessionId: sessionId(), events });
  const token = guestToken();
  // keepalive lets the final batch survive page unload; headers keep the identity out of the URL.
  fetch(`${apiBase()}/api/v1/analytics/events`, { method: "POST", keepalive: beacon, headers: { "Content-Type": "application/json", ...(token ? { "X-Guest-Token": token } : {}) }, body }).catch(() => { /* analytics must never affect play */ });
  if (queue.length) flush(beacon);
}
