"use client";
import { useState, type FormEvent } from "react";
import { KeyRound, Save, ShieldCheck, ShieldOff } from "lucide-react";
import { adminFetch, AdminApiError, useAdminQuery } from "../../lib/api";
import { useAdmin } from "../../components/admin-context";
import { Async, Badge, Banner, Card, PageHeader, Section, Select } from "../../components/ui";
import { dateTime, duration } from "../../lib/format";

type Settings = { maintenanceMode: boolean; maintenanceMessage: string; feedbackEnabled: boolean; announcementsEnabled: boolean; adsEnabled: boolean; reconnectGraceSeconds: number; emptyRoomSeconds: number; roomIdleSeconds: number; maxRoomCapacity: number; analyticsRetentionDays: number; displayTimezone: string };
type Response = { settings: Settings; options: { reconnectGraceSeconds: number[]; emptyRoomSeconds: number[]; roomIdleSeconds: number[]; maxRoomCapacity: number[]; analyticsRetentionDays: number[]; displayTimezone: string[] } };
type Security = { username: string; totpEnabled: boolean; totpPending: boolean; recoveryCodesRemaining: number; lastLoginAt: string | null; passwordChangedAt: string | null; dataKeyConfigured: boolean };

export default function SettingsPage() {
  const s = useAdminQuery<Response>("/settings");
  return <>
    <PageHeader title="Settings" description="Operational settings the platform applies at runtime. Credentials, API keys and environment variables are managed only in the deployment configuration." />
    <Async state={s} rows={10}>{d => <PlatformSettings key={JSON.stringify(d.settings)} data={d} onSaved={s.refresh} />}</Async>
    <Section title="Account security"><AccountSecurity /></Section>
  </>;
}

function PlatformSettings({ data, onSaved }: { data: Response; onSaved: () => void }) {
  const { confirm, toast } = useAdmin();
  const [v, setV] = useState(data.settings), [busy, setBusy] = useState(false);
  const dirty = JSON.stringify(v) !== JSON.stringify(data.settings);
  const set = <K extends keyof Settings>(k: K, value: Settings[K]) => setV(x => ({ ...x, [k]: value }));
  async function save() {
    const enabling = v.maintenanceMode && !data.settings.maintenanceMode;
    const reason = await confirm(enabling
      ? { title: "Enable global maintenance?", description: "New rooms, joins and match starts are refused in every game and players see your maintenance message. Matches already running can finish. The admin console keeps working.", confirmLabel: "Enable maintenance", danger: true, requireReason: true, acknowledgement: "I understand players cannot start new games until I turn this off." }
      : { title: "Save settings?", description: "Changes apply immediately to timers and new rooms; running matches are not interrupted.", confirmLabel: "Save" });
    if (reason === null) return;
    setBusy(true);
    try { await adminFetch("/settings", { method: "PATCH", body: { ...v, reason: reason || undefined, confirmMaintenance: enabling } }); toast("Settings saved."); onSaved(); }
    catch (e) { toast((e as AdminApiError).message, "bad"); } finally { setBusy(false); }
  }
  const o = data.options;
  const toggle = (k: "feedbackEnabled" | "announcementsEnabled" | "adsEnabled", text: string, help: string) =>
    <label className="a-check" style={{ alignItems: "flex-start" }}><input type="checkbox" checked={v[k]} onChange={e => set(k, e.target.checked)} /><span><strong>{text}</strong><br /><span className="a-faint" style={{ fontSize: 12 }}>{help}</span></span></label>;
  return <>
    {data.settings.maintenanceMode && <Banner tone="warn">Global maintenance is ON. New rooms and matches are paused for everyone.</Banner>}
    <div className="a-grid two">
      <Card title="Global maintenance">
        <label className="a-check"><input type="checkbox" checked={v.maintenanceMode} onChange={e => set("maintenanceMode", e.target.checked)} /><strong>Maintenance mode</strong></label>
        <label className="a-field" style={{ marginTop: 12 }}><span>Public message ({v.maintenanceMessage.length}/240)</span><textarea className="a-textarea" maxLength={240} value={v.maintenanceMessage} onChange={e => set("maintenanceMessage", e.target.value)} /></label>
      </Card>
      <Card title="Features">
        <div className="a-grid" style={{ gap: 12 }}>
          {toggle("feedbackEnabled", "Player feedback & reports", "Shows the feedback button and accepts reports.")}
          {toggle("announcementsEnabled", "Announcements", "Shows live announcements on the public site.")}
          {toggle("adsEnabled", "Advertisements", "Global switch for ad placements. This build has no placements, so nothing changes visibly yet.")}
        </div>
      </Card>
      <Card title="Rooms & reconnection" description="Applied to every game at runtime.">
        <div className="a-grid" style={{ gap: 10 }}>
          <Select label="Reconnection grace period" value={String(v.reconnectGraceSeconds)} onChange={x => set("reconnectGraceSeconds", +x)} options={o.reconnectGraceSeconds.map(n => [String(n), duration(n)])} />
          <Select label="Empty-room expiry (no connected players)" value={String(v.emptyRoomSeconds)} onChange={x => set("emptyRoomSeconds", +x)} options={o.emptyRoomSeconds.map(n => [String(n), duration(n)])} />
          <Select label="Idle-room expiry (lobby or finished)" value={String(v.roomIdleSeconds)} onChange={x => set("roomIdleSeconds", +x)} options={o.roomIdleSeconds.map(n => [String(n), duration(n)])} />
          <Select label="Maximum room capacity (all games)" value={String(v.maxRoomCapacity)} onChange={x => set("maxRoomCapacity", +x)} options={o.maxRoomCapacity.map(n => [String(n), `${n} players`])} />
          <p className="a-faint" style={{ margin: 0, fontSize: 12 }}>Empty and idle rooms are checked every few seconds; that check interval is fixed.</p>
        </div>
      </Card>
      <Card title="Data & display">
        <div className="a-grid" style={{ gap: 10 }}>
          <Select label="Analytics retention" value={String(v.analyticsRetentionDays)} onChange={x => set("analyticsRetentionDays", +x)} options={o.analyticsRetentionDays.map(n => [String(n), `${n} days`])} />
          <Select label="Default display timezone" value={v.displayTimezone} onChange={x => set("displayTimezone", x)} options={o.displayTimezone.map(z => [z, z])} />
          <p className="a-faint" style={{ margin: 0, fontSize: 12 }}>Raw analytics events, load samples and long-expired guest identities older than the retention window are deleted daily. The audit log is never deleted.</p>
        </div>
      </Card>
    </div>
    <div className="a-toolbar" style={{ marginTop: 16 }}><button className="a-btn primary" disabled={!dirty || busy} onClick={save}><Save size={15} />Save settings</button>{dirty && <button className="a-btn ghost" onClick={() => setV(data.settings)}>Discard changes</button>}</div>
  </>;
}

function AccountSecurity() {
  const { timezone, toast, confirm } = useAdmin();
  const sec = useAdminQuery<Security>("/auth/security");
  const [current, setCurrent] = useState(""), [next, setNext] = useState(""), [repeat, setRepeat] = useState("");
  const [mfaPassword, setMfaPassword] = useState(""), [enrollment, setEnrollment] = useState<{ secret: string; otpauthUri: string } | null>(null), [code, setCode] = useState("");
  const [codes, setCodes] = useState<string[] | null>(null), [busy, setBusy] = useState(false);
  async function run<T>(f: () => Promise<T>, ok: string) { setBusy(true); try { const r = await f(); toast(ok); sec.refresh(); return r; } catch (e) { toast((e as AdminApiError).message, "bad"); return null; } finally { setBusy(false); } }
  async function changePassword(e: FormEvent) {
    e.preventDefault();
    if (next !== repeat) { toast("The new passwords do not match.", "bad"); return; }
    if (await run(() => adminFetch("/auth/password", { method: "POST", body: { currentPassword: current, newPassword: next } }), "Password changed. Other sessions were signed out.") !== null) { setCurrent(""); setNext(""); setRepeat(""); }
  }
  return <Async state={sec} rows={6}>{s => <div className="a-grid two">
    <Card title="Password" description={s.passwordChangedAt ? `Last changed ${dateTime(s.passwordChangedAt, timezone)}` : undefined}>
      <form className="a-grid" style={{ gap: 10 }} onSubmit={changePassword}>
        <input type="text" autoComplete="username" value={s.username} readOnly hidden />
        <label className="a-field"><span>Current password</span><input className="a-input" type="password" autoComplete="current-password" required value={current} onChange={e => setCurrent(e.target.value)} /></label>
        <label className="a-field"><span>New password (12–128 characters)</span><input className="a-input" type="password" autoComplete="new-password" required minLength={12} maxLength={128} value={next} onChange={e => setNext(e.target.value)} /></label>
        <label className="a-field"><span>Repeat new password</span><input className="a-input" type="password" autoComplete="new-password" required minLength={12} maxLength={128} value={repeat} onChange={e => setRepeat(e.target.value)} /></label>
        <button className="a-btn primary" disabled={busy || !current || next.length < 12}><KeyRound size={15} />Change password</button>
      </form>
    </Card>
    <Card title="Two-factor authentication" description={s.lastLoginAt ? `Last sign-in ${dateTime(s.lastLoginAt, timezone)}` : undefined}>
      {!s.dataKeyConfigured && <Banner tone="warn">Two-factor setup needs ADMIN_DATA_KEY configured on the backend (it encrypts the authenticator secret).</Banner>}
      {s.totpEnabled ? <>
        <p style={{ marginTop: 0 }}><Badge tone="ok"><ShieldCheck size={12} />Enabled</Badge> · {s.recoveryCodesRemaining} recovery codes left</p>
        <form className="a-grid" style={{ gap: 10 }} onSubmit={async e => { e.preventDefault(); const r = await run(() => adminFetch<{ recoveryCodes: string[] }>("/auth/mfa/recovery-codes", { method: "POST", body: { code } }), "New recovery codes generated; the old ones no longer work."); if (r) { setCodes(r.recoveryCodes); setCode(""); } }}>
          <label className="a-field"><span>Authenticator code</span><input className="a-input a-mono" inputMode="numeric" value={code} onChange={e => setCode(e.target.value.replace(/\D/g, "").slice(0, 6))} /></label>
          <div className="a-toolbar"><button className="a-btn" disabled={busy || code.length !== 6}>Regenerate recovery codes</button>
            <button type="button" className="a-btn danger" disabled={busy || code.length !== 6 || !mfaPassword} onClick={async () => { if (await confirm({ title: "Turn off two-factor authentication?", description: "Sign-in will only need your password.", confirmLabel: "Turn off", danger: true }) === null) return; await run(() => adminFetch("/auth/mfa/disable", { method: "POST", body: { password: mfaPassword, code } }), "Two-factor authentication disabled."); setCode(""); setMfaPassword(""); }}><ShieldOff size={15} />Disable</button></div>
          <label className="a-field"><span>Password (needed to disable)</span><input className="a-input" type="password" autoComplete="current-password" value={mfaPassword} onChange={e => setMfaPassword(e.target.value)} /></label>
        </form>
      </> : !enrollment ? <form className="a-grid" style={{ gap: 10 }} onSubmit={async e => { e.preventDefault(); const r = await run(() => adminFetch<{ secret: string; otpauthUri: string }>("/auth/mfa/setup", { method: "POST", body: { password: mfaPassword } }), "Scan or enter the key, then confirm with a code."); if (r) { setEnrollment(r); setMfaPassword(""); } }}>
        <p className="a-muted" style={{ margin: 0 }}>Protect sign-in with a time-based code from an authenticator app.</p>
        <label className="a-field"><span>Confirm your password</span><input className="a-input" type="password" autoComplete="current-password" required value={mfaPassword} onChange={e => setMfaPassword(e.target.value)} /></label>
        <button className="a-btn primary" disabled={busy || !mfaPassword || !s.dataKeyConfigured}><ShieldCheck size={15} />Set up two-factor</button>
      </form> : <form className="a-grid" style={{ gap: 10 }} onSubmit={async e => { e.preventDefault(); const r = await run(() => adminFetch<{ recoveryCodes: string[] }>("/auth/mfa/confirm", { method: "POST", body: { code } }), "Two-factor authentication is on."); if (r) { setCodes(r.recoveryCodes); setEnrollment(null); setCode(""); } }}>
        <p className="a-muted" style={{ margin: 0 }}>In your authenticator app choose “enter a setup key” and type this key (time-based, 6 digits):</p>
        <code className="a-mono" style={{ fontSize: 16, letterSpacing: 2, padding: 10, background: "var(--a-bg)", border: "1px solid var(--a-border)", borderRadius: 6, overflowWrap: "anywhere" }}>{enrollment.secret.match(/.{1,4}/g)?.join(" ")}</code>
        <a className="a-link" href={enrollment.otpauthUri}>Open in an authenticator app on this device</a>
        <label className="a-field"><span>Code from the app</span><input className="a-input a-mono" inputMode="numeric" autoComplete="one-time-code" value={code} onChange={e => setCode(e.target.value.replace(/\D/g, "").slice(0, 6))} /></label>
        <div className="a-toolbar"><button className="a-btn primary" disabled={busy || code.length !== 6}>Confirm</button><button type="button" className="a-btn ghost" onClick={() => setEnrollment(null)}>Cancel</button></div>
      </form>}
      {codes && <div className="a-note" role="alert"><strong>Save these recovery codes now.</strong> Each works once and they will not be shown again.
        <ul className="a-mono" style={{ columns: 2, margin: "8px 0 0", paddingLeft: 18 }}>{codes.map(c => <li key={c}>{c}</li>)}</ul>
        <button className="a-btn small" style={{ marginTop: 8 }} onClick={() => setCodes(null)}>I have saved them</button></div>}
    </Card>
  </div>}</Async>;
}
