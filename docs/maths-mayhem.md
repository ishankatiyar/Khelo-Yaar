# Maths Mayhem

## Run and play

Use the existing stack in [README](../README.md). Both existing games and Maths Mayhem run in the same frontend, Spring application, and PostgreSQL database. No extra service or mathematics question import is needed. Flyway applies the additive **V6** migration automatically; existing migrations are unchanged.

Open `/games/maths-mayhem`, create a room, select a difficulty and one or more categories, and send the invitation link or WhatsApp message to your friends. The host is ready on creation. Everyone else must mark ready, and all active players must be connected before starting. Changing settings resets friends' readiness. The host can change settings only in the lobby.

Defaults: 2–20 players, two rounds, 10 questions per round, 15 seconds, four options, one attempt per player per question, and 100 points for the first correct answer. Hosts can choose 1–15 questions per round and 5–60 seconds. All questions use selected categories. A single selected category works in both rounds.

For phones on the same LAN, open your computer's LAN address, not `localhost`. Add that frontend origin to `ALLOWED_ORIGINS`. Shared `NEXT_PUBLIC_BATTLE_API_URL` and `NEXT_PUBLIC_BATTLE_WS_URL` apply to every game and are embedded during production builds. Empty values derive the backend from the browser hostname on port 8080. HTTPS is needed for dependable clipboard/Web Share support; room-code joining remains available.

## Shared architecture

- `game/GameService`, `room/Room`, the shared scheduler, sessions, secure room-code allocator, STOMP gateway, rate limiting, origin checks, and result service are reused. Maths does not run a second multiplayer quiz engine.
- `game/QuizQuestionProvider` is the content extension point. Bhajan retains its curated provider flow; `maths/generator/MathsQuestionProvider` generates a fresh deck at match start. Room state holds the provider without exposing it to clients.
- `maths/controller/MathsController` adapts the shared quiz service to Maths settings and its explicit public DTO. REST paths enforce game boundaries, including Bhajan's endpoints. The same `answer`, `ready`, `start`, and `play-again` STOMP commands work for both quiz games.
- `maths/dto/MathsView` exposes the question and options through an allow-list. Secret fields are **absent**, not merely hidden by the UI, while a question is active. Solutions/correct options appear only after closure. Audit parameters and random seeds are never public.
- `app/games/shared/use-quiz-room.ts` is used by both quiz frontends. It handles snapshots, reconnect, clock offset, private acknowledgements, pending answers, version gaps, and delayed acknowledgements. A local answer-generation counter prevents an older REST resync from clearing a newer answer lock.
- Maths UI lives under `app/games/maths-mayhem`. Room forms reuse the platform's API/session helpers, avatar artwork, and shared player fields. Mathematical display uses a small trusted MathML renderer for fractions, powers, square roots, and cube roots; ordinary expressions remain readable text. No HTML/LaTeX from the server is executed.

## Mathematical generation

`QuestionGenerator` is independent of Spring and transport. `MathGenerator` implements bounded category strategies; `GeneratedQuestion` contains the internal Question, exact canonical rational answer, operands, and generator version. The public model is separate.

Categories: `ADDITION`, `SUBTRACTION`, `MULTIPLICATION`, `DIVISION`, `BODMAS`, `PERCENTAGE`, `SQUARE`, `SQUARE_ROOT`, `CUBE`, `CUBE_ROOT`, `FRACTION`, `ALGEBRA`, `NUMBER_SEQUENCE`, `HCF`, `LCM`, and `MISSING_NUMBER`.

The generator uses bounded integer operands and `BigInteger` rational arithmetic. Fractions normalize signs and reduce by GCD before equality/deduplication. Division starts from a divisor and quotient, roots from perfect powers, and algebra from a solution and coefficient. Percentages produce exact answers, including half-percent rates at hard difficulty. No rounding or floating-point answer comparisons are used. Number sequences explicitly state the addition/multiplication rule so the intended continuation is unambiguous.

Distractors use plausible mistakes (wrong precedence, adding instead of multiplying, wrong fraction denominator, wrong percentage scale) and nearby exact values. Equivalent values are deduplicated before options are shuffled. UUIDs and shuffling use the supplied random source, so seeded tests reproduce complete questions. Production uses `SecureRandom`; seeds are not exposed.

The provider prefers fast arithmetic in Round 1 and the remaining selected categories in Round 2, falling back to the selected set if necessary. Round 2 adds operations, larger ranges, or more complex denominators within the selected difficulty. Mixed difficulty progresses through a near-balanced easy/medium/hard distribution; tie-breaks use hard questions. Each match's deck includes reserved tie-break questions and rejects repeated display expressions. Validation/regeneration has a maximum of 1,000 attempts per slot; exhaustion fails safely rather than delivering invalid content.

The versioned strategies prioritize quick mental work; this is not a symbolic algebra system, curriculum-level assessment, or adaptive learning engine. Adding a new strategy should include independent answer calculations, range checks, display checks, and distractor tests.

## Rules, fairness, and lifecycle

The existing quiz state machine controls waiting, start countdown, active questions, reveals, round transition, tie-breaks, completion, and cancellation. Every command and timer callback uses the room lock; unrelated rooms do not share that lock. The first valid correct submission **accepted under that lock** receives 100 points and immediately closes the question. An incorrect submission locks that player's one attempt but does not end the question for others. When all eligible players submit wrong answers, Maths closes early. Expiry awards zero points.

Answers require game ID, question ID, option ID, and unique submission ID. Stale IDs, expired questions, invalid options, already-answered players, and non-contenders in sudden death are rejected. Repeating an accepted submission ID with the same payload acknowledges it without scoring twice; changing its payload is rejected. Scheduled tasks carry generation guards so obsolete callbacks cannot close a subsequent question.

Scores carry between rounds. Tied leaders alone can answer sudden-death questions. After the configured limit, unresolved leaders share the win. Host replay returns everyone to the lobby, resets readiness/scores, and generates a new deck at the next start. A separate game UUID rejects old submissions.

The game continues while a player disconnects. Scores and their accepted answer remain intact. Reconnection within the grace period restores the same identity and private selection. Multiple tabs are tracked separately. Expired/left players release their seats in the lobby; host privileges migrate when appropriate. The shared cleanup removes abandoned/idle rooms.

Network latency affects acceptance order. External calculators or other assistance cannot be completely prevented by browser-based anti-cheat.

## REST API

Base `/api/v1/maths-mayhem`. Protected requests require `Authorization: Bearer <guest-token>`. Create and join return `{token, playerId, expiresAt, state}`. Keep tokens private; share the room code/link instead.

| Method/path | Body / behavior |
| --- | --- |
| `POST /rooms` | Create body below |
| `POST /rooms/{code}/join` | `{ "name":"Meera", "avatar":"diya" }` |
| `GET /rooms/{code}` | Authorized Maths snapshot |
| `POST /rooms/{code}/reconnect` | `{state, selectedOptionId, submitted}`; restores private answer selection |
| `PATCH /rooms/{code}/settings` | Settings object; host/lobby only |
| `POST /rooms/{code}/leave` | Releases membership; 204 |
| `GET /games/{id}/results` | Saved final snapshot; participating session only |

```json
{
  "name": "Aarav",
  "avatar": "sun",
  "settings": {
    "difficulty": "MIXED",
    "categories": ["ADDITION", "FRACTION", "BODMAS"],
    "questionsPerRound": 10,
    "questionSeconds": 15,
    "maxPlayers": 20
  }
}
```

Difficulty is `EASY`, `MEDIUM`, `HARD`, or `MIXED`. Category lists must be nonempty, distinct, and use the supported enums. Names/avatars use the existing platform validation. Errors use `{code,message,timestamp}` and safe HTTP status responses. Maths codes cannot be joined or read using Bhajan's REST endpoints, or vice versa.

## WebSocket protocol

Use the existing `/ws` STOMP endpoint. CONNECT supplies `Authorization: Bearer <token>`. Subscribe to `/topic/rooms/{code}` and `/user/queue/game-events`. Incoming commands and subscriptions verify membership; outbound delivery is checked again after leaving/expiry. Dots commands are not allowed in quiz rooms.

Commands start `/app/rooms/{code}/`:

| Suffix | Body |
| --- | --- |
| `ready` | `{ "ready":true }` |
| `start` | `{}`; host only |
| `answer` | Answer object below |
| `play-again` | `{}`; host only after completion/cancellation |

```json
{
  "gameId": "match-uuid",
  "questionId": "question-uuid",
  "optionId": "selected-option-uuid",
  "submissionId": "unique-client-uuid"
}
```

Room events include `type`, `roomCode`, `gameId`, `version`, `timestamp`, `state`, and `data`. Events include `ROOM_UPDATED`, `PLAYER_JOINED`, `PLAYER_LEFT`, `PLAYER_READY`, `PLAYER_RECONNECTED`, `PLAYER_DISCONNECTED`, `HOST_CHANGED`, `GAME_STARTED`, `ROUND_STARTED`, `QUESTION_STARTED`, `QUESTION_ENDED`, `SCORE_UPDATED`, `ROUND_ENDED`, `TIE_BREAK_STARTED`, `GAME_ENDED`, `GAME_ERROR`, and `ROOM_EXPIRED`.

`ANSWER_ACCEPTED` and `ANSWER_REJECTED` are private. Acknowledgements contain question/option/submission IDs but do not reveal correctness. Rejections contain an error code/message. Broadcasts contain complete authoritative snapshots in room-version order. Clients ignore older versions and resynchronize on gaps, reconnect, rejected answers, or acknowledgement timeouts. No per-second timer broadcasts are sent; clients render absolute server deadlines with estimated clock offset.

Snapshots retain shared quiz fields (`settings` contains generic counts/timing) and add `gameType`, `mathsSettings`, final `statistics`, and `durationSeconds`. Active questions contain only ID, text, category, difficulty, options `{id,text}`, start time, and deadline. Reveal/completed questions may additionally include `correctOptionId`, `winnerId`, and `explanation`.

Final per-player statistics distinguish accepted correct/winning submissions, incorrect submissions, and questions closed without a submission (including spectated tie-breaks). Average response is calculated only over accepted submissions, measured by server time. Longest streak counts consecutive question wins. `roundScores` contains Round 1, Round 2, and tie-break points.

## Persistence and operations

The existing `game_sessions` and `game_session_players` tables store results with game type `MATHS_MAYHEM`. V6 adds `maths_match_audits`, containing settings, generated questions (including correct options, exact answers, operands, and generator version), accepted attempts/order/timestamps, winners per question, and points. Reserved unused tie-break questions are also retained in that internal audit. This avoids dependencies on the Bhajan question-bank foreign keys.

All rows save transactionally at completion, with the game UUID preventing duplicate result records. No database write occurs per answer. Failed saves retry in cleanup; replay waits for results to save. Audit snapshots have no public endpoint. Final result reads require participation and the correct game type.

Active rooms, guest sessions, and pending save retries remain in memory and are lost on backend restart. Completed records persist, but guest-token loss/restart has no account-based history recovery flow. Use one backend instance; multi-instance scaling needs shared state/routing work. HTTPS/WSS, backups, monitoring, retention, and production load testing remain deployment work.

| Configuration | Default | Meaning |
| --- | --- | --- |
| `MATHS_EASY_MAX` | 30 | Easy general operand ceiling, minimum 20 |
| `MATHS_MEDIUM_MAX` | 200 | Medium general ceiling, at least easy |
| `MATHS_HARD_MAX` | 500 | Hard general ceiling, at least medium; maximum 10,000 |
| `MATHS_PRODUCT_MAX` | 40 | Hard multiplication ceiling, 12–60 |
| `MATHS_HARD_TERMS` | 4 | Hard BODMAS term count, 3 or 4 |
| `MATHS_CATEGORY_WEIGHTS` | empty | Optional `ADDITION:2,FRACTION:1` weights (1–5); others weigh 1 |
| `TIE_BREAK_LIMIT` | 5 | Maximum sudden-death questions |
| `START_SECONDS` / `REVEAL_SECONDS` / `TRANSITION_SECONDS` | 3 / 4 / 8 | Shared quiz transitions |
| `RECONNECT_GRACE_SECONDS` | 60 | Shared resume window |
| `ROOM_IDLE_SECONDS` / `EMPTY_ROOM_SECONDS` | 1800 / 120 | Shared expiration |
| `MAX_ROOMS` / `MAX_PLAYERS` | 500 / 20 | Platform limits |

Small factors, roots, and powers use category-specific ceilings to keep mental calculations reasonable. The environment variables above tune the general arithmetic ranges, expression complexity, and category distribution; additional strategy-specific tuning lives in `MathGenerator.Config` and the strategies.

## Verification

```powershell
npm.cmd run lint
npx.cmd tsc --noEmit
npm.cmd run build
mvn.cmd -f backend/pom.xml verify
node scripts/qa-maths.mjs
node scripts/qa-maths-protocol.mjs
```

Tests generate **96,000 questions** (2,000 for each category/difficulty pair across both rounds), independently calculate exact answers, verify option uniqueness and canonical fractions, check display/solution steps and bounded operands, reproduce seeded questions, and build maximum-size single-category decks. The shared quiz contract also runs with the generated provider, including simultaneous answers, stale/duplicate submissions, timer races, tie-breaks, reconnect, cleanup, and replay. Maths-specific tests verify all-wrong early closure, omission of secret DTO fields, and final statistics.

PostgreSQL integration applies all six migrations and verifies transactional audit/results records, idempotency, and game-boundary access. Set `TEST_DATABASE_URL`, `TEST_DATABASE_USER`, and `TEST_DATABASE_PASSWORD` to a dedicated test database to run without Docker. Docker Testcontainers tests skip when the engine is unavailable. Never use production data.

Browser scripts need Playwright/Chromium and both services running. Override `PLAYWRIGHT_MODULE`, `CHROME_PATH`, `BASE_URL`, and `BATTLE_API_URL` as needed. The UI script uses two independent contexts, verifies MathML, keyboard answers, reload/answer restoration, both rounds, tie-break, results, fresh replay, and all-wrong early close. It captures 1440/1024/768/390 layouts under `artifacts/maths/`. The protocol script races two real STOMP clients through a default-length match, sends duplicate/invalid/stale answers, and checks exactly one award per question and cross-room/game authorization. Run browser suites sequentially to respect the shared development IP rate limit.

### Local verification results

Frontend lint, TypeScript, and production build passed. Maven verify reported **212 tests: 206 passed, zero failures/errors, six Docker-only tests skipped**. Local PostgreSQL integration passed against all six migrations.

The two-browser UI test passed at all four viewport widths with no page exceptions or horizontal overflow. It verified both rounds, a sudden-death winner, keyboard input, MathML fractions, reload with a locked answer, saved results, fresh rematch, and all-wrong early closure. Desktop/mobile screenshots were visually inspected and the answer-reveal layout refined.

The live STOMP concurrency test completed **20 questions / 2,000 total points**, racing two correct submissions plus duplicates per question. Invalid options, stale match IDs, cross-room subscriptions, and cross-game REST access were rejected. Results persisted. Evidence is in `artifacts/maths/browser-report.json`, `protocol-report.json`, and `verify.log`. These are local functional checks, not production load testing.

Both existing games passed their two-browser regression scripts: Bhajan's two rounds, tie-break, reconnect, and saved results; Dots' complete 24-move match, double-box captures, reconnect, rematch, resignation, and persistence.
## Shared moderation

Maths Mayhem uses the platform-wide [lobby moderation API and WebSocket contract](room-moderation.md), including persistent guest identities, host kick controls, room-scoped restrictions and removal redirects.

