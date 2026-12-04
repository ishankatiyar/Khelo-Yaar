import { request as gameRequest } from "../../bhajan-battle/lib/api";
import type { Guest, Registration } from "./types";
export { socketUrl, ApiError } from "../../shared/platform-api";
export function request<T>(path: string, method = "GET", body?: unknown, token?: string): Promise<T> {
  return gameRequest<T>(path, method, body, token, "ultimate-tic-tac-toe");
}
export function saveGuest(registration: Registration) {
  const guest: Guest = { token: registration.token, playerId: registration.playerId, expiresAt: registration.expiresAt, roomCode: registration.state.roomCode };
  sessionStorage.setItem(`uttt:${guest.roomCode}`, JSON.stringify(guest)); window.dispatchEvent(new Event("uttt-session"));
}
export function loadGuest(code: string): Guest | null {
  try { const value = JSON.parse(sessionStorage.getItem(`uttt:${code}`) || "null") as Guest | null; return value?.roomCode === code && value.token && Date.parse(value.expiresAt) > Date.now() ? value : null; } catch { return null; }
}
export function moveId() {
  const bytes = crypto.getRandomValues(new Uint8Array(16)); bytes[6] = (bytes[6] & 15) | 64; bytes[8] = (bytes[8] & 63) | 128;
  const hex = Array.from(bytes, n => n.toString(16).padStart(2, "0")).join("");
  return `${hex.slice(0,8)}-${hex.slice(8,12)}-${hex.slice(12,16)}-${hex.slice(16,20)}-${hex.slice(20)}`;
}
