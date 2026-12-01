import { apiBase, ApiError, socketUrl } from "../../bhajan-battle/lib/api";
import type { Guest, Registration } from "./types";
export { socketUrl, ApiError };
export async function request<T>(path: string, method = "GET", body?: unknown, token?: string): Promise<T> {
  let response: Response;
  try {
    response = await fetch(`${apiBase()}/api/v1/dots-and-boxes${path}`, {
      method, headers: { "Content-Type": "application/json", ...(token ? { Authorization: `Bearer ${token}` } : {}) },
      ...(body === undefined ? {} : { body: JSON.stringify(body) }), signal: AbortSignal.timeout(12000), cache: "no-store",
    });
  } catch { throw new ApiError("OFFLINE", "The game server is unavailable. Check your connection and try again.", 0); }
  if (!response.ok) { const error = await response.json().catch(() => ({})); throw new ApiError(error.code || "REQUEST_FAILED", error.message || "That action could not be completed.", response.status); }
  return response.status === 204 ? undefined as T : response.json();
}
export function saveGuest(registration: Registration) {
  const guest: Guest = { token: registration.token, playerId: registration.playerId, expiresAt: registration.expiresAt, roomCode: registration.state.roomCode };
  sessionStorage.setItem(`dots:${guest.roomCode}`, JSON.stringify(guest)); window.dispatchEvent(new Event("dots-session"));
}
export function loadGuest(code: string): Guest | null {
  try { const value = JSON.parse(sessionStorage.getItem(`dots:${code}`) || "null") as Guest | null; return value?.roomCode === code && value.token && Date.parse(value.expiresAt) > Date.now() ? value : null; } catch { return null; }
}
export function moveId() {
  const bytes = crypto.getRandomValues(new Uint8Array(16)); bytes[6] = (bytes[6] & 15) | 64; bytes[8] = (bytes[8] & 63) | 128;
  const hex = Array.from(bytes, n => n.toString(16).padStart(2, "0")).join("");
  return `${hex.slice(0,8)}-${hex.slice(8,12)}-${hex.slice(12,16)}-${hex.slice(16,20)}-${hex.slice(20)}`;
}
