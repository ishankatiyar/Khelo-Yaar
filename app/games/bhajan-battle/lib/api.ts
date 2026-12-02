import type { Guest, Registration } from "./types";

export function apiBase() {
  return process.env.NEXT_PUBLIC_BATTLE_API_URL || `${window.location.protocol}//${window.location.hostname}:8080`;
}
export function socketUrl() {
  return process.env.NEXT_PUBLIC_BATTLE_WS_URL || apiBase().replace(/^http/, "ws") + "/ws";
}
export class ApiError extends Error {
  constructor(public code: string, message: string, public status: number) { super(message); }
}
export async function request<T>(path: string, method = "GET", body?: unknown, token?: string, game = "bhajan-battle"): Promise<T> {
  let response: Response;
  try {
    response = await fetch(`${apiBase()}/api/v1/${game}${path}`, {
      method, headers: { "Content-Type": "application/json", ...(token ? { Authorization: `Bearer ${token}` } : {}) },
      ...(body !== undefined ? { body: JSON.stringify(body) } : {}), signal: AbortSignal.timeout(12000), cache: "no-store",
    });
  } catch { throw new ApiError("OFFLINE", "The game server is unavailable. Check your connection and try again.", 0); }
  if (!response.ok) {
    const error = await response.json().catch(() => ({}));
    throw new ApiError(error.code || "REQUEST_FAILED", error.message || "Could not complete that request.", response.status);
  }
  return response.status === 204 ? undefined as T : response.json();
}
export function saveGuest(registration: Registration, namespace = "bhajan"): Guest {
  const guest = { token: registration.token, playerId: registration.playerId, expiresAt: registration.expiresAt, roomCode: registration.state.roomCode };
  sessionStorage.setItem(`${namespace}:${guest.roomCode}`, JSON.stringify(guest));
  window.dispatchEvent(new Event(`${namespace}-session`));
  return guest;
}
export function loadGuest(code: string, namespace = "bhajan"): Guest | null {
  try {
    const guest = JSON.parse(sessionStorage.getItem(`${namespace}:${code}`) || "null") as Guest | null;
    if (!guest || !guest.token || guest.roomCode !== code || Date.parse(guest.expiresAt) <= Date.now()) return null;
    return guest;
  } catch { return null; }
}
