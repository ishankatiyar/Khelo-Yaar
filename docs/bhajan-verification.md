# Verification record

Verified locally on 2026-11-30 with Java 21, Node 22, PostgreSQL 17 and Chrome via Playwright.

| Check | Outcome |
| --- | --- |
| Frontend ESLint | Passed |
| TypeScript `tsc --noEmit` | Passed |
| Next.js production build | Passed; homepage, landing, room and attribution routes |
| Maven `verify` and executable JAR | Passed; 85 test executions, zero failures/errors, four Docker-only skips |
| Local PostgreSQL integration | All four checks passed: migrations/JPA, deferred option constraint, complete persisted game/audit, CORS preflight |
| Unit/race/security checks | Passed: rooms, limits, membership, readiness, host actions, scoring, duplicate answers, timers, tie-breaks, reconnect, host migration, expiry, subscription restrictions and departed-subscriber filtering |
| Concurrent answers | 20-player unit race and repeated timeout races passed |
| Real WebSocket default game | Two clients raced correct answers across 20 questions; exactly 2,000 total points; results persisted |
| Two independent browser contexts | Both rounds, wrong/right answers, score carryover, reload/reconnect, sudden death, final 200/100 scores, saved result API and lobby reset passed |
| Responsive rendering | Landing and gameplay checked at 1440, 1024, 768 and 390 pixels; no horizontal overflow |
| Existing homepage regression | All four sizes and create/join validation, mock room, sound toggle passed |
| Docker Compose syntax/config | Passed `docker compose config --quiet` |
| Docker images / Compose runtime | Not executed: Docker engine unavailable; PostgreSQL was run locally instead |

`artifacts/bhajan/` contains desktop/mobile screenshots of landing, create dialog, lobby, gameplay, answer reveal, round transition and results, plus machine-readable browser/protocol reports. Screenshots were visually inspected; mobile quiz spacing was reduced while preserving readable Sanskrit and generous answer targets. Browser checks also caught and fixed CORS configuration, same-route invitation joining, a retained native-dialog interaction block, and stale form/answer state across navigation and replay.

The browser journey uses one question per round to deterministically exercise the tie-break path. A separate real STOMP protocol test verifies the default ten questions per round, fifteen-second timer and concurrent answers. Unit tests cover timeout and joint-winner paths. The PostgreSQL tests use a dedicated isolated database and real transactions; they do not substitute an H2 database.

To repeat: follow README setup, run frontend checks and Maven verification, then `node scripts/qa-browser.mjs`, `node scripts/qa-bhajan.mjs`, and `node scripts/qa-bhajan-protocol.mjs`. The protocol check needs Node 22's native WebSocket and takes approximately two minutes with default reveal intervals. Playwright tests require the optional tooling described in README. Start Docker to execute the Testcontainers variants, or supply dedicated local test database variables.

No public deployment, multiple-backend scale test, adversarial penetration test, exhaustive screen-reader audit, or expert Sanskrit editorial review was performed. The implementation's operational and content limitations are documented in the architecture and dataset notes.
