import type { NextRequest } from "next/server";

/**
 * Same-origin proxy for the admin API. The browser never talks to the backend's admin endpoints directly, so the
 * HttpOnly session cookie stays first-party (works when frontend and backend are on different hosts) and no CORS
 * is ever granted for admin routes. Server-only configuration:
 *   ADMIN_API_ORIGIN   backend origin reachable from the Next.js server (e.g. http://backend.railway.internal:8080)
 *   ADMIN_PROXY_SECRET shared secret the backend requires (never exposed to the browser)
 */
const FORWARD_REQUEST = ["cookie", "content-type", "x-csrf-token", "user-agent", "accept", "x-request-id"];
const FORWARD_RESPONSE = ["content-type", "cache-control", "retry-after", "x-request-id"];
const SEGMENT = /^[A-Za-z0-9_.-]{1,80}$/;
const MAX_BODY = 64 * 1024;

function backendOrigin() {
  return (process.env.ADMIN_API_ORIGIN || process.env.NEXT_PUBLIC_BATTLE_API_URL || "http://localhost:8080").replace(/\/+$/, "");
}

/** The edge proxy appends the address it saw; the last entry is the one the client cannot forge. */
function clientAddress(request: NextRequest) {
  const forwarded = request.headers.get("x-forwarded-for");
  const last = forwarded?.split(",").map(v => v.trim()).filter(Boolean).pop();
  const candidate = last || request.headers.get("x-real-ip") || "127.0.0.1";
  return /^[0-9A-Fa-f:.]{2,45}$/.test(candidate) ? candidate : "127.0.0.1";
}

function json(status: number, code: string, message: string) {
  return Response.json({ code, message }, { status, headers: { "Cache-Control": "no-store" } });
}

async function forward(request: NextRequest, context: { params: Promise<{ path: string[] }> }) {
  const { path } = await context.params;
  if (!path.length || path.some(s => !SEGMENT.test(s) || s === "." || s === "..")) return json(404, "NOT_FOUND", "Not found.");
  // Defence in depth on top of SameSite=Strict cookies and the CSRF token: state changes must be same-origin.
  if (request.method !== "GET" && request.method !== "HEAD") {
    const origin = request.headers.get("origin");
    if (origin && new URL(origin).host !== request.headers.get("host")) return json(403, "CROSS_ORIGIN", "Cross-origin requests are not allowed.");
  }
  const headers = new Headers();
  for (const name of FORWARD_REQUEST) { const value = request.headers.get(name); if (value) headers.set(name, value); }
  headers.set("X-Admin-Client-IP", clientAddress(request));
  if (process.env.ADMIN_PROXY_SECRET) headers.set("X-Admin-Proxy-Secret", process.env.ADMIN_PROXY_SECRET);
  let body: string | undefined;
  if (!["GET", "HEAD", "DELETE"].includes(request.method)) {
    body = await request.text();
    if (body.length > MAX_BODY) return json(413, "TOO_LARGE", "Request body too large.");
  }
  let upstream: Response;
  try {
    upstream = await fetch(`${backendOrigin()}/api/v1/admin/${path.join("/")}${request.nextUrl.search}`, {
      method: request.method, headers, body, redirect: "manual", cache: "no-store", signal: AbortSignal.timeout(20000),
    });
  } catch {
    return json(502, "BACKEND_UNAVAILABLE", "The game server is unreachable.");
  }
  const out = new Headers({ "Cache-Control": "no-store", "X-Robots-Tag": "noindex" });
  for (const name of FORWARD_RESPONSE) { const value = upstream.headers.get(name); if (value) out.set(name, value); }
  for (const cookie of upstream.headers.getSetCookie()) out.append("Set-Cookie", cookie);
  return new Response(upstream.status === 204 ? null : await upstream.arrayBuffer(), { status: upstream.status, headers: out });
}

export { forward as GET, forward as POST, forward as PATCH, forward as PUT, forward as DELETE };
