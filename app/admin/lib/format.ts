/** Display helpers. Every timestamp from the API is UTC; it is shown in the administrator's selected timezone. */
export const GAMES: Record<string, { name: string; color: string }> = {
  CODE_BREAKER: { name: "Code Breaker", color: "#9b5cff" },
  RAPID_FIRE: { name: "Rapid Fire", color: "var(--series-1)" },
  MATHS_MAYHEM: { name: "Maths Mayhem", color: "var(--series-2)" },
  DOTS_AND_BOXES: { name: "Dots & Boxes", color: "var(--series-3)" },
  BHAJAN_BATTLE: { name: "Bhajan Battle", color: "var(--series-4)" },
};
export const gameName = (type?: string | null) => (type && GAMES[type]?.name) || type || "—";

export const UNAVAILABLE = "UNAVAILABLE";
export type Metric = number | string | null | undefined;
export const isUnavailable = (v: Metric) => v === null || v === undefined || v === UNAVAILABLE;

export function dateTime(value: string | null | undefined, tz: string, withSeconds = false) {
  if (!value) return "—";
  return new Intl.DateTimeFormat("en-IN", { timeZone: tz, day: "numeric", month: "short", year: "numeric", hour: "2-digit", minute: "2-digit", ...(withSeconds ? { second: "2-digit" } : {}) }).format(new Date(value));
}
export function timeOnly(value: string | Date | null | undefined, tz: string) {
  if (!value) return "—";
  return new Intl.DateTimeFormat("en-IN", { timeZone: tz, hour: "2-digit", minute: "2-digit", second: "2-digit" }).format(new Date(value));
}
export function shortDate(value: string) {
  const [y, m, d] = value.split("-").map(Number);
  return new Intl.DateTimeFormat("en-IN", { day: "numeric", month: "short", timeZone: "UTC" }).format(new Date(Date.UTC(y, m - 1, d)));
}
export function relative(value: string | null | undefined) {
  if (!value) return "—";
  const seconds = Math.round((Date.now() - new Date(value).getTime()) / 1000);
  if (seconds < 0) return "in the future";
  if (seconds < 60) return `${seconds}s ago`;
  if (seconds < 3600) return `${Math.floor(seconds / 60)}m ago`;
  if (seconds < 86400) return `${Math.floor(seconds / 3600)}h ago`;
  return `${Math.floor(seconds / 86400)}d ago`;
}
export function number(v: Metric, digits = 0) {
  if (isUnavailable(v)) return "Unavailable";
  return new Intl.NumberFormat("en-IN", { maximumFractionDigits: digits, minimumFractionDigits: 0 }).format(Number(v));
}
export function percent(v: Metric, digits = 1) {
  if (isUnavailable(v)) return "Unavailable";
  return `${(Number(v) * 100).toFixed(digits)}%`;
}
export function duration(seconds: Metric) {
  if (isUnavailable(seconds)) return "Unavailable";
  const s = Math.round(Number(seconds));
  if (s < 60) return `${s}s`;
  if (s < 3600) return `${Math.floor(s / 60)}m ${s % 60}s`;
  return `${Math.floor(s / 3600)}h ${Math.floor((s % 3600) / 60)}m`;
}
export function bytes(v: Metric) {
  if (isUnavailable(v)) return "Unavailable";
  const n = Number(v);
  if (n >= 1024 ** 3) return `${(n / 1024 ** 3).toFixed(2)} GB`;
  return `${(n / 1024 ** 2).toFixed(0)} MB`;
}
export function money(v: Metric, currency?: string | null) {
  if (isUnavailable(v)) return "Unavailable";
  try { return new Intl.NumberFormat("en-IN", { style: "currency", currency: currency || "USD", maximumFractionDigits: 2 }).format(Number(v)); }
  catch { return `${Number(v).toFixed(2)} ${currency ?? ""}`; }
}
export const label = (code?: string | null) => (code ?? "").toLowerCase().replace(/_/g, " ").replace(/^\w/, c => c.toUpperCase());
