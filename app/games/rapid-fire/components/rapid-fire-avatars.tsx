import type { AvatarId } from "../lib/types";

export function Avatar({ kind = "bolt", size = 44 }: { kind?: AvatarId; size?: number }) {
  return <svg width={size} height={size} viewBox="0 0 64 64" shapeRendering="crispEdges" aria-hidden="true">
    {kind === "bolt" && <><path d="M36 4 16 36h12l-4 24 24-32H36z" fill="#ffe45e"/><path d="M36 4 32 20h8z" fill="#fff4da"/></>}
    {kind === "spark" && <><path d="M28 6h8v16h-8z" fill="#00e5ff"/><path d="M28 42h8v16h-8z" fill="#00e5ff"/><path d="M6 28h16v8H6z" fill="#00e5ff"/><path d="M42 28h16v8H42z" fill="#00e5ff"/><path d="M28 28h8v8h-8z" fill="#ff4d8d"/></>}
    {kind === "flame" && <><path d="M28 6c6 10-8 14-6 24 1 5 5 8 10 8 7 0 12-5 12-13 0-8-6-12-6-20-6 2-8 8-4 14-4 0-8-5-6-13z" fill="#ff4d8d"/><path d="M28 34c-1 6 2 10 6 10 5 0 8-3 8-8 0-4-3-6-3-10-3 2-4 5-2 8-3 0-5-2-5-5-2 1-4 3-4 5z" fill="#ffe45e"/></>}
    {kind === "comet" && <><path d="M42 14h10v10H42z" fill="#00e5ff"/><path d="M34 22h8v8h-8zm-8 8h8v8h-8zm-8 8h8v8h-8z" fill="#9b5cff"/><path d="M14 46h8v8h-8z" fill="#fff4da"/></>}
    {kind === "circuit" && <><path d="M12 12h16v8H12zm24 0h16v8H36zM12 44h16v8H12zm24 0h16v8H36zM28 28h8v8h-8z" fill="#9b5cff"/><path d="M20 20v8h12m0-8v8h12m-24 8v8h12m0-8v8h12" fill="none" stroke="#00e5ff" strokeWidth="3"/></>}
    {kind === "medal" && <><path d="M20 6h8l4 10-4 10h-8l-4-10z" fill="#ff4d8d"/><path d="M36 6h8l-4 10 4 10h-8l-4-10z" fill="#9b5cff"/><circle cx="32" cy="42" r="16" fill="#ffe45e"/><circle cx="32" cy="42" r="10" fill="#fff4da"/><path d="M32 34l3 6h6l-5 4 2 6-6-4-6 4 2-6-5-4h6z" fill="#ffe45e"/></>}
  </svg>;
}
