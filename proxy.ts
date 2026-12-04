import { NextResponse, type NextRequest } from "next/server";

/**
 * Admin pages only. This is an optimistic redirect for signed-out visitors and adds no-index/no-store headers;
 * it is NOT the security boundary. Every admin API call is authenticated by the backend (Spring Security).
 */
export function proxy(request: NextRequest) {
  const { pathname, search } = request.nextUrl;
  const signedIn = request.cookies.has("ky_admin_session");
  if (pathname !== "/admin/login" && !signedIn) {
    const url = new URL("/admin/login", request.url);
    if (pathname !== "/admin") url.searchParams.set("next", pathname + search);
    return NextResponse.redirect(url);
  }
  const response = NextResponse.next();
  response.headers.set("X-Robots-Tag", "noindex, nofollow");
  response.headers.set("Cache-Control", "no-store");
  response.headers.set("X-Frame-Options", "DENY");
  response.headers.set("Referrer-Policy", "same-origin");
  return response;
}

export const config = { matcher: ["/admin", "/admin/:path*"] };
