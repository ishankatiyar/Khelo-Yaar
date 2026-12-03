# Shared lobby moderation

Hosts can remove another player from the lobby using the red person-minus button beside their name. The confirmation dialog supports Cancel, keyboard focus, a pending state and recoverable errors. No player is removed optimistically. Bhajan Battle, Maths Mayhem and Dots & Boxes use the same control, endpoint, service and removal handler. Rapid Fire and the other homepage placeholders are not live multiplayer implementations yet.

## Identity and API

`POST /api/v1/guest-sessions` returns HTTP 201 with `{ token, id, expiresAt }`. This opaque, server-issued anonymous identity is separate from a room membership token. The browser stores it in `localStorage["khelo:guest"]` and sends `X-Guest-Token: <token>` when creating or joining any game. Issuance is coordinated between browser tabs with the Web Locks API when available. Guest tokens last 30 days; the server stores only their SHA-256 hashes in memory. Invalid or expired identity tokens return 401 `GUEST_IDENTITY_EXPIRED`. Existing API clients that omit the header retain the previous fresh-anonymous-player behavior.

`DELETE /api/v1/rooms/{roomCode}/players/{playerId}` uses `Authorization: Bearer <acting player's room membership token>`. The URL identifies the target; the requester cannot supply a host ID. The existing request limiter and CORS policy apply; CORS allows DELETE and X-Guest-Token.

| Status | Meaning |
| --- | --- |
| 204 | Removed successfully; no body |
| 400 | Invalid target identifier or self-removal |
| 401 | Missing, invalid or expired membership credential |
| 403 | Requester is not the current host/member, or membership was revoked |
| 404 | Room or target no longer exists |
| 409 | Room is outside its eligible lobby state |

Errors use the existing structured response. Revoked memberships and same-identity join attempts return 403 `ROOM_REMOVED` with “You have been removed from this room by the host.” Existing historical-result authorization remains intact; a removed player can still read their previously completed results while their original credential remains valid.

## Atomic room mutation

`RoomSupport` registers each room as a `ManagedRoom` with a roster-change callback and authoritative snapshot supplier. `RoomModerationService.kickPlayer` locks that same room object used by game commands, start, leave, disconnection and cleanup. Under this lock it validates the current host, lobby phase and target, records both the revoked membership ID and guest identity in `RoomAccess`, removes the membership, clears ready/socket state, recalculates roster-dependent state, advances the version once and publishes events.

Quiz lobbies permit only `WAITING_FOR_PLAYERS`. Dots permits `WAITING_FOR_PLAYERS` and `READY`. Countdown, gameplay, pause, reveal, transitions and completed games reject removal until the game explicitly returns to its lobby. If start acquires the lock first, kick returns 409. If kick wins, start checks the new roster/readiness and cannot start with fewer than two players. Duplicate removal returns 404 without another mutation.

Restrictions belong to the room instance, not the invitation string or a match. Rematch/reset retains them. Normal room cleanup unregisters the room and releases its moderation state. No PostgreSQL schema changes, Redis, IP bans or fingerprinting are involved. Persisted historical matches are untouched.

## WebSocket contract

The moderation event envelope is `{ type, roomCode, roomId, gameType, version, timestamp, state, data }`. `roomId` identifies the room instance; `version` is shared with the existing game snapshots.

1. `/user/queue/game-events`: `REMOVED_FROM_ROOM`, sent privately after membership revocation. `state` is null and `data` contains `playerId`, `reason: "HOST_KICKED"`, and the display message.
2. `/topic/rooms/{code}`: `PLAYER_KICKED`, with the authoritative snapshot and `data: { playerId, playerName, kickedBy }`.
3. Same topic: `ROOM_UPDATED`, with the same version and authoritative snapshot.

The outbound channel interceptor checks membership on every delivered message, including existing subscriptions. Only a server-created, typed `RemovalDelivery` header for that exact authenticated player and room can pass the revoked-member gate, and only on the private game-event queue. Native STOMP string headers cannot create that Java object. Every other subsequent room message is dropped. Inbound subscription, ready, settings, start, answer/move and reconnect paths revalidate membership. There is no new STOMP kick command.

The shared frontend `roomRemoval` handler processes both the private event and `ROOM_REMOVED` from a reconnect check. It cancels room participation, deactivates the current room-only client, clears its pending state and sessionStorage membership, and replaces the location with the game's landing page. `RoomNotification` carries the explanatory notice through the navigation. The global localStorage guest identity remains. A future multiplexed transport should pass a disposer that only unsubscribes its room destinations, leaving platform-wide connections alive.

## Integrating a future game

- Implement `ManagedRoom` on its room aggregate, including lobby eligibility, members, host, version and a persistent-in-that-room `RoomAccess`.
- Register it through `RoomSupport.attach` at creation, supplying roster recalculation and the game's snapshot; release it on permanent deletion. All commands and cleanup must synchronize on the aggregate.
- Call `access.requireJoin(guestId)` before joining and `access.requireMembership(playerId)` on every room authorization path. Use the global guest token when creating/joining. Register the game's transport authorization in the existing shared gateway.
- Render `KickPlayerButton` in each lobby roster row with the viewer/host IDs, membership token and lobby status. No game-specific kick endpoint is needed.
- Use `platformRequest` for identity-aware registration and the shared `roomRemoval` handler for private events and reconnect errors. The shared quiz hook already provides the latter for quiz games.

## Anonymous identity limitations

This is a room-scoped restriction for a known guest identity, not account-level enforcement. Clearing browser storage, using another browser/private session, omitting the guest header in a custom client, or otherwise obtaining a completely new anonymous identity can bypass it. Identity expiry also produces a new identity. Backend restart loses active rooms, memberships and guest identities together; the browser renews its stale global identity on its next create/join. These limitations are intentional; no IP or device identity tracking is added.

## Verification

- `RoomModerationTest`: parameterized tests for all three games, permissions, every non-lobby phase, reset, room cleanup, duplicate requests, roster/capacity/ready state, same-identity restrictions, host migration, real start-versus-kick races, leave/disconnect races, and inbound/outbound socket revocation.
- `PostgresChecks`: HTTP DELETE after completed matches and returning to the lobby, with historical-result access verified after removal in all three games.
- `scripts/qa-moderation-protocol.mjs`: real REST/STOMP sessions; private delivery after revocation, a deliberately retained malicious subscription, rejected commands, rejoin blocking and other-room access.
- `scripts/qa-moderation-browser.mjs`: three independent browser contexts for each quiz and two players for Dots; host-only controls, confirmation/cancel, injected HTTP failure, successful removal, live rosters, readiness, redirect/notice, stale-credential refresh and preserved global identity. Screenshots at 1440, 1024, 768 and 390 px.

Run the scripts against the same backend URL used in the frontend build. Set `BASE_URL`, `BATTLE_API_URL`, and, when Playwright is not installed locally, `PLAYWRIGHT_MODULE`; `CHROME_PATH` is optional. Reports and screenshots are in `artifacts/moderation`. Standard checks are `npm run lint`, `npx tsc --noEmit`, `npm run build`, and `mvn verify` from `backend`. Set `TEST_DATABASE_URL`, `TEST_DATABASE_USER` and `TEST_DATABASE_PASSWORD` to run the local PostgreSQL integration suite when Docker is unavailable.
