"use client";
import { useCallback, useEffect, useState } from "react";

/** All admin traffic goes through the same-origin /admin-api proxy. Credentials live only in HttpOnly cookies. */
export class AdminApiError extends Error {
  constructor(public code: string, message: string, public status: number) { super(message); }
}

const CSRF_COOKIE = "ky_admin_csrf";
function readCookie(name: string) {
  const match = document.cookie.split("; ").find(c => c.startsWith(name + "="));
  return match ? decodeURIComponent(match.slice(name.length + 1)) : null;
}
let csrfLoading: Promise<void> | null = null;
export function ensureCsrf(force = false) {
  if (!force && readCookie(CSRF_COOKIE)) return Promise.resolve();
  csrfLoading ??= fetch("/admin-api/auth/csrf", { credentials: "same-origin", cache: "no-store" }).then(() => undefined).finally(() => { csrfLoading = null; });
  return csrfLoading;
}

export async function adminFetch<T>(path: string, options: { method?: string; body?: unknown; signal?: AbortSignal } = {}, retried = false): Promise<T> {
  const method = options.method ?? "GET";
  if (method !== "GET") await ensureCsrf();
  let response: Response;
  try {
    response = await fetch(`/admin-api${path}`, {
      method, credentials: "same-origin", cache: "no-store", signal: options.signal,
      headers: { "Content-Type": "application/json", ...(method !== "GET" ? { "X-CSRF-Token": readCookie(CSRF_COOKIE) ?? "" } : {}) },
      ...(options.body === undefined ? {} : { body: JSON.stringify(options.body) }),
    });
  } catch (e) {
    if (e instanceof DOMException && e.name === "AbortError") throw e;
    throw new AdminApiError("OFFLINE", "Cannot reach the server. Check your connection.", 0);
  }
  if (response.ok) return (response.status === 204 ? undefined : await response.json()) as T;
  const error = await response.json().catch(() => ({})) as { code?: string; message?: string };
  if (response.status === 403 && error.code === "CSRF_REJECTED" && !retried) { await ensureCsrf(true); return adminFetch<T>(path, options, true); }
  if (response.status === 401 && error.code === "ADMIN_AUTH_REQUIRED") window.dispatchEvent(new Event("admin-unauthorized"));
  throw new AdminApiError(error.code ?? "REQUEST_FAILED", error.message ?? `Request failed (${response.status}).`, response.status);
}

export type QueryState<T> = { data: T | null; error: AdminApiError | null; loading: boolean; updatedAt: Date | null; refresh: () => void };

/**
 * Fetches a path and optionally re-polls it. Polling pauses while the tab is hidden. Responses that arrive after
 * the path changes are discarded.
 */
export function useAdminQuery<T>(path: string | null, refreshMs?: number): QueryState<T> {
  const [state, setState] = useState<{ data: T | null; error: AdminApiError | null; loading: boolean; updatedAt: Date | null; key: string | null }>({ data: null, error: null, loading: !!path, updatedAt: null, key: path });
  const [tick, setTick] = useState(0);
  const refresh = useCallback(() => setTick(t => t + 1), []);
  useEffect(() => {
    if (!path) return;
    let active = true;
    const controller = new AbortController();
    Promise.resolve().then(() => { if (active) setState(s => ({ ...s, loading: true, key: path, ...(s.key !== path ? { data: null, error: null } : {}) })); });
    adminFetch<T>(path, { signal: controller.signal })
      .then(data => { if (active) setState({ data, error: null, loading: false, updatedAt: new Date(), key: path }); })
      .catch(error => { if (active && !(error instanceof DOMException)) setState(s => ({ ...s, error: error as AdminApiError, loading: false, key: path })); });
    return () => { active = false; controller.abort(); };
  }, [path, tick]);
  useEffect(() => {
    if (!refreshMs || !path) return;
    const id = window.setInterval(() => { if (document.visibilityState === "visible") setTick(t => t + 1); }, refreshMs);
    return () => window.clearInterval(id);
  }, [refreshMs, path]);
  return { data: state.key === path ? state.data : null, error: state.key === path ? state.error : null, loading: state.loading, updatedAt: state.updatedAt, refresh };
}

export function query(params: Record<string, string | number | boolean | null | undefined>) {
  const search = new URLSearchParams();
  for (const [k, v] of Object.entries(params)) if (v !== null && v !== undefined && v !== "") search.set(k, String(v));
  const text = search.toString();
  return text ? `?${text}` : "";
}

/** Debounces a fast-changing value (search boxes). */
export function useDebounced<T>(value: T, ms = 300) {
  const [debounced, setDebounced] = useState(value);
  useEffect(() => { const id = window.setTimeout(() => setDebounced(value), ms); return () => window.clearTimeout(id); }, [value, ms]);
  return debounced;
}
