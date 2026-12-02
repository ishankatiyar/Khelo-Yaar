import type { Metadata } from "next";
import { Landing } from "./components/landing";
export const metadata:Metadata={title:"Maths Mayhem — Khelo Yaar",description:"Think fast. Calculate faster. Challenge 2–20 friends in a live battle of numbers."};
export default function Page(){return <Landing/>;}
