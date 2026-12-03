# REST and WebSocket protocol

Lobby removal, global guest identity headers and the shared `REMOVED_FROM_ROOM` / `PLAYER_KICKED` events are documented in [Shared lobby moderation](room-moderation.md). These apply to all live games.

REST base: `/api/v1/bhajan-battle`. JSON requests and responses. Protected calls use `Authorization: Bearer <guest-token>`. UUIDs are strings; timestamps are UTC ISO-8601.

| Method | Path | Access and behavior |
| --- | --- | --- |
| POST | `/rooms` | Public; creates host; 201 registration |
| POST | `/rooms/{code}/join` | Invitation, lobby only; 201 registration |
| GET | `/rooms/{code}` | Member; safe authoritative snapshot |
| PATCH | `/rooms/{code}/settings` | Host, lobby only; resets readiness |
| POST | `/rooms/{code}/leave` | Member; releases seat; 204 |
| POST | `/rooms/{code}/reconnect` | Member within grace; snapshot and own answer |
| GET | `/games/{id}/results` | Participating guest; saved final snapshot |
| GET | `/categories` | Public; availability and supported round size |

Create body:

```json
{"name":"Aarav","avatar":"lotus","settings":{"questionsPerRound":10,"questionSeconds":15,"maxPlayers":20,"category":"MIXED"}}
```

Join: `{"name":"Meera","avatar":"feather"}`. Settings PATCH takes the settings object directly. Avatars: `lotus`, `flute`, `diya`, `feather`, `sun`, `temple`. Categories: `MIXED`, `PRAANDHAN`, `MANGALACHARAN`, `NARAYAN_KAVACH`. Query availability rather than hardcoding enabled options.

Registration: `{token, playerId, expiresAt, state}`. Reconnect: `{state, selectedOptionId, submitted}`. Reconnect REST restores state; STOMP CONNECT marks the socket connected. Never log the token or include it in invitation URLs.

Errors: `{code, message}`. Statuses: 400 invalid input/state/configuration, 401 invalid/expired token, 403 authorization, 404 absent room, 429 rate limit with Retry-After, 503 room capacity. Example codes: `INVALID_ROOM_CODE`, `INSUFFICIENT_QUESTIONS`, `NOT_READY`, `ALREADY_ANSWERED`, `QUESTION_CLOSED`, `TIME_UP`, `IDEMPOTENCY_CONFLICT`, `RECONNECT_EXPIRED`.

## STOMP

Native endpoint: `ws://localhost:8080/ws` (WSS for HTTPS). Put Authorization in STOMP CONNECT headers. The browser Origin must match configuration. Heartbeats are ten seconds. No SockJS is required.

Subscribe to `/topic/rooms/{code}` and `/user/queue/game-events`, then call REST reconnect for a fresh snapshot and your own locked answer. Ignore older state versions. Re-subscribe and restore state after reconnecting.

| SEND destination | Body |
| --- | --- |
| `/app/rooms/{code}/ready` | `{"ready":true}` |
| `/app/rooms/{code}/start` | `{}`; host only |
| `/app/rooms/{code}/answer` | `{gameId, questionId, optionId, submissionId}` UUID strings |
| `/app/rooms/{code}/play-again` | `{}`; host only, completed/cancelled |

Generate one submission UUID per answer, reuse it only for retries of that exact submission. Do not send player identities, scores, correctness or timestamps. Wrong answers consume the attempt and are acknowledged as locked. Later submissions after the first correct answer are rejected.

Room event envelope: `{type, roomCode, gameId, version, timestamp, state, data}`. Room events carry a complete safe `GameView` snapshot. This includes settings, host, roster, scores, ranks, round/question number, absolute state deadline, question, contenders, winners and resultsSaved. See `GameView.java` and frontend `lib/types.ts` for full DTOs.

Question fields include ID, text, category, difficulty, language, four shuffled `{id,text}` options, startedAt and answer deadline. Correct option, winner, explanation and source/rights fields are null until reveal/completion. No frontend score reducer decides results. `deadline` at snapshot level refers to the current state's countdown; the question's deadline remains its original answer deadline during reveal.

Room events: `PLAYER_JOINED`, `PLAYER_LEFT`, `PLAYER_DISCONNECTED`, `PLAYER_RECONNECTED`, `HOST_CHANGED`, `ROOM_UPDATED`, `PLAYER_READY`, `GAME_STARTED`, `ROUND_STARTED`, `QUESTION_STARTED`, `QUESTION_ENDED`, `SCORE_UPDATED`, `ROUND_ENDED`, `TIE_BREAK_STARTED`, `GAME_ENDED`, `GAME_ERROR`, `ROOM_EXPIRED`. Each increments the room version.

Private `ANSWER_ACCEPTED` contains room/game/version, timestamp and `{questionId, optionId, submissionId}` with no snapshot. Private command errors use `ANSWER_REJECTED` with timestamp and `{code,message}`; malformed commands may lack game/room/version. Authentication/subscription failures produce STOMP ERROR and disconnect.

Tie-breaks use round 3 and `contenders` for eligible players. Final `winners` may contain multiple IDs. Ranks use competition ranking (1,1,3). Correct answers equal questions won because first correct closes the question. `resultsSaved` gates replay and may change after a persistence retry. Player names/IDs, scores and connection status are visible to authorized room members.
