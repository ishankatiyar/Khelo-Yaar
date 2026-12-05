"use client";
import { useEffect, useState } from "react";
import { apiBase } from "./platform-api";

/** Public platform status: availability, maintenance, announcements and admin-configured room defaults. */
export type PublicGame = { type: string; name: string; slug: string; status: "ENABLED" | "DISABLED" | "MAINTENANCE" | "COMING_SOON"; featured: boolean; displayOrder: number; message: string | null; defaults: Record<string, unknown> };
export type PublicAnnouncement = { id: string; title: string; message: string; type: string; priority: string; targetGame: string | null; startsAt: string; expiresAt: string | null };
export type PlatformStatus = { serverTime: string; maintenance: boolean; maintenanceMessage: string | null; feedbackEnabled: boolean; games: PublicGame[]; announcements: PublicAnnouncement[] };

let cached: { at: number; value: Promise<PlatformStatus | null> } | null = null;
export function loadPlatformStatus(maxAgeMs = 60_000) {
  if (cached && Date.now() - cached.at < maxAgeMs) return cached.value;
  const value = fetch(`${apiBase()}/api/v1/platform/status`, { cache: "no-store", signal: AbortSignal.timeout(8000) })
    .then(r => r.ok ? r.json() as Promise<PlatformStatus> : null).catch(() => null);
  cached = { at: Date.now(), value };
  return value;
}

export function usePlatformStatus(refreshMs = 120_000) {
  const [status, setStatus] = useState<PlatformStatus | null>(null);
  useEffect(() => {
    let active = true;
    const load = () => loadPlatformStatus(refreshMs / 2).then(s => { if (active && s) setStatus(s); });
    load();
    const id = window.setInterval(() => { if (document.visibilityState === "visible") load(); }, refreshMs);
    return () => { active = false; window.clearInterval(id); };
  }, [refreshMs]);
  return status;
}

export const SLUG_TO_TYPE: Record<string, string> = { "code-breaker":"CODE_BREAKER", "rapid-fire": "RAPID_FIRE", "maths-mayhem": "MATHS_MAYHEM", "dots-and-boxes": "DOTS_AND_BOXES", "bhajan-battle": "BHAJAN_BATTLE" };
export function gameTypeFromPath(path: string) { const slug = path.match(/^\/games\/([a-z-]+)/)?.[1]; return slug ? SLUG_TO_TYPE[slug] ?? null : null; }

/** Calls {@code apply} once with the admin-configured defaults for a game (if the status endpoint is reachable). */
export function usePlatformDefaults(gameType: string, apply: (defaults: Record<string, unknown>) => void) {
  useEffect(() => {
    let active = true;
    loadPlatformStatus().then(s => { const g = s?.games.find(x => x.type === gameType); if (active && g) apply(g.defaults); });
    return () => { active = false; };
    // Applied once per mount; later changes must not overwrite what the host has already chosen.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [gameType]);
}

/** Picks a default only if this form offers it. */
export function offered<T>(value: unknown, options: readonly T[], fallback: T): T {
  return options.includes(value as T) ? value as T : fallback;
}
