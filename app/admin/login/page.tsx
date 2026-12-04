"use client";
import { useEffect, useRef, useState, type FormEvent } from "react";
import { useRouter } from "next/navigation";
import { KeyRound, LockKeyhole, ShieldCheck } from "lucide-react";
import { adminFetch, AdminApiError, ensureCsrf } from "../lib/api";

/** Single-administrator sign-in. There is deliberately no registration or password-reset form here. */
export default function AdminLogin() {
  const router = useRouter();
  const [username, setUsername] = useState(""), [password, setPassword] = useState("");
  const [step, setStep] = useState<"password" | "mfa">("password"), [useRecovery, setUseRecovery] = useState(false);
  const [code, setCode] = useState(""), [busy, setBusy] = useState(false), [error, setError] = useState("");
  const codeRef = useRef<HTMLInputElement>(null);

  useEffect(() => { void ensureCsrf(true); }, []);
  useEffect(() => { if (step === "mfa") codeRef.current?.focus(); }, [step, useRecovery]);

  function nextPath() {
    const next = new URLSearchParams(window.location.search).get("next");
    return next && next.startsWith("/admin") && !next.startsWith("//") ? next : "/admin";
  }

  async function submit(e: FormEvent) {
    e.preventDefault();
    if (busy) return;
    setBusy(true); setError("");
    try {
      await adminFetch("/auth/login", { method: "POST", body: { username: username.trim(), password, ...(step === "mfa" ? useRecovery ? { recoveryCode: code.trim() } : { code: code.trim() } : {}) } });
      setPassword(""); setCode("");
      router.replace(nextPath());
    } catch (err) {
      const e2 = err as AdminApiError;
      if (e2.code === "MFA_REQUIRED") { setStep("mfa"); setError(""); }
      else setError(e2.message || "Sign-in failed.");
      setBusy(false);
    }
  }

  return <main className="a-login">
    <div className="a-login-card">
      <div className="a-brand" style={{ padding: 0, border: 0, minHeight: 0 }}>
        <span className="a-brand-mark"><ShieldCheck size={18} /></span>
        <span><strong>KHELO <span>YAAR</span></strong><small>Admin console</small></span>
      </div>
      <h1>{step === "password" ? "Sign in" : "Two-step verification"}</h1>
      <p className="a-muted" style={{ margin: 0 }}>{step === "password" ? "Restricted to the platform owner." : useRecovery ? "Enter one of your unused recovery codes." : "Enter the 6-digit code from your authenticator app."}</p>
      <form onSubmit={submit} noValidate>
        {step === "password" ? <>
          <label className="a-field"><span>Username</span><input className="a-input" autoComplete="username" value={username} onChange={e => setUsername(e.target.value)} required maxLength={64} autoFocus /></label>
          <label className="a-field"><span>Password</span><input className="a-input" type="password" autoComplete="current-password" value={password} onChange={e => setPassword(e.target.value)} required maxLength={200} /></label>
        </> : <label className="a-field"><span>{useRecovery ? "Recovery code" : "Authentication code"}</span>
          <input ref={codeRef} className="a-input a-mono" value={code} onChange={e => setCode(useRecovery ? e.target.value : e.target.value.replace(/\D/g, "").slice(0, 6))}
            inputMode={useRecovery ? "text" : "numeric"} autoComplete="one-time-code" placeholder={useRecovery ? "xxxxx-xxxxx" : "123456"} required /></label>}
        {error && <p className="a-banner bad" role="alert" style={{ margin: 0 }}>{error}</p>}
        <button className="a-btn primary" disabled={busy || !username || !password || (step === "mfa" && !code)}>{busy ? "Signing in…" : step === "password" ? <><LockKeyhole size={16} />Sign in</> : <><KeyRound size={16} />Verify</>}</button>
        {step === "mfa" && <button type="button" className="a-link" onClick={() => { setUseRecovery(r => !r); setCode(""); setError(""); }}>{useRecovery ? "Use authenticator code instead" : "Use a recovery code"}</button>}
      </form>
      <p className="a-faint" style={{ fontSize: 12, marginTop: 18 }}>Lost access? Credentials are reset only from the server deployment configuration.</p>
    </div>
  </main>;
}
