<!-- BEGIN:nextjs-agent-rules -->

## This is NOT the Next.js you know

This version has breaking changes — APIs, conventions, and file structure may all differ from your training data. Read the relevant guide in `node_modules/next/dist/docs/` (resolved from this file's directory; in monorepos the `next` package may not be visible from the repo root) before writing any code. Heed deprecation notices.

This block is written and re-added by `next dev` — verify at `node_modules/next/dist/server/lib/generate-agent-files.js`. Removing it from a diff only re-creates the uncommitted change; committing it with your work keeps the tree clean.

<!-- END:nextjs-agent-rules -->

# Khelo Yaar — Project Guidelines

## Product Vision

Khelo Yaar is a browser-based multiplayer party-games platform where friends can create rooms, invite their gang, and play entertaining games together.

The product is India-first but should have global appeal.

## Technology Stack

- Next.js App Router
- TypeScript
- Tailwind CSS
- Motion
- Lucide React

## Design Identity

- Premium retro arcade aesthetic.
- Inspired by 1990s arcade machines and 16-bit video games.
- Original pixel-art illustrations.
- Dark atmospheric backgrounds.
- Chunky arcade-style buttons.
- Playful, energetic, and nostalgic.
- Modern usability and responsive layouts.

## Design Tokens

- Background: #121020
- Surface: #1D1930
- Purple: #9B5CFF
- Yellow: #FFE45E
- Pink: #FF4D8D
- Cyan: #00E5FF
- Primary text: #F8F7FF
- Secondary text: #A7A3BD

## Typography

- Pixelify Sans for headings.
- Space Grotesk for body text.

## Design Restrictions

- Avoid generic AI-generated landing pages.
- Avoid excessive gradients and glassmorphism.
- Avoid generic SaaS layouts.
- Avoid excessive rounded cards.
- Avoid using emojis as primary game illustrations.
- Avoid unnecessary visual clutter.
- Do not use stock photographs.

## Engineering Guidelines

- Inspect the existing repository before implementation.
- Use reusable and maintainable components.
- Centralize design tokens.
- Store visual assets locally.
- Prioritize accessibility and performance.
- Ensure mobile responsiveness.
- Avoid unnecessary dependencies.
- Do not modify unrelated files.
- Run linting, type checks, and production builds after implementation.
- Report unresolved issues and significant design decisions.

## Current Scope

Maths Mayhem is also explicitly authorized: `app/games/maths-mayhem`, the shared quiz hook under `app/games/shared`, and `backend/.../battle/maths`. Reuse the existing quiz engine through `QuizQuestionProvider`; preserve Bhajan Battle and Dots & Boxes. Maths questions are generated with exact arithmetic, never by external AI APIs. Active-question responses must not expose answers, explanations, operands, or generation seeds.

The homepage demo is implemented. The user has explicitly authorized two real multiplayer modules on the shared Spring Boot backend and PostgreSQL database, WebSocket gameplay, tests and deployment documentation: Bhajan Battle (`app/games/bhajan-battle`, `backend/.../battle/question`, `backend/.../battle/room`) and Dots and Boxes (`app/games/dots-and-boxes`, `backend/.../battle/dots`). Preserve the original homepage and its remaining labelled mock game flows (Dumb Charades and the four other "coming soon" cards). Keep new game functionality under `app/games/<game>` and `backend`.

The admin dashboard is also explicitly authorized: `app/admin`, `app/admin-api`, `proxy.ts`, the public platform helpers in `app/games/shared` (announcements, feedback, analytics beacon, platform status), `backend/.../battle/admin` and `backend/.../battle/platform`, and the minimal engine hooks they require. One administrator with the single `ROLE_ADMIN` authority; no admin registration, roles, or question mutation through the dashboard. See `docs/admin-dashboard.md`.

Rapid Fire is also explicitly authorized: `app/games/rapid-fire`, the shared quiz hook under `app/games/shared`, and `backend/.../battle/rapidfire`. It reuses the shared quiz engine through `QuizQuestionProvider`, the shared kick-player/guest-session/WebSocket infrastructure, and a curated DB-backed question bank (`rapid_fire_questions`/`rapid_fire_question_options`, mirroring Bhajan Battle's schema) across 15 categories and EASY/MEDIUM/HARD/MIXED difficulty. The shipped question bank is a validated development dataset (~120 questions), not the eventual 3000-question target; growing it only requires new Flyway seed data or `RapidFireQuestionImporter`, no code changes. Preserve Bhajan Battle, Dots & Boxes, and Maths Mayhem.

Ultimate Tic-Tac-Toe is also explicitly authorized: `app/games/ultimate-tic-tac-toe` and `backend/.../battle/uttt`, built as a standalone real-time 2-player engine mirroring Dots & Boxes' architecture (its own `UtttRoom`/`UtttBoard`/`UtttService`, not the shared quiz engine). Phase 1 covers single-match gameplay only — room/lobby, forced-board rules, results, rematch, homepage card, and core engine/service tests; best-of-3/5 series, the interactive tutorial, move-history replay, and sound/animation polish are deferred to a later phase. Touches three shared dispatch points that every new real-time game must extend: `backend/.../battle/websocket/GameSocketController.java` and `RoomChannelInterceptor.java` (STOMP command routing and the per-destination allowlist), and `backend/.../battle/platform/GameCatalog.java` (the public game registry — `Kind.DOTS` was renamed to `Kind.TURN_BASED` since it was purely a label with no other reference). Preserve Bhajan Battle, Dots & Boxes, Maths Mayhem, and Rapid Fire.
<!-- BEGIN:nextjs-agent-feedback -->

## Report Next.js feedback

The project owner enabled `experimental.agentFeedback`, authorizing this feedback pass. When enabled, `next dev` writes this block and restores it if removed. Commit `AGENTS.md` with your work to keep the tree clean.

During the current user request, retain anonymized facts as feedback candidates for meaningful or recurring Next.js issues:

- Crashes, hangs, OOMs, or unexpected slowness
- Incorrect behavior, output, errors, or diagnostics
- Missing, unclear, or conflicting documentation
- Unexpected CLI, codemod, Skill, or upgrade behavior and non-obvious workarounds

Continue the current user request without reporting immediately. Routine debugging is not feedback. Verify changes before retaining them as feedback candidates. Never retain code, logs, paths, URLs, secrets, personal information, or project-specific data.

Retain qualifying friction even if it is later fixed or worked around; record the final outcome during the reporting pass.

Before the final response, run one reporting pass. If candidates remain, from this file's directory run `npx --no-install next internal agent-feedback-instructions` once without piping or truncating its output. Follow its output or error guidance. If a network sandbox blocks it, retry with network access; if it still returns no output, continue normally.

<!-- END:nextjs-agent-feedback -->
