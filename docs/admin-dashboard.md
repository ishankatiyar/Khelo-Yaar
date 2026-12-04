# Khelo Yaar admin dashboard

A single-owner operations console at `/admin`, built into the existing Next.js app and the existing Spring Boot backend (no extra service). It covers live rooms, match history, guest players and bans, reports, announcements, maintenance, analytics, revenue/expenses, system health and an append-only audit log.

Out of scope by design: multiple admins or roles, admin registration or invitations, and any question create/edit/delete/import/export. Question banks are still maintained through Flyway seed migrations and the existing importers. The dashboard shows question **statistics** only.

## Architecture

```
Browser ──/admin pages──▶ Next.js (client components)
        ──/admin-api/*──▶ Next.js route handler ──X-Admin-Proxy-Secret──▶ Spring Boot /api/v1/admin/**
                                                                          (AdminSecurityConfig, ROLE_ADMIN)
Game clients ──REST/STOMP──▶ Spring Boot game API ──PlatformHooks──▶ availability · bans · limits · analytics
```

- **Backend module** `backend/src/main/java/com/kheloyaar/battle/admin` holds `auth`, `security`, `audit`, `service`, `controller` and `dto`. The platform services shared with the public site live in `.../platform`: game catalog, configuration, bans, announcements, reports, analytics and observability.
- **Game registry.** `platform/GameCatalog` lists every game and the settings its engine supports. A new game appears in Games, Analytics, availability control and the public status automatically once it is added there.
- **Engine integration.** `GameService` and `DotsService` call a `PlatformHooks` interface at create, join, settings, start and connect time, and at lifecycle events. Hooks are setter-injected, so engine constructors and existing tests are unchanged. The admin room actions (`adminClose`, `adminCancelMatch`, `adminRemove`) run inside each engine under the room's own monitor. They cancel timers, persist the match as cancelled, revoke credentials, and notify players privately through the existing trusted `REMOVED_FROM_ROOM` channel.
- **Frontend.**
  - `app/admin/**` holds the pages, the components (`ui.tsx`, `viz.tsx`, lazily loaded Recharts in `charts.tsx`) and `lib/api.ts`.
  - `app/admin-api/[...path]/route.ts` is the same-origin proxy.
  - `proxy.ts` does an optimistic redirect to the login page and sets no-index/no-store headers. It is **not** the security boundary.
- **Public additions.** These live in `app/games/shared/` and are mounted in the root layout. They render nothing under `/admin`.
  - `platform-client.tsx`: the announcement/maintenance banner, the feedback dialog, and the analytics beacon.
  - `platform-status.ts`: availability and admin-configured room defaults.

## Security model

| Control | Implementation |
|---|---|
| Single account | `admin_account.id` is pinned to `1` by a CHECK constraint. There is no registration endpoint. |
| Password storage | BCrypt cost 12. Only a hash is ever configured. |
| Session | 256-bit random token in an `HttpOnly`, `SameSite=Strict`, `Secure` cookie (`ky_admin_session`). Only its SHA-256 is stored. It expires after 30 minutes idle and 12 hours absolute, or on logout or password change. |
| CSRF | Spring Security CSRF (cookie `ky_admin_csrf` sent back as the `X-CSRF-Token` header) on every state change, including login. The proxy also rejects cross-origin non-GET requests. |
| Brute force | 5 login attempts per minute per client and 30 per minute globally. After 8 consecutive failures the account locks for 15 minutes (both configurable). |
| 2FA | RFC 6238 TOTP (SHA-1, 30 s, 6 digits, ±1 step, replay-protected), plus 10 single-use recovery codes (SHA-256 stored). The TOTP seed is encrypted with AES-256-GCM using `ADMIN_DATA_KEY`. |
| Authorization | Separate `SecurityFilterChain` (`@Order(1)`) for `/api/v1/admin/**`. Everything except `GET /auth/csrf` and `POST /auth/login` requires `ROLE_ADMIN`, the only authority that exists. |
| Proxy gate | When `ADMIN_PROXY_SECRET` is set, admin requests without it get a 404, and only then is `X-Admin-Client-IP` trusted for rate limiting. |
| Transport | No CORS is granted for admin paths. Responses are `Cache-Control: no-store` with a restrictive CSP. |
| Audit | `admin_audit_logs` is append-only: triggers reject UPDATE, DELETE and TRUNCATE. Keys that look like credentials are stripped before storage. |
| Data minimisation | Monitoring DTOs never include session or guest tokens, or unrevealed answers. Error summaries are scrubbed of tokens, e-mail addresses, IPs and JDBC URLs. IP addresses and raw user agents are never stored. |

Guest-identity bans are a deterrent, not a guarantee. A guest identity is an anonymous browser credential, and clearing site data creates a new one. No device fingerprinting is used.

## Provisioning the administrator

1. **Generate a hash.** The password is read from the console or stdin, never from arguments.
   ```powershell
   mvn -f backend/pom.xml package -DskipTests
   java -cp backend/target/bhajan-battle-1.0.0.jar "-Dloader.main=com.kheloyaar.battle.admin.auth.AdminPasswordHashTool" org.springframework.boot.loader.launch.PropertiesLauncher
   ```
   Any BCrypt generator also works, for example `htpasswd -nbBC 12 "" 'your-password' | tr -d ':\n'`. `$2a$`, `$2b$` and `$2y$` hashes are all accepted.
2. Set `ADMIN_USERNAME` and `ADMIN_PASSWORD_HASH` on the **backend**. The account is created on first start only if none exists; the hash is ignored after that.
3. Optional, recommended: set `ADMIN_DATA_KEY` to 32 random bytes in base64 (`openssl rand -base64 32`) so 2FA can be enabled. Do not lose or rotate it while 2FA is on.
4. Sign in at `/admin/login`, then open **Settings → Account security** to enable two-factor authentication and store the recovery codes offline.
5. **Locked out?** Set `ADMIN_RESET_PASSWORD_HASH` to a new hash and restart. This replaces the password, disables 2FA, revokes all sessions and writes an audit entry. Remove the variable afterwards.

Never put any of these values in `NEXT_PUBLIC_*` variables, in the repository, or in frontend build arguments.

## Configuration

Backend:

| Variable | Default | Purpose |
|---|---|---|
| `ADMIN_USERNAME`, `ADMIN_PASSWORD_HASH` | — | First-start provisioning. |
| `ADMIN_RESET_PASSWORD_HASH` | — | Break-glass reset (remove after use). |
| `ADMIN_DATA_KEY` | — | Base64 32-byte key for the encrypted TOTP seed. |
| `ADMIN_PROXY_SECRET` | — | Shared secret with the frontend proxy. **Set it in production.** |
| `ADMIN_COOKIE_SECURE` | `true` | Set `false` only for plain-HTTP non-localhost development. |
| `ADMIN_SESSION_IDLE_MINUTES` / `ADMIN_SESSION_HOURS` | 30 / 12 | Session lifetimes. |
| `ADMIN_MAX_FAILED_LOGINS` / `ADMIN_LOCKOUT_MINUTES` | 8 / 15 | Account lockout. |
| `REQUIRE_GUEST_IDENTITY` | `true` | Room create/join must carry `X-Guest-Token`, which the official clients always send. Older test scripts that don't send it (`qa-bhajan-protocol.mjs`, `qa-maths-protocol.mjs`) need `false`. |
| `ADSENSE_CLIENT_ID`, `ADSENSE_CLIENT_SECRET`, `ADSENSE_REFRESH_TOKEN`, `ADSENSE_ACCOUNT` | — | Optional read-only AdSense Management API v2 reporting. `ADSENSE_ACCOUNT` looks like `accounts/pub-123…`. |
| `APP_ENVIRONMENT` | `RAILWAY_ENVIRONMENT_NAME` or `local` | Label shown in System Health. |

Frontend (server-only, read at runtime, so no rebuild is needed):

| Variable | Purpose |
|---|---|
| `ADMIN_API_ORIGIN` | Backend origin reachable from the Next.js server, e.g. `http://backend.railway.internal:8080`. Falls back to `NEXT_PUBLIC_BATTLE_API_URL`. |
| `ADMIN_PROXY_SECRET` | The same value as on the backend. |

### Railway

1. On **backend**, set `ADMIN_USERNAME`, `ADMIN_PASSWORD_HASH`, `ADMIN_DATA_KEY` and `ADMIN_PROXY_SECRET` (a long random string).
2. On **frontend**, set `ADMIN_PROXY_SECRET` (same value) and `ADMIN_API_ORIGIN`. Use Railway private networking (`http://<backend-service>.railway.internal:<port>`) so admin traffic never leaves the private network.
3. Redeploy both. Flyway applies `V10__admin_platform.sql` automatically. It only adds tables and a nullable `game_session_players.guest_id` column; no earlier migration is modified.
4. The proxy treats the **last** `X-Forwarded-For` entry as the client address, which is what Railway's edge appends. Behind a different proxy chain, review `clientAddress()` in `app/admin-api/[...path]/route.ts`.

## Metric definitions

- **Online players**: distinct guest identities with at least one open game WebSocket.
- **Active rooms**: rooms currently held by the in-memory room service (lobby, playing, or finished awaiting a rematch).
- **Active identity / DAU**: a guest identity with any recorded event in the period. Identities are not unique people.
- **New / returning**: identity created in the period, or active in the period but created before it.
- **Completed match**: reached its normal end (`GAME_COMPLETED` for quiz games, `COMPLETED` for Dots & Boxes).
- **Completion rate**: of matches *started* in the period, the share that completed. Abandonment uses the same cohort.
- **Rematch rate**: completed matches followed by a rematch in the same room within 30 minutes.
- **Session**: one browser tab, from first to last client event (heartbeat every minute while visible). Bots and headless browsers are excluded.
- **Funnel**: the browser-session stages (visit → game page) and the identity stages (room → started → completed → rematch) are each correlated. No percentage is shown across the boundary, because sessions and identities cannot be linked reliably.
- **Peak concurrent**: the highest one-minute sample of online identities.
- **Unavailable vs zero**: event-based values before instrumentation started are `null` and shown as *Unavailable*. Completed-match history comes from the result tables and goes back to the beginning.

Server events: `GUEST_SESSION_CREATED`, `ROOM_CREATED`, `ROOM_JOINED`, `ROOM_LEFT`, `ROOM_CLOSED`, `MATCH_STARTED`, `MATCH_PARTICIPANT`, `MATCH_COMPLETED`, `MATCH_CANCELLED`, `MATCH_ABANDONED`, `REMATCH_STARTED`, `PLAYER_DISCONNECTED`, `PLAYER_RECONNECTED`, `REPORT_SUBMITTED`.

Client events, allow-listed and never used for gameplay statistics: `PAGE_VIEWED`, `GAME_PAGE_VIEWED`, `SESSION_STARTED`, `SESSION_HEARTBEAT`, `SESSION_ENDED`, `INVITATION_SHARED`, `INVITATION_OPENED`, `INVITATION_JOINED`.

Events are queued in memory (bounded at 20 000; overflow is dropped and counted) and written in batches every 3 seconds. Raw events, load samples and long-expired identities are deleted daily once they are older than the configured retention (default 395 days). The audit log is kept permanently.

## Admin API (`/api/v1/admin`, via `/admin-api` from the browser)

| Area | Endpoints |
|---|---|
| Auth | `GET auth/csrf`, `POST auth/login` (`username`, `password`, optional `code` / `recoveryCode`), `POST auth/logout`, `GET auth/me`, `GET auth/security`, `POST auth/password`, `POST auth/mfa/setup`, `POST auth/mfa/confirm`, `POST auth/mfa/disable`, `POST auth/mfa/recovery-codes` |
| Dashboard | `GET dashboard?range=today\|yesterday\|7d\|30d\|90d\|custom&from&to&tz`, `GET dashboard/live` |
| Analytics | `GET analytics/overview`, `players`, `games`, `retention`, `acquisition`, `funnel` (same range params) |
| Games | `GET games`, `GET games/{type}`, `PATCH games/{type}/status` (`status`, `featured`, `displayOrder`, `maintenanceMessage`, `reason`), `PATCH games/{type}/settings` (`settings`), `GET games/{type}/question-statistics?days`, `GET games/{type}/questions/{id}` (read-only) |
| Rooms | `GET rooms?q&game&phase&minPlayers&maxPlayers&sort&page&size`, `GET rooms/{code}`, `POST rooms/{code}/close`, `POST rooms/{code}/cancel-match`, `POST rooms/{code}/players/{playerId}/remove` (all with `{reason}`) |
| Matches | `GET matches?q&game&status&from&to&sort&page&size`, `GET matches/{id}`, `POST matches/{id}/cancel` |
| Players | `GET players?q&online&banned&activeWithinDays&sort&page&size`, `GET players/{guestId}`, `POST players/{guestId}/ban` (`duration`: `15m`, `1h`, `24h`, `7d`, `custom` with `expiresAt`, or `indefinite`; plus `reason`), `POST players/{guestId}/unban` |
| Reports | `GET reports?status&type&priority&game&q&from&to&sort`, `GET reports/summary`, `GET reports/{id}`, `PATCH reports/{id}` (`status`, `priority`, `adminNotes`) |
| Revenue | `GET revenue`, `GET/POST expenses`, `PATCH/DELETE expenses/{id}` |
| Announcements | `GET announcements?state`, `POST announcements`, `PATCH announcements/{id}`, `POST announcements/{id}/archive` |
| System | `GET system/health`, `GET system/metrics`, `GET system/errors?severity&component&hours` |
| Audit & settings | `GET audit-logs?action&targetType&targetId&result&q&from&to&sort`, `GET audit-logs/actions`, `GET settings`, `PATCH settings` (enabling maintenance requires `confirmMaintenance: true`) |

Errors use the existing envelope `{code, message, timestamp}`. Lists return `{items, page, size, total}`, with `size` capped at 100.

Public additions: `GET /api/v1/platform/status`, `POST /api/v1/reports`, `POST /api/v1/analytics/events`.

## Behaviour notes

- **Disabling a game or entering maintenance** refuses new rooms, joins and match starts on the server. Matches already running finish, and players can still reconnect to them.
- **Closing a room** stops all timers and records any running match as `CANCELLED`. It notifies every member privately, removes the room and revokes its reconnect credentials. Match history is kept.
- **Removing a player.** From a lobby, this frees the seat and blocks that identity from rejoining. In a running quiz match, the player is recorded as having left and the match continues. In Dots & Boxes it counts as a forfeit to the opponent, the same rule as leaving.
- **Banning** blocks create, join, start and reconnect. It also removes any seat the identity currently holds, using the rules above.
- **Runtime settings** (reconnect grace, empty and idle expiry, capacity cap) apply immediately. The cleanup check interval itself is fixed.
- **Room-form defaults** set by the admin are pre-selected in each game's form when that form offers the value. Allowed-value restrictions are enforced by the server, with a clear error.

## Testing

```powershell
mvn -f backend/pom.xml verify                              # unit tests; Postgres-backed tests skip without a database
$env:TEST_DATABASE_URL='jdbc:postgresql://127.0.0.1:5432/kheloyaar_test'   # dedicated test DB only
mvn -f backend/pom.xml verify                              # + LocalPostgresAdminIntegrationTest, LocalPostgresIntegrationTest
npm run lint; npx tsc --noEmit; npm run build
$env:ADMIN_USER='…'; $env:ADMIN_PASSWORD='…'; node scripts/qa-admin.mjs   # browser QA (needs Playwright, see README)
```

- `AdminRoomOperationsTest` covers closure, removal and cancellation across all three engines, including races against start and gameplay.
- `PlatformEnforcementTest` covers availability, maintenance, limits, bans with expiry, runtime limits and lifecycle events.
- `AdminApiChecks` exercises the HTTP security chain, TOTP, rate limiting and lockout, enforcement through the public API, reports, announcements, the append-only audit log, analytics across timezone boundaries, and a smoke test of every read endpoint.

## Known limitations

- Live rooms are in memory (unchanged). Error summaries and WebSocket counters reset on restart; use the hosting platform's logs for long-term history.
- Analytics begin at deployment and nothing earlier is reconstructed. Matches persisted before this release have no `guest_id` link.
- The AdSense client is implemented against the documented API but has **not been exercised against a live AdSense account**. Revenue by game requires AdSense URL channels and is not shown.
- This build has no advertisement placements. The ads switch is stored for future placements.
- Railway host metrics are not integrated (no Railway API credentials). Geography is not collected.
- There is no QR code for 2FA enrolment (to avoid a dependency). The setup key and an `otpauth://` link are shown instead.
