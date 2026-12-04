"use client";
import { createContext, useCallback, useContext, useEffect, useRef, useState, type ReactNode } from "react";
import { AlertTriangle, CheckCircle2, X } from "lucide-react";

export type Me = { username: string; role: "ADMIN"; sessionExpiresAt?: string; idleExpiresAt?: string; totpEnabled: boolean };
type Toast = { id: number; kind: "ok" | "bad"; text: string };
export type ConfirmOptions = { title: string; description: string; confirmLabel: string; danger?: boolean; requireReason?: boolean; reasonLabel?: string; acknowledgement?: string };

type Ctx = {
  me: Me; timezone: string; setTimezone: (tz: string) => void;
  toast: (text: string, kind?: "ok" | "bad") => void;
  /** Resolves to the entered reason ("" when none is required) or null when cancelled. */
  confirm: (options: ConfirmOptions) => Promise<string | null>;
};
const AdminCtx = createContext<Ctx | null>(null);
export function useAdmin() { const ctx = useContext(AdminCtx); if (!ctx) throw new Error("useAdmin outside AdminProvider"); return ctx; }

export function AdminProvider({ me, defaultTimezone, children }: { me: Me; defaultTimezone: string; children: ReactNode }) {
  const [timezone, setTz] = useState(defaultTimezone);
  const [toasts, setToasts] = useState<Toast[]>([]);
  const [pending, setPending] = useState<(ConfirmOptions & { resolve: (v: string | null) => void }) | null>(null);
  const [reason, setReason] = useState(""), [acknowledged, setAcknowledged] = useState(false);
  const dialog = useRef<HTMLDialogElement>(null);
  const counter = useRef(0);

  useEffect(() => { try { const saved = localStorage.getItem("ky-admin-tz"); if (saved) Promise.resolve().then(() => setTz(saved)); } catch { /* storage unavailable */ } }, []);
  const setTimezone = useCallback((tz: string) => { setTz(tz); try { localStorage.setItem("ky-admin-tz", tz); } catch { /* storage unavailable */ } }, []);
  const toast = useCallback((text: string, kind: "ok" | "bad" = "ok") => {
    const id = ++counter.current;
    setToasts(t => [...t, { id, kind, text }]);
    window.setTimeout(() => setToasts(t => t.filter(x => x.id !== id)), kind === "bad" ? 8000 : 4500);
  }, []);
  const confirm = useCallback((options: ConfirmOptions) => new Promise<string | null>(resolve => {
    setReason(""); setAcknowledged(false); setPending({ ...options, resolve });
  }), []);
  useEffect(() => { if (pending && !dialog.current?.open) dialog.current?.showModal(); }, [pending]);
  function close(value: string | null) { pending?.resolve(value); setPending(null); dialog.current?.close(); }
  const reasonOk = !pending?.requireReason || reason.trim().length >= 3;
  const ackOk = !pending?.acknowledgement || acknowledged;

  return <AdminCtx.Provider value={{ me, timezone, setTimezone, toast, confirm }}>
    {children}
    <dialog ref={dialog} className="a-dialog" aria-labelledby="a-confirm-title" onCancel={e => { e.preventDefault(); close(null); }}>
      {pending && <form onSubmit={e => { e.preventDefault(); if (reasonOk && ackOk) close(reason.trim()); }}>
        <div className="a-dialog-body">
          <h2 id="a-confirm-title">{pending.title}</h2>
          <p>{pending.description}</p>
          {pending.requireReason && <label className="a-field"><span>{pending.reasonLabel ?? "Reason (recorded in the audit log)"}</span>
            <textarea className="a-textarea" value={reason} maxLength={500} required minLength={3} autoFocus onChange={e => setReason(e.target.value)} /></label>}
          {pending.acknowledgement && <label className="a-check"><input type="checkbox" checked={acknowledged} onChange={e => setAcknowledged(e.target.checked)} />{pending.acknowledgement}</label>}
        </div>
        <div className="a-dialog-actions">
          <button type="button" className="a-btn ghost" onClick={() => close(null)}>Cancel</button>
          <button type="submit" className={`a-btn ${pending.danger ? "danger" : "primary"}`} disabled={!reasonOk || !ackOk}>{pending.confirmLabel}</button>
        </div>
      </form>}
    </dialog>
    <div className="a-toasts" role="status" aria-live="polite">
      {toasts.map(t => <div key={t.id} className={`a-toast ${t.kind}`}>{t.kind === "ok" ? <CheckCircle2 size={18} /> : <AlertTriangle size={18} />}<span>{t.text}</span>
        <button className="a-icon-btn" style={{ width: 24, height: 24, border: 0 }} aria-label="Dismiss" onClick={() => setToasts(x => x.filter(y => y.id !== t.id))}><X size={14} /></button></div>)}
    </div>
  </AdminCtx.Provider>;
}
