import "@fontsource/noto-sans-devanagari/400.css";
import "@fontsource/noto-sans-devanagari/600.css";
import "./battle.css";
import { GameShell } from "./components/game-shell";

export default function BattleLayout({ children }: { children: React.ReactNode }) {
  return <GameShell>{children}</GameShell>;
}
