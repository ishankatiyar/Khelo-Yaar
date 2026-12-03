# Dots & Boxes

## Run and play

Use the shared frontend/backend/PostgreSQL setup in [README](../README.md), then open `/games/dots-and-boxes`. Create a private room and send the invitation to a second browser or device. The host is ready on creation; the friend marks ready before the host starts. Changing settings resets the friend's readiness. Both players must be connected. The homepage card follows Bhajan Battle.

For another device, use the computer's LAN address and add that frontend origin to `ALLOWED_ORIGINS`. Shared `NEXT_PUBLIC_BATTLE_API_URL` / `NEXT_PUBLIC_BATTLE_WS_URL` overrides apply to both games and are embedded at build time. Empty defaults derive the backend address from the browser hostname on port 8080. Do not configure a phone to call `localhost` on your computer.

## Architecture and correctness

- `app/games/dots-and-boxes/`: landing, room forms, lobby, responsive SVG board, results, and STOMP hook. Authoritative snapshots, pending moves, connectivity, sound, and other local UI state remain separate. The labelled landing demo is an illustration, not an online rules engine.
- `backend/.../dots/engine/Board.java`: pure Java rectangular engine, with no Spring/database dependency. Edge validation, O(1) adjacent-box checks, ownership, turns, scores, and statistics. Internally supports 2–12 dots per dimension; public settings accept 4/6/8 and the UI offers squares.
- `dots/service/DotsService.java`: lifecycle, synchronized per-room commands, idempotency, timers, reconnection, and rematches. Different rooms have independent locks. Versions increase on broadcasts, including lobby and connection changes.
- `room/RoomSupport.java`: secure code reservation and identity validation shared with Bhajan. Codes cannot collide across games; the room-capacity limit is shared.
- Existing guest sessions, identities, STOMP endpoint, gateway authorization, rate limits, origins, and scheduler are reused inside one Spring application.
- `dots/service/DotsResults.java`: transactional writes to shared `game_sessions` and `game_session_players`, with game type `DOTS_AND_BOXES`, and `dots_match_results` introduced by **V5**. V1–V4 are unchanged. The final snapshot includes names, ownership, scores, and statistics; moves do not write to the database.

A move claims one empty horizontal/vertical edge. Closing one or two boxes awards corresponding points and retains the turn; otherwise the turn passes. Ownership is permanent. A full board ends the match, with equal scores represented as a draw. Offered square boards have odd box counts; rectangular engine tests also cover draws.

Lifecycle: `WAITING_FOR_PLAYERS` → `READY` → `STARTING` → `IN_PROGRESS` → `COMPLETED`. Losing readiness returns to waiting. Disconnects pause active/countdown games; reconnection restores the prior state. Expired empty rooms become `ABANDONED`; unrecoverable scheduled errors become `CANCELLED`. Invalid transitions are rejected. A terminal match can return to the lobby or start a rematch after both votes. The first starter is random; later starters alternate. Each match gets a new UUID while room versions continue increasing.

Timer expiry passes the turn without adding an edge. By default, three consecutive misses **by the same player** cause forfeiture. Their valid move resets their consecutive count; an opponent's turn does not. Scoring resets the timer. Disconnecting the final socket pauses the game and preserves remaining time. Reconnection restores identity, board, scores, and remaining time. Multiple tabs do not falsely disconnect a player. An opponent who remains connected wins after the reconnect grace expires; both players absent cause eventual abandonment.

Timers and moves acquire the same room lock. Timer generation guards prevent old callbacks changing later turns. Exact duplicate client move IDs receive acknowledgement without another move; changed payloads with a reused ID are rejected. Stale game IDs/versions cannot change the board. Results are inserted idempotently in one transaction. Failed saves retry during cleanup; replay/lobby reset waits for successful persistence.

## REST API

Prefix `/api/v1/dots-and-boxes`, JSON bodies. Protected calls require `Authorization: Bearer <guest-token>`. Create/join return `{token, playerId, expiresAt, state}`. Never share the token with the opponent.

| Method/path | Request or behavior |
| --- | --- |
| `POST /rooms` | `{ "name":"Aarav", "avatar":"lotus", "settings":{"rows":6,"columns":6,"turnSeconds":0} }` |
| `POST /rooms/{code}/join` | `{ "name":"Meera", "avatar":"sun" }`; rejects full/started rooms |
| `GET /rooms/{code}` | Authorized room snapshot |
| `PATCH /rooms/{code}/settings` | Settings object; host/lobby only |
| `POST /rooms/{code}/leave` | Leaves lobby or forfeits active game; 204 |
| `GET /games/{id}` | Authorized in-memory match snapshot |
| `GET /games/{id}/results` | Saved final snapshot; participants only |

Names are 1–24 characters with shared platform validation. Avatar IDs reuse the existing platform set. Codes use six uppercase characters from the shared unambiguous alphabet. Timers accept 0/15/30/60 seconds. Errors use the shared safe error format.

## STOMP protocol

Connect to the shared `/ws` endpoint using the bearer token in the CONNECT `Authorization` header. Subscribe to `/topic/rooms/{code}` and `/user/queue/game-events`. Subscriptions and incoming commands validate membership. Dots sessions cannot send Bhajan commands or access other rooms. Existing subscriptions lose access after departure or expiry.

Destinations start `/app/rooms/{code}/`:

| Suffix | Body |
| --- | --- |
| `ready` | `{ "ready":true }` |
| `start` | `{}`; host only |
| `dots-and-boxes/move` | Move below |
| `rematch` | `{}`; both players vote |
| `resign` | `{}` |
| `lobby` | `{}`; host only after completion |

```json
{
  "gameId": "match-uuid",
  "orientation": "HORIZONTAL",
  "row": 0,
  "column": 1,
  "clientMoveId": "unique-uuid",
  "expectedVersion": 12
}
```

Orientations are `HORIZONTAL` / `VERTICAL`; coordinates are zero-based. Horizontal joins `(row,column)` to `(row,column+1)`, vertical to `(row+1,column)`.

Events contain `type`, `roomCode`, `gameId`, `version`, `timestamp`, `state`, and optional `data`. Types include `PLAYER_JOINED`, `PLAYER_LEFT`, `PLAYER_READY`, `PLAYER_DISCONNECTED`, `PLAYER_RECONNECTED`, `ROOM_UPDATED`, `GAME_STARTED`, `TURN_CHANGED`, `MOVE_ACCEPTED`, `MOVE_REJECTED`, `TURN_EXPIRED`, `GAME_PAUSED`, `GAME_RESUMED`, `GAME_COMPLETED`, `REMATCH_REQUESTED`, `REMATCH_STARTED`, and `ROOM_EXPIRED`. Private acknowledgements/rejections do not increment room versions. A final move may broadcast completion directly. Full snapshots carry `lastMove.boxes`, `lastMove.extraTurn`, scores, and next player; separate box/score events are unnecessary.

Arrays use 0 for unclaimed and 1/2 for seats. Horizontal edges: `rows × (columns−1)`; vertical: `(rows−1) × columns`; owners: `(rows−1) × (columns−1)`. `players` maps UUIDs to seats. Other snapshot fields include server time, absolute deadline, reconnect deadline, progress, moves/timeouts/double boxes/best streak, completion reason, winner, rematch votes, and `resultsSaved`. Best streak counts boxes over consecutive scoring moves.

Clients ignore older versions and fetch authoritative REST state on gaps, reconnect, rejection, or acknowledgement timeout. No optimistic ownership/scoring. Pending moves disable selection until acknowledgement/resynchronization. The displayed timer compensates for server clock offset; only the server enforces expiry.

## Configuration and limits

| Variable | Default | Purpose |
| --- | --- | --- |
| `DOTS_TIMEOUT_LIMIT` | 3 | Own consecutive misses before forfeit (1–10) |
| `RECONNECT_GRACE_SECONDS` | 60 | Resume window |
| `EMPTY_ROOM_SECONDS` | 120 | Empty room expiration |
| `ROOM_IDLE_SECONDS` | 1800 | Idle lobby/result expiration |
| `START_SECONDS` | 3 | Countdown |
| `MAX_ROOMS` | 500 | Shared room capacity |
| `GUEST_SESSION_HOURS` | 12 | Guest token lifetime |

**Backend restart loses active matches, sessions, and pending save retries.** Completed database records survive; there is no account/history recovery flow after token loss. Use one backend instance; horizontal scaling needs shared state/routing. Optional same-device mode, spectators, matchmaking, AI, rankings, and move-history replay are not included. HTTPS/WSS, backups, retention, monitoring, and deployment load testing remain operational work.

## Verification

```powershell
npm.cmd run lint
npx.cmd tsc --noEmit
npm.cmd run build
mvn.cmd -f backend/pom.xml verify
node scripts/qa-dots.mjs
```

Set `TEST_DATABASE_URL`, `TEST_DATABASE_USER`, and `TEST_DATABASE_PASSWORD` to a dedicated test database for local PostgreSQL integration tests. Testcontainers runs a disposable database when Docker is available; otherwise that fixture skips. Never use production data. On Windows, `-Dplatform.jar.name=khelo-yaar-preview` can package a differently named JAR if another instance locks the default artifact.

Browser tests require Playwright/Chromium; override `PLAYWRIGHT_MODULE`, `CHROME_PATH`, `BASE_URL`, or `BATTLE_API_URL` as needed. `qa-dots.mjs` uses two independent contexts, plays 24 edges / 9 boxes (three single and three double captures), verifies extra turns, pause/resume, persistence, alternating rematch starter, resignation, and large-board mobile layout. It captures 1440/1024/768/390 widths and checks overflow/browser errors. Outputs are in `artifacts/dots/`.

Backend tests cover 200 seeded randomized engine games, boundaries, rectangular draws, invalid/duplicate/stale moves, simultaneous moves, ten repeated timer races, forfeits, remaining-time restoration, multi-tab disconnect, abandonment, host migration, rematches, persistence retry, and shared gateway authorization. PostgreSQL tests apply all five migrations and check final game/player/board records and restricted results access. Existing Bhajan tests and its two-browser script provide regression coverage.

Verified locally: frontend lint, TypeScript, and production build passed; Maven verify reported 119 tests, 0 failures, 0 errors, and 5 skipped Docker-only tests (114 passed, including the local PostgreSQL fixture). Both games' browser reports have no page errors. Dots screenshots were inspected at desktop and mobile sizes, including the 8×8 mobile board. These checks validate local operation; they are not a production deployment/load test.
## Shared moderation

Dots & Boxes uses the platform-wide [lobby moderation API and WebSocket contract](room-moderation.md). Hosts can remove the other player in `WAITING_FOR_PLAYERS` or `READY`; the freed seat immediately becomes available and game start is disabled until a replacement connects and is ready.

