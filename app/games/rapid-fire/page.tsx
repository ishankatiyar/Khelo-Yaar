import type { Metadata } from "next";
import { Landing } from "./components/landing";
export const metadata:Metadata={title:"Rapid Fire — Khelo Yaar",description:"Think fast. Answer first. Beat your gang across 15 categories in a live trivia showdown."};
export default function Page(){return <Landing/>;}
