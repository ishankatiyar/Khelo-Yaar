"use client";
import { useCallback, useEffect, useState, type ReactNode } from "react";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { Activity, ChartLine, Flag, Gamepad2, History, LayoutDashboard, LogOut, Megaphone, Menu, PanelLeftClose, PanelLeftOpen, Radio, ScrollText, Settings, ShieldCheck, Users, Wallet } from "lucide-react";
import { adminFetch, useAdminQuery } from "../lib/api";
import { AdminProvider, useAdmin, type Me } from "../components/admin-context";
import { Loading } from "../components/ui";

const NAV: { group: string; items: { href: string; label: string; icon: typeof Activity; badge?: "reports" }[] }[] = [
  { group: "Overview", items: [{ href: "/admin", label: "Dashboard", icon: LayoutDashboard }, { href: "/admin/analytics", label: "Analytics", icon: ChartLine }] },
  { group: "Game management", items: [{ href: "/admin/games", label: "Games", icon: Gamepad2 }, { href: "/admin/rooms", label: "Live Rooms", icon: Radio }, { href: "/admin/matches", label: "Match History", icon: History }] },
  { group: "Player management", items: [{ href: "/admin/players", label: "Players", icon: Users }, { href: "/admin/reports", label: "Reports & Feedback", icon: Flag, badge: "reports" }] },
  { group: "Business", items: [{ href: "/admin/revenue", label: "Revenue & Ads", icon: Wallet }, { href: "/admin/announcements", label: "Announcements", icon: Megaphone }] },
  { group: "System", items: [{ href: "/admin/system", label: "System Health", icon: Activity }, { href: "/admin/audit-logs", label: "Audit Logs", icon: ScrollText }, { href: "/admin/settings", label: "Settings", icon: Settings }] },
];

export default function ConsoleLayout({ children }: { children: ReactNode }) {
  const router = useRouter();
  const [me, setMe] = useState<Me | null>(null), [tz, setTz] = useState("Asia/Kolkata");
  const toLogin = useCallback(() => router.replace(`/admin/login?next=${encodeURIComponent(window.location.pathname + window.location.search)}`), [router]);
  useEffect(() => {
    let active = true;
    Promise.all([adminFetch<Me>("/auth/me"), adminFetch<{ settings: { displayTimezone: string } }>("/settings")])
      .then(([user, s]) => { if (active) { setTz(s.settings.displayTimezone); setMe(user); } })
      .catch(() => { if (active) toLogin(); });
    window.addEventListener("admin-unauthorized", toLogin);
    return () => { active = false; window.removeEventListener("admin-unauthorized", toLogin); };
  }, [toLogin]);
  if (!me) return <div className="a-login" aria-busy="true"><div style={{ width: 280 }}><Loading rows={3} /><p className="a-faint" style={{ textAlign: "center" }}>Verifying your session…</p></div></div>;
  return <AdminProvider me={me} defaultTimezone={tz}><Shell>{children}</Shell></AdminProvider>;
}

function Shell({ children }: { children: ReactNode }) {
  const pathname = usePathname();
  const router = useRouter();
  const { me, timezone, setTimezone, toast } = useAdmin();
  const [collapsed, setCollapsed] = useState(false), [mobileOpen, setMobileOpen] = useState(false);
  const health = useAdminQuery<{ status: string; database: boolean; recentErrors: number }>("/system/health", 30000);
  const reports = useAdminQuery<Record<string, number>>("/reports/summary", 60000);
  useEffect(() => { try { Promise.resolve().then(() => setCollapsed(localStorage.getItem("ky-admin-collapsed") === "1")); } catch { /* storage unavailable */ } }, []);
  useEffect(() => { Promise.resolve().then(() => setMobileOpen(false)); }, [pathname]);
  function toggle() { setCollapsed(c => { try { localStorage.setItem("ky-admin-collapsed", c ? "0" : "1"); } catch { /* storage unavailable */ } return !c; }); }
  async function logout() {
    try { await adminFetch("/auth/logout", { method: "POST" }); } catch { toast("Signed out locally; the server could not be reached.", "bad"); }
    router.replace("/admin/login");
  }
  const h = health.data;
  const healthTone = !h ? "" : h.status === "UP" && h.database ? (h.recentErrors > 0 ? "warn" : "ok") : "bad";
  const openReports = reports.data ? (reports.data.OPEN ?? 0) + (reports.data.IN_PROGRESS ?? 0) : 0;
  const active = (href: string) => href === "/admin" ? pathname === "/admin" : pathname.startsWith(href);

  return <div className={`a-shell ${collapsed ? "collapsed" : ""} ${mobileOpen ? "mobile-open" : ""}`}>
    <a href="#admin-main" className="a-sr" style={{ position: "absolute" }}>Skip to content</a>
    <aside className="a-sidebar" aria-label="Admin navigation">
      <div className="a-brand"><span className="a-brand-mark"><ShieldCheck size={18} /></span><span className="a-brand-text"><strong>KHELO <span>YAAR</span></strong><small>Admin console</small></span></div>
      <nav className="a-nav">{NAV.map(g => <div className="a-nav-group" key={g.group}><p>{g.group}</p>
        {g.items.map(i => <Link key={i.href} href={i.href} aria-current={active(i.href) ? "page" : undefined} title={collapsed ? i.label : undefined}>
          <i.icon size={18} aria-hidden /><span>{i.label}</span>{i.badge === "reports" && openReports > 0 && <span className="a-nav-badge" aria-label={`${openReports} open`}>{openReports}</span>}</Link>)}
      </div>)}</nav>
      <div className="a-profile">
        <span className="a-avatar" aria-hidden>{me.username.slice(0, 1).toUpperCase()}</span>
        <span className="a-profile-text"><strong>{me.username}</strong><small>Administrator{me.totpEnabled ? " · 2FA on" : ""}</small></span>
        <button className="a-icon-btn" onClick={logout} aria-label="Sign out" title="Sign out"><LogOut size={16} /></button>
      </div>
    </aside>
    {mobileOpen && <div className="a-scrim" onClick={() => setMobileOpen(false)} aria-hidden />}
    <div className="a-main">
      <header className="a-topbar">
        <button className="a-icon-btn a-mobile-only" onClick={() => setMobileOpen(true)} aria-label="Open navigation"><Menu size={18} /></button>
        <button className="a-icon-btn a-desktop-only" onClick={toggle} aria-label={collapsed ? "Expand sidebar" : "Collapse sidebar"} aria-pressed={collapsed}>{collapsed ? <PanelLeftOpen size={17} /> : <PanelLeftClose size={17} />}</button>
        <span className="a-spacer" />
        <Link href="/admin/system" className="a-health-pill" style={{ textDecoration: "none" }}><span className={`a-dot ${healthTone}`} /><span className="a-health-text">{!h ? "Checking health…" : healthTone === "ok" ? "All systems normal" : healthTone === "warn" ? `${h.recentErrors} errors in 24h` : "Degraded"}</span></Link>
        <label className="a-field" style={{ flexDirection: "row", alignItems: "center" }}><span className="a-sr">Display timezone</span>
          <select className="a-select" value={timezone} onChange={e => setTimezone(e.target.value)} aria-label="Display timezone" style={{ maxWidth: 170 }}>
            {["Asia/Kolkata", "UTC", "Asia/Dubai", "Asia/Singapore", "Europe/London", "America/New_York", "America/Los_Angeles", "Australia/Sydney"].map(z => <option key={z}>{z}</option>)}
          </select></label>
      </header>
      <main id="admin-main" className="a-content">{children}</main>
    </div>
  </div>;
}
