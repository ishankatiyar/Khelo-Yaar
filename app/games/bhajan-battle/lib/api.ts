import type { Guest, Registration } from "./types";

import { platformRequest } from "../../shared/platform-api";
export { apiBase, socketUrl, ApiError } from "../../shared/platform-api";
export function request<T>(path: string, method = "GET", body?: unknown, token?: string, game = "bhajan-battle"): Promise<T> {
  return platformRequest<T>(`/api/v1/${game}${path}`, method, body, token, method === "POST" && (path === "/rooms" || path.endsWith("/join")));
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
