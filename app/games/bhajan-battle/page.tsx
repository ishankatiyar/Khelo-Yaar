import type { Metadata } from "next";
import { BattleLanding } from "./components/landing";

export const metadata: Metadata = { title: "Bhajan Battle — Bhajan Pehchano | Khelo Yaar", description: "Bring your bhakti circle together for a live, two-round devotional quiz. Recognise the next line, answer first, and share the joy." };
export default function BattlePage() { return <BattleLanding/>; }
