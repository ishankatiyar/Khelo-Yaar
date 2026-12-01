import type { Metadata } from "next";
import { Landing } from "./components/landing";
export const metadata: Metadata = { title: "Dots & Boxes — Khelo Yaar", description: "Connect the dots. Claim the boxes. Challenge a friend to the classic two-player strategy game, online." };
export default function Page() { return <Landing/>; }
