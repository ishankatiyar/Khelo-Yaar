import type { Metadata } from "next";
import { Suspense } from "react";
import localFont from "next/font/local";
import "./globals.css";
import "./games/shared/moderation.css";
import "./games/shared/platform.css";
import { RoomNotification } from "./games/shared/room-notification";
import { AnalyticsTracker, FeedbackButton, PlatformNotice } from "./games/shared/platform-client";
const pixel = localFont({ src: "../public/fonts/pixelify-sans-latin.woff2", variable: "--font-pixel", weight: "400 700", display: "swap" });
const space = localFont({ src: "../public/fonts/space-grotesk-latin.woff2", variable: "--font-space", weight: "300 700", display: "swap" });
export const metadata: Metadata = { title: "Khelo Yaar — Good friends. Great games. Full masti.", description: "Your gang's new hangout. Create a room, invite your friends, and turn an ordinary evening into a game night. No downloads. Just fun." };
export default function RootLayout({ children }: { children: React.ReactNode }) { return <html lang="en" className={`${pixel.variable} ${space.variable}`}><body><Suspense fallback={null}><PlatformNotice/></Suspense><RoomNotification/>{children}<Suspense fallback={null}><FeedbackButton/><AnalyticsTracker/></Suspense></body></html>; }
