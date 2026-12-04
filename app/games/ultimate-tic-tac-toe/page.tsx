import type { Metadata } from "next";
import { Landing } from "./components/landing";
export const metadata: Metadata = { title: "Ultimate Tic-Tac-Toe — Khelo Yaar", description: "Nine interconnected boards. Every move shapes your opponent's next move. Challenge a friend to the ultimate strategy game, online." };
export default function Page() { return <Landing/>; }
