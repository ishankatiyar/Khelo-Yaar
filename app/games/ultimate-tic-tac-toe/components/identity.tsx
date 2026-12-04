export function Identity({ avatar, seat = 1, size = 40 }: { avatar: string; seat?: number; size?: number }) {
  const shapes: Record<string, string> = {
    lotus: "M8 16h6v4h4V8h4v12h4v-4h6v12h-6v4H14v-4H8z",
    flute: "M6 16h28v8H6zm4-8h4v8h-4zm16 16h4v8h-4z",
    diya: "M8 24h24v4h-4v4H12v-4H8zm8-12h4V4h4v16h-8z",
    feather: "M12 4h16v4h4v16h-4v4h-8v8h-4V24h-4V8z",
    sun: "M16 4h8v8h8v16h-8v8h-8v-8H8V12h8z",
    temple: "M8 16h8v-4h4V4h4v12h8v20H8z",
  };
  return <svg width={size} height={size} viewBox="0 0 40 40" shapeRendering="crispEdges" aria-hidden="true" className={`ut-identity seat-${seat}`}><path d={shapes[avatar] || shapes.lotus} fill="currentColor"/><path d="M17 17h6v6h-6z" fill="#1d1930"/></svg>;
}
