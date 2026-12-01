import type { AvatarId } from "../lib/types";

export function Avatar({ kind = "lotus", size = 44 }: { kind?: AvatarId; size?: number }) {
  return <svg width={size} height={size} viewBox="0 0 64 64" shapeRendering="crispEdges" aria-hidden="true">
    {kind === "lotus" && <><path d="M28 8h8v8h8v12h8v-8h8v20h-8v8H40v8H24v-8H12v-8H4V20h8v8h8V16h8z" fill="#cf91bd"/><path d="M28 12h8v8h8v16h-8v8h-8v-8h-8V20h8z" fill="#ffe3bc"/><path d="M12 48h12v4h16v-4h12v8H12z" fill="#63d69a"/></>}
    {kind === "flute" && <><path d="m8 44 36-36 12 12-36 36H8z" fill="#ffd568"/><path d="m14 42 30-30 4 4-30 30z" fill="#fff4da"/><path d="m22 36 4-4 4 4-4 4zm10-10 4-4 4 4-4 4zm10-10 4-4 4 4-4 4z" fill="#805734"/><path d="M45 26h6v24h-6zM49 45h10v8H49z" fill="#e69ab0"/></>}
    {kind === "diya" && <><path d="M28 5h8v10h8v16h-8v8H24V23h4z" fill="#ff9933"/><path d="M28 20h8v17h-8z" fill="#fff4da"/><path d="M4 40h56v8h-8v8H12v-8H4z" fill="#c78366"/><path d="M8 40h48v6H8z" fill="#ffd568"/></>}
    {kind === "feather" && <><path d="M24 4h20v8h8v24h-8v8H28v8H16v8H8v-8h8V36h-4V16h12z" fill="#63d69a"/><path d="M24 12h16v8h8v12h-8v8H24v-8h-8V20h8z" fill="#b69cff"/><path d="M28 20h12v12H28z" fill="#241b35"/><path d="M28 24h8v4h-8z" fill="#ffd568"/></>}
    {kind === "sun" && <><path d="M28 2h8v10h-8zm0 50h8v10h-8zM2 28h10v8H2zm50 0h10v8H52zM10 10h8v8h-8zm36 0h8v8h-8zM10 46h8v8h-8zm36 0h8v8h-8z" fill="#ff9933"/><path d="M22 16h20v6h6v20h-6v6H22v-6h-6V22h6z" fill="#ffd568"/></>}
    {kind === "temple" && <><path d="M30 4h4v8h8v8h6v8h8v28H8V28h8v-8h6v-8h8z" fill="#b69cff"/><path d="M8 28h48v6H8zM4 56h56v6H4z" fill="#ffd568"/><path d="M26 38h12v18H26z" fill="#241b35"/><path d="M14 38h6v12h-6zm30 0h6v12h-6z" fill="#ffe3bc"/></>}
  </svg>;
}

export function DevotionalArt() {
  return <svg className="bb-devotional-art" viewBox="0 0 560 440" shapeRendering="crispEdges" role="img" aria-label="Pixel art of a moonlit Vrindavan-inspired temple garden with lotus flowers, a flute, peacock feather, and glowing diyas">
    <defs><pattern id="bb-stars" width="62" height="52" patternUnits="userSpaceOnUse"><path d="M12 18h2v2h-2zM44 39h3v3h-3z" fill="#b69cff" opacity=".4"/></pattern></defs>
    <path d="M34 32h492v363H34z" fill="url(#bb-stars)"/><path d="M184 44h144v8h24v16h16v24h8v104h-8v24h-16v16H184v-16h-24v-24h-8V92h8V68h24z" fill="#302240"/><path d="M218 60h88v8h24v16h16v24h8v68h-8v24h-16v16H218v-16h-24v-24h-8v-68h8V84h24z" fill="#3c2a46"/>
    <path d="M253 100h5V75h26v6h-21v19h8v17h15v20h16v20h15v110h-79V157h-20v-20h19v-20h16z" fill="#84608d"/><path d="M250 127h28v7h-28zm-13 22h57v7h-57zM225 170h81v8h-81z" fill="#d1a384"/><path d="M255 193h26v75h-26z" fill="#ffd568"/><path d="M262 199h12v69h-12z" fill="#8b6277"/>
    <path d="M119 181h10v-15h10v-17h10v17h10v15h10v22h12v73h-74v-73h12zM389 181h10v-15h10v-17h10v17h10v15h10v22h12v73h-74v-73h12z" fill="#45304f"/><path d="M121 210h42v6h-42zm270 0h42v6h-42z" fill="#96727c"/><path d="M136 230h12v44h-12zm270 0h12v44h-12z" fill="#d99e66"/>
    <path d="M80 273h397v12H80zM63 287h431v13H63zM48 302h461v14H48z" fill="#67516c"/><path d="M80 274h397v4H80zM63 289h431v4H63zM48 304h461v4H48z" fill="#b29694"/><path d="M54 328h448v64H54z" fill="#211e36"/><path d="M87 342h108v4H87zm174 12h135v4H261zM156 376h146v4H156z" fill="#48425e"/>
    <g transform="translate(54 240)"><path d="M0 21h44v7h-7v7H7v-7H0z" fill="#b97855"/><path d="M17 0h10v8h6v12H11V8h6z" fill="#ffd568"/></g><g transform="translate(453 240)"><path d="M0 21h44v7h-7v7H7v-7H0z" fill="#b97855"/><path d="M17 0h10v8h6v12H11V8h6z" fill="#ffd568"/></g>
    <g transform="translate(95 331)"><path d="M24 0h12v12h12v-6h12v24H48v12H12V30H0V6h12v6h12z" fill="#cf91bd"/><path d="M24 9h12v25H24z" fill="#ffe3bc"/><path d="M4 42h52v5H4z" fill="#63d69a"/></g><g transform="translate(393 340) scale(.7)"><path d="M24 0h12v12h12v-6h12v24H48v12H12V30H0V6h12v6h12z" fill="#cf91bd"/><path d="M24 9h12v25H24z" fill="#ffe3bc"/></g>
    <g transform="translate(344 56) rotate(22)"><path d="M24 0h32v12h12v44H56v12H40v38h-8V67H16V55H8V20h16z" fill="#63a88a"/><path d="M28 12h24v12h8v24H48v12H24V48H16V24h12z" fill="#ae94d5"/><path d="M28 24h20v24H28z" fill="#241b35"/><path d="M32 28h12v8H32z" fill="#ffd568"/></g>
    <g transform="translate(184 322) rotate(-10)"><path d="M0 0h178v15H0z" fill="#ffd568"/><path d="M0 0h178v4H0z" fill="#fff4da"/><path d="M12 0h6v15h-6zm144 0h6v15h-6z" fill="#c4855e"/><path d="M43 4h6v6h-6zm22 0h6v6h-6zm22 0h6v6h-6zm22 0h6v6h-6z" fill="#79513d"/><path d="M150 15h4v38h-4zM145 46h14v12h-14z" fill="#cf91bd"/></g>
    <g fill="#ffd568"><path d="M91 98h4v8h8v4h-8v8h-4v-8h-8v-4h8zM461 77h4v8h8v4h-8v8h-4v-8h-8v-4h8zM494 178h4v4h-4zM62 191h4v4h-4z"/></g>
    <text x="280" y="423" textAnchor="middle" fill="#b9a5c3" fontFamily="var(--font-space)" fontSize="9" letterSpacing="3">A LITTLE BHAKTI. A LOT OF TOGETHERNESS.</text>
  </svg>;
}
