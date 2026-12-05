# Code Breaker

Two authenticated guests compete to deduce each other's unique-digit code. This module uses the existing Next.js app, Spring Boot service, PostgreSQL database, guest identities, room moderation, and STOMP broker. There is no question bank or external API.

## Run locally

Follow the root README's database/backend/frontend setup, then open `/games/code-breaker`. Invite a second browser profile or incognito window; two tabs sharing one guest identity cannot occupy both seats. Both players must be connected and ready before the host starts.

For separate terminals in PowerShell:

```powershell
# Backend; use your existing PostgreSQL credentials.
$env:DATABASE_URL='jdbc:postgresql://localhost:5432/kheloyaar'
$env:DATABASE_USER='kheloyaar'
$env:DATABASE_PASSWORD='your-local-password'
$env:ALLOWED_ORIGINS='http://localhost:3000'
mvn -f backend/pom.xml spring-boot:run
```

```powershell
# Frontend
npm install
$env:NEXT_PUBLIC_BATTLE_API_URL='http://localhost:8080'
npm run dev
```

Flyway V11 creates aggregate and private completed-result tables and registers `CODE_BREAKER`. No manual seed is needed. Public frontend API variables are compiled into production builds: set them before `npm run build`. The production frontend runs with `npm start`.

## Rules and lifecycle

`WAITING_FOR_PLAYERS → LOBBY → SECRET_CODE_SELECTION → COUNTDOWN → IN_PROGRESS → FINAL_GUESS / COMPLETED`. Disconnects temporarily enter `PAUSED`; administrative cancellation or abandonment may end in `CANCELLED`.

| Setting | Supported values | Default |
| --- | --- | --- |
| Difficulty | EASY: 3, CLASSIC: 4, HARD: 5, EXPERT: 6 digits | CLASSIC |
| Turn seconds | 0 (untimed), 15, 30, 45, 60 | 30 |
| Maximum turns per player | 10, 15, 20, 30 | 15 |
| Secret selection | MANUAL, RANDOM | MANUAL |
| Selection deadline | `CODE_SELECTION_SECONDS`, 5–300 seconds | 60 |

Codes are strings: leading zeros are valid. Repeated or non-ASCII digits are rejected. SecureRandom generates server codes; unfinished manual selections receive a private generated code at the deadline. Confirmed codes are immutable. Countdown lasts three seconds.

The randomly chosen starter receives no immediate-win advantage. If they crack the code, the other player receives one final turn; cracking it too produces a draw. A normal second-player crack wins immediately. Exhausting equal maximum turns draws without partial scoring. Invalid and duplicate guesses consume no turn. A timeout records an empty timeout row and consumes a turn; three consecutive timeouts forfeit, and any accepted guess resets that streak.

Both players vote for a rematch. It creates a new game ID, fresh secrets/history/timers, resets personal notes, and alternates the starter. Returning to the lobby requires the host. The shared host kick action is restricted to the lobby; administrative removal can end an active match by forfeit.

## Protocol

REST base: `/api/v1/code-breaker`. Creation and joining require the platform `X-Guest-Token`, obtained from `POST /api/v1/guest-sessions`. Authenticated room/result operations require the returned room membership token as `Authorization: Bearer …`.

| Method | Path | Purpose |
| --- | --- | --- |
| POST | `/rooms` | `{name, avatar, settings}`; create room |
| POST | `/rooms/{code}/join` | `{name, avatar}`; join second seat |
| GET | `/rooms/{code}` | Authorized player-specific snapshot |
| PATCH | `/rooms/{code}/settings` | Host-only lobby settings; resets readiness |
| POST | `/rooms/{code}/leave` | Leave; active match forfeits |
| GET | `/games/{gameId}/results` | Persisted result for its participant only |

Connect STOMP at `/ws` with the room token. Subscribe to `/topic/rooms/{code}` for safe public updates and `/user/queue/game-events` for private snapshots/acknowledgements. Cross-room and arbitrary private subscriptions are rejected by the shared channel interceptor.

Publish to `/app/rooms/{code}/{action}`. Shared actions are `ready` (`{ready:true}`), `start`, `rematch`, `resign`, and `lobby`. Actions `code-breaker/secret` and `code-breaker/guess` accept:

```json
{
  "gameId": "current-match-uuid",
  "turnId": "current-turn-uuid-or-null-during-selection",
  "submissionId": "fresh-client-uuid",
  "expectedVersion": 12,
  "code": "0123"
}
```

Events include type, room code/ID, game ID, turn ID, version, server timestamp, state, and optional acknowledgement/error data. `PRIVATE_STATE` carries the recipient's view; `SECRET_CODE_ACCEPTED` and `GUESS_ACCEPTED` acknowledge submission IDs; `GUESS_REJECTED` contains a safe error code/message. The browser must never replace an active private snapshot with the public topic's deliberately redacted state.

Per-room synchronization makes deadline validation, guess recording, turn consumption, and outcome determination atomic. Game/turn IDs, state versions, idempotency IDs, and generation-tagged scheduled callbacks reject stale work. The pure O(n) frequency-based evaluator is independent of messaging and persistence.

## Privacy, retention, and recovery

Active internal match objects are never serialized. A private snapshot contains only the player's own secret/history and aggregate opponent progress. Room broadcasts and admin monitoring contain neither player's codes or actual guesses, including after completion. Only the two participants receive final reveals. Personal deduction notes stay in React memory, survive a temporary opponent disconnect, and reset for a new match or page reload. Secrets are not written to browser storage; only existing guest/membership credentials are stored there.

`game_sessions` and `code_breaker_match_results` store safe summaries and aggregate statistics. `code_breaker_private_results` stores completed participant views, guarded by participant membership IDs. Existing analytics retention removes these private rows after the configured retention interval; aggregate records remain. Do not enable HTTP/STOMP body logging in production.

Disconnects preserve secret codes, history, and remaining phase/turn time. Each player has a bounded cumulative reconnection allowance per match using the shared platform setting (60 seconds by default); repeatedly reconnecting cannot replenish it. An expired allowance forfeits to a connected opponent; both disconnected cancels. Untimed rooms still use shared idle/empty-room cleanup.

Active rooms and timers are in memory, like the existing games. A backend restart loses active matches; completed results remain in PostgreSQL. Run a single backend instance with graceful draining for deployment. Multiple independent replicas would require shared room ownership/state and messaging infrastructure; this implementation does not add that infrastructure. Persistence failures retain terminal rooms for retry and block rematch/reset until saved.

Admin game availability, maintenance, allowed difficulties/timers, defaults, live-room monitoring, cancellation, player removal, closing, and aggregate analytics use the existing admin services. Code Breaker has no question-management controls. Its analytics include guess averages, difficulty distribution, draws, forfeits, and the shared lifecycle/rematch metrics.

## Verification

```powershell
npm run lint
npx tsc --noEmit
npm run build
mvn -f backend/pom.xml verify
```

Local PostgreSQL integration tests can run without Docker by setting `TEST_DATABASE_URL`, `TEST_DATABASE_USER`, and `TEST_DATABASE_PASSWORD` to a disposable test database. Never point tests at production. An optional `-Dplatform.build.directory=target-code-breaker` isolates Maven output from an IDE compiler.

`scripts/qa-code-breaker.mjs` exercises two independent browser contexts, manual/random creation, keyboard/keypad validation, private notes, reconnect, final-guess draws, persisted results, rematch, forfeit, and responsive screenshots. Set `BASE_URL`, `BATTLE_API_URL`, `PLAYWRIGHT_MODULE` (an installed Playwright module), and optionally `CHROME_PATH`.

`scripts/qa-code-breaker-protocol.mjs` inspects real public/private STOMP payloads, rejects cross-room access and outsider results, checks stale/out-of-turn/idempotent/duplicate submissions, and completes random matches at all four difficulties. Set `BATTLE_API_URL`. Run it separately from other high-volume protocol checks to respect normal API rate limits. Reports and screenshots are written under `artifacts/code-breaker`.
