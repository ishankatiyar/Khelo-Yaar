# Khelo Yaar

A retro arcade platform with six real multiplayer games sharing one Next.js frontend, Java 21 / Spring Boot backend, PostgreSQL database, and STOMP WebSockets: **Bhajan Battle**, **Dots & Boxes**, **Maths Mayhem**, **Rapid Fire**, **Ultimate Tic-Tac-Toe**, and **Code Breaker**.

## Code Breaker

Open **http://localhost:3000/games/code-breaker**. Invite one friend, choose 3–6 unique secret digits, and use exact/misplaced clues to crack each other's code. Includes equal-turn wins, private guess histories, reconnect, rematches, and admin controls. See [setup, rules, protocol, privacy, and testing](docs/code-breaker.md).

## Maths Mayhem

Open **http://localhost:3000/games/maths-mayhem** after starting the stack below. Create a room, choose difficulty and categories, invite friends, mark everyone ready, and start. The server generates fresh exact-arithmetic questions across 16 categories. First correct answer wins 100 points; two rounds lead to a sudden-death tie-break when needed. Supports 2–20 players, keyboard answers, reconnect, mathematical solutions, saved results, and rematches.

[Maths architecture, generator, REST/WebSocket API, configuration, and testing](docs/maths-mayhem.md). No external AI API or curated mathematics question bank is required.

## Run the games

Install Docker Desktop and start its engine. From this directory:

```powershell
Copy-Item .env.example .env
# Edit .env and set your own POSTGRES_PASSWORD.
docker compose up --build
```

All six games run from this one stack. Open **http://localhost:3000/games/bhajan-battle**, **http://localhost:3000/games/dots-and-boxes**, or **http://localhost:3000/games/maths-mayhem**. Create a room, open its invite in a different browser or incognito window, join as another player, mark everyone ready, and start. Database migrations and the question seed run automatically. Backend health: http://localhost:8080/actuator/health. The frontend can start before the backend is ready; retry the room form if needed.

`docker compose down` stops services while preserving the database volume. Adding `-v` erases it.

### Run without application containers

Requirements: Node.js 22, Java 21, Maven 3.9+, PostgreSQL 17. Start only the database with `docker compose up -d postgres`, or create a database/user in your existing local PostgreSQL installation.

Backend terminal, from this project directory:

```powershell
$env:DATABASE_URL='jdbc:postgresql://localhost:5432/kheloyaar'
$env:DATABASE_USER='kheloyaar'
$env:DATABASE_PASSWORD='your-database-password'
$env:ALLOWED_ORIGINS='http://localhost:3000'
mvn -f backend/pom.xml spring-boot:run
```

Spring Boot does not automatically load `.env`; export variables in its terminal. On macOS/Linux use `export KEY=value`. If Maven is not on PATH, invoke its `bin/mvn.cmd` directly. For packaging: `mvn -f backend/pom.xml package`, then `java -jar backend/target/bhajan-battle-1.0.0.jar` with the same environment. Stop a running JAR before rebuilding it on Windows.

Start the frontend in another terminal using the Development commands below. On Windows, use `npm.cmd` if PowerShell blocks `npm.ps1`. For production: `npm run build`, then `npm run start`.

### Two devices and configuration

On a trusted LAN, open the computer's address, e.g. `http://192.168.1.10:3000`, on both devices. Set `ALLOWED_ORIGINS=http://localhost:3000,http://192.168.1.10:3000` and restart the backend. Allow ports 3000/8080 through your local firewall. Browser API defaults automatically use the current hostname on port 8080. `localhost` on a phone refers to the phone. Clipboard/share may require HTTPS; room codes remain usable.

See [.env.example](.env.example) for ports, origins, session/grace periods, room limits and timers. For custom browser API/WS addresses, copy `NEXT_PUBLIC_BATTLE_API_URL` and `NEXT_PUBLIC_BATTLE_WS_URL` into `.env.local` for Next.js development. These values are embedded during production builds; rebuild when changing them. Empty defaults derive the address from the browser hostname. Public deployment requires HTTPS/WSS and WebSocket proxy support.

### Backend and multiplayer verification

```powershell
mvn -f backend/pom.xml verify
node scripts/qa-bhajan.mjs
node scripts/qa-bhajan-protocol.mjs
node scripts/qa-dots.mjs
node scripts/qa-maths.mjs
node scripts/qa-maths-protocol.mjs
```

Testcontainers integration tests run against disposable PostgreSQL when Docker is available; otherwise they explicitly skip. Alternatively set `TEST_DATABASE_URL`, `TEST_DATABASE_USER`, and `TEST_DATABASE_PASSWORD` to a dedicated local test database before Maven. Tests apply migrations and insert game records; do not use a production database. `mvn verify` covers all three games' backend logic, including the Dots and Boxes board engine (`BoardTest`) and service (`DotsServiceTest`).

Both browser scripts require their respective frontend/backend running and Playwright (see Browser verification below). `qa-bhajan.mjs` exercises two independent players, readiness, both rounds, scoring, a tie-break, reload/reconnection, saved results and replay; the question seed is used as a test answer oracle only, never imported into the frontend. `qa-dots.mjs` exercises room creation with board-size/timer settings, two players claiming boxes, a completed game, and results. `BASE_URL` and `BATTLE_API_URL` override the test addresses. Screenshots/reports are in `artifacts/bhajan/` and `artifacts/dots/`.

### Game documentation

- [Dots & Boxes architecture, API, configuration, and verification](docs/dots-and-boxes.md)
- [Architecture, fairness and operational limits](docs/bhajan-architecture.md)
- [REST and WebSocket protocol](docs/bhajan-api.md)
- [Question provenance, license and JSON import](backend/data/SOURCES.md)
- [Verification record](docs/bhajan-verification.md)

Bhajan Battle UI lives in `app/games/bhajan-battle/`; its backend modules are under `backend/src/main/java/com/kheloyaar/battle/question` and `.../room`. Defaults: two rounds, ten questions per round, fifteen seconds, 100 points to the first correct answer, 2–20 players. Hosts can configure 1–15 questions, 5–30 seconds and a 2–20 player limit, subject to server limits and available content. Original artwork is local SVG; Hindi/Sanskrit uses locally bundled Noto Sans Devanagari.

Dots and Boxes UI lives in `app/games/dots-and-boxes/`; its backend module is `backend/src/main/java/com/kheloyaar/battle/dots` (REST under `/api/v1/dots-and-boxes`, moves over the same STOMP connection at `/rooms/{code}/dots-and-boxes/move`). It's a 2-player game: hosts choose a 4×4, 6×6 (default) or 8×8 dot grid and an optional per-turn timer (off, 15s, 30s or 60s). Match results (board size, winner, move count, duration, final board) persist in PostgreSQL via `V5__dots_and_boxes_results.sql`.

Active rooms and guest sessions for all three games are in memory and disappear on backend restart. Completed results persist in PostgreSQL. This is a single-instance implementation; monitoring, backups, retention policy, public hosting security, load testing and editorial review remain deployment work for all three games.

## Development

```sh
npm install
npm run dev
```

Open http://localhost:3000. Run `npm run lint`, `npx tsc --noEmit`, and `npm run build` for validation.

## Structure

- `app/components/arcade-home.tsx`: homepage, native accessible dialogs, room-code validation, mock lobby, and opt-in synthesized arcade audio.
- `app/components/pixel-art.tsx`: original arcade scene, characters, cabinets, joystick, and eight game illustrations.
- `app/globals.css`: shared design tokens, interaction styles, and responsive layouts.
- `public/fonts`: self-hosted Pixelify Sans and Space Grotesk Latin fonts with their OFL licenses. Builds do not require Google Fonts network access.

The original homepage's Dumb Charades room controls remain labelled simulations; its five remaining "coming soon" cards stay disabled. Bhajan Battle and Dots and Boxes each have their own real room flow. Contact uses a placeholder brand mailbox; replace it and publish service-specific privacy/terms before public launch.

## Browser verification

`artifacts/` contains full-page screenshots at 1440, 1024, 768, and 390 pixels and a mobile demo-room screenshot. `scripts/qa-browser.mjs` checks each viewport for overflow and exercises room creation, invalid and valid room codes, and the sound toggle.

With Playwright available, start the dev server and run:

```sh
node scripts/qa-browser.mjs
```

The optional `PLAYWRIGHT_MODULE` environment variable accepts a module URL for a temporary Playwright installation. `CHROME_PATH` overrides the default Windows Chrome executable. Browser tooling is intentionally not a runtime dependency.

Project-specific instructions live outside Next.js's generated marker block in `AGENTS.md` so `next dev` does not overwrite them.

## Admin dashboard

A single-owner console at **/admin** covers:

- live rooms, with close, cancel-match and remove actions
- match history and guest players, with bans
- reports and feedback, and announcements
- global and per-game maintenance
- analytics, revenue and expenses
- system health and an append-only audit log

It is part of the existing backend and frontend. Every action is authorised by Spring Security (`ROLE_ADMIN` only), and there is no registration or question editing. To enable it, generate a BCrypt hash and set `ADMIN_USERNAME`, `ADMIN_PASSWORD_HASH`, `ADMIN_PROXY_SECRET` (on both services) and `ADMIN_API_ORIGIN` (frontend). Read [docs/admin-dashboard.md](docs/admin-dashboard.md) first; it covers provisioning, 2FA, Railway deployment, the API, metric definitions and limitations. Browser QA: `node scripts/qa-admin.mjs` with `ADMIN_USER`/`ADMIN_PASSWORD` set.

The public site now also shows active announcements and maintenance notices, offers a feedback/report dialog, and sends a small first-party analytics beacon. The beacon records page views, invitations and visit duration; it uses no cookies or third parties and skips Do Not Track browsers and bots.

## Shared room moderation

Hosts can remove other players from the lobby in Bhajan Battle, Maths Mayhem and Dots & Boxes. The shared service enforces permissions, atomically revokes room access, prevents same-identity rejoining and preserves historical results. See [moderation API, WebSocket events and future-game integration](docs/room-moderation.md). Automated protocol/browser checks are `scripts/qa-moderation-protocol.mjs` and `scripts/qa-moderation-browser.mjs`; reports and responsive screenshots are under `artifacts/moderation`.
