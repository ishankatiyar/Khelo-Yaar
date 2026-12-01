# Bhajan Battle architecture

## Components and boundaries

Next.js stays at the repository root. The game is scoped to `app/games/bhajan-battle/`, with `GameShell`, `BattleLanding`, `RoomForm`, `BattleRoom`, `Leaderboard`, `Results` and original SVG artwork. `useRoom` owns STOMP, snapshot versions, reconnection and clock offset. REST creates sessions; server snapshots determine screens. Devanagari uses Noto Sans rather than pixel typography. Motion respects reduced-motion preferences.

Spring Boot is a modular monolith. `room` holds the aggregate/controller; `player` manages guest sessions; `game` handles progression, atomic scoring, scheduling, snapshots and results; `question` handles JPA, selection and import; `websocket` handles messaging; `security` handles limits and origins. Scoring and round progression deliberately share one aggregate service so their atomic boundary is explicit. There are no microservices, external brokers, or account services.

## Authority, concurrency and fairness

`GameStateStore` abstracts active storage; the implementation uses a concurrent map. All reads, commands, timer callbacks and publication synchronize on the same `Room` monitor. Room creation additionally serializes capacity checks and secure code allocation. An accepted answer validates session, membership, current game/question, open state, authoritative deadline, tie-break eligibility, submission identity, prior attempt and option membership.

Each accepted attempt records server time and a monotonically increasing acceptance order. The first correct attempt atomically closes the question and awards exactly 100 points. The timeout uses the same lock and only closes an active question. Wrong answers consume the single attempt. `(player, submissionId)` retries acknowledge the original submission without rescoring; reuse with different content fails. A private acknowledgment does not disclose correctness before reveal. Correct answers and questions won are equal because subsequent submissions are rejected after the first correct answer.

Winner order means **server serialized acceptance order**, not network packet arrival or client clock order. Network latency and scheduling can affect results. No latency compensation is attempted. Four shared scheduler threads serve all rooms; cancellation and generation numbers reject stale callbacks. Absolute deadlines let clients render local countdowns without per-second messages. Clients estimate clock offset from the reconnect REST round trip. Only the server advances a game.

## State machine

```mermaid
stateDiagram-v2
  WAITING_FOR_PLAYERS --> STARTING
  STARTING --> ROUND_IN_PROGRESS
  ROUND_IN_PROGRESS --> QUESTION_ACTIVE
  QUESTION_ACTIVE --> QUESTION_REVEAL
  QUESTION_REVEAL --> ROUND_IN_PROGRESS: next question
  QUESTION_REVEAL --> ROUND_TRANSITION: round 1 finished
  ROUND_TRANSITION --> ROUND_IN_PROGRESS: round 2
  QUESTION_REVEAL --> TIE_BREAK: tied leaders
  TIE_BREAK --> QUESTION_ACTIVE
  QUESTION_REVEAL --> GAME_COMPLETED: winner or limit
  TIE_BREAK --> GAME_COMPLETED: pool exhausted
  GAME_COMPLETED --> WAITING_FOR_PLAYERS: replay
  CANCELLED --> WAITING_FOR_PLAYERS: reset
```

Any nonterminal state can cancel. Sudden death admits only tied leaders; others spectate. Its first correct answer wins; exhaustion/limit yields joint winners. Departed players retain their earned scores in standings. If everyone disconnects, room expiry eventually cancels play. Play Again and Return to Lobby both reset scores/readiness into the same room; the host starts when everyone is ready again.

## Questions and persistence

Flyway creates questions/options, sessions, final standings, question results and accepted attempts. A partial unique index enforces at most one correct option; deferred constraints enforce four options and exactly one correct at commit. JPA loads active questions; imports are reviewed local JSON batches with required provenance, not public uploads. Existing IDs are immutable on re-import.

Round 1 uses easy then medium; round 2 hard then medium. Selection removes chosen IDs, reserves non-easy tie-breakers and shuffles options while preserving correctness. Category maximums come from the actual pool. The 60-question seed contains verified fragments from four pre-modern compositions; distinct fragments may share a verse. It is not a broad modern-bhajan catalog. See [sources](../backend/data/SOURCES.md).

Results and accepted attempts persist together in an idempotent transaction on completion/cancellation. A failure leaves results pending, retries on cleanup, and blocks replay until saved. A successful retry publishes updated state. A process crash before persistence loses the active game and its audit. Durable mid-game event storage is future work. Operators need retention/deletion rules for saved display names and avatars. Expired or lost guest tokens cannot restore result API access, even though records remain in PostgreSQL.

## Security and connection lifecycle

Tokens contain 32 secure random bytes; only SHA-256 hashes are stored server-side. Clients keep tokens in per-tab sessionStorage, never URLs. Tokens expire after 12 hours by default. Six-character secure random room codes are invitation secrets, not account credentials. A code permits joining only in the lobby.

REST validates bearer tokens, membership and host permissions. STOMP CONNECT establishes identity; subscriptions are restricted to the member's exact room and private queue. Raw broker publishing/cross-room destinations are denied. Outbound messages recheck membership and token expiry, preventing departed subscribers from continuing to receive updates. Names allow letters, combining marks, digits, spaces, apostrophes and hyphens, up to 24 characters. React escapes text. DTO validation, 8 KB message limits, transport limits, at most three sockets per player, and room/player caps constrain abuse.

Rate limits: REST 180/minute per remote IP; handshakes 30/minute per IP; STOMP 60 per 10 seconds per player. Limits are bounded and process-local. Shared NATs and reverse proxies need appropriate tuning; forwarded headers are not blindly trusted. Origin allow-lists apply to CORS and WebSockets. No ambient cookie authentication is used.

The final socket disconnect starts a 60-second grace period. Reconnect restores the same player, score and locked answer. Permanent departure transfers host to an eligible connected player. If no candidate exists, cleanup assigns one when available. Empty rooms expire after 120 seconds without activity; waiting/completed rooms expire after 30 minutes idle. Cleanup runs every five seconds; heartbeat detection can add delay before the grace period begins.

## Deployment limits and remaining work

Run one backend instance. A Redis store alone would not enable horizontal scaling: distributed serialization, timer ownership, session storage and broker routing also need design. Active rooms and guest sessions disappear on restart. PostgreSQL results survive. Docker application images run as non-root; database files use a named volume. Image builds skip tests; CI should run Maven verification before publishing.

Before public launch: configure HTTPS/WSS and WebSocket proxy upgrades, protect secrets, set backups/restore drills and retention rules, monitor scheduler/database failures, conduct load/accessibility testing, review dependencies/images, and commission Hindi/Sanskrit editorial review. Set an appropriate CSP at the hosting layer and guard against XSS because browser-readable tokens are bearer credentials. Review edge rate limiting and shared-NAT behavior. No hosted deployment is included.
