import type { AvatarId } from "../lib/types";

export function Avatar({ kind = "pi", size = 44 }: { kind?: AvatarId; size?: number }) {
  return <svg width={size} height={size} viewBox="0 0 64 64" shapeRendering="crispEdges" aria-hidden="true">
    {kind === "pi" && <><path d="M10 18h44v8H10z" fill="#00e5ff"/><path d="M18 26h8v30h-8zm28 0h8v24h-8z" fill="#00e5ff"/><path d="M10 14h10v4H10z" fill="#ffe45e"/></>}
    {kind === "compass" && <><path d="M28 8h8v8h-8z" fill="#ffe45e"/><path d="M24 24h16v6H24z" fill="#ffe45e"/><path d="M24 16h8v8h-8zm-4 8h8v8h-8zm-4 8h8v8h-8zm-4 8h8v10h-8z" fill="#ac82ff"/><path d="M32 16h8v8h-8zm4 8h8v8h-8zm4 8h8v8h-8zm4 8h8v10h-8z" fill="#00e5ff"/></>}
    {kind === "abacus" && <><path d="M8 12h48v6H8zm0 40h48v6H8zM8 12h6v46H8zm42 0h6v46h-6z" fill="#ffe45e"/><path d="M14 22h36v3H14zm0 11h36v3H14zm0 11h36v3H14z" fill="#41384f"/><path d="M16 18h8v8h-8zm16 0h8v8h-8zm-8 11h8v8h-8zm18 0h8v8h-8zm-26 11h8v8h-8zm16 0h8v8h-8z" fill="#ac82ff"/></>}
    {kind === "calculator" && <><path d="M14 8h36v48H14z" fill="#ac82ff"/><path d="M18 12h28v10H18z" fill="#00e5ff"/><path d="M18 26h6v6h-6zm10 0h6v6h-6zm10 0h6v6h-6zM18 34h6v6h-6zm10 0h6v6h-6zm10 0h6v6h-6zM18 42h6v6h-6zm10 0h6v6h-6z" fill="#ffe45e"/><path d="M38 42h6v14h-6z" fill="#ff6fa8"/></>}
    {kind === "ruler" && <><path d="M6 26h52v12H6z" fill="#ffe45e"/><path d="M6 26h52v3H6z" fill="#fff4da"/><path d="M12 32h2v6h-2zm8 0h2v6h-2zm8 0h2v6h-2zm8 0h2v6h-2zm8 0h2v6h-2zm8 0h2v6h-2z" fill="#41384f"/></>}
    {kind === "cube" && <><path d="M32 6 52 17 32 28 12 17z" fill="#00e5ff"/><path d="M12 17 32 28v24L12 41z" fill="#ac82ff"/><path d="M52 17 32 28v24L52 41z" fill="#ffe45e"/></>}
  </svg>;
}
