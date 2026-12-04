// Browser QA for the admin dashboard. Requires the backend (with an admin provisioned) and the frontend running.
//   ADMIN_USER / ADMIN_PASSWORD   credentials of the provisioned administrator (never commit them)
//   BASE_URL (default http://localhost:3000), BATTLE_API_URL (default http://localhost:8080)
//   PLAYWRIGHT_MODULE (module URL/path for playwright or playwright-core), CHROME_PATH (browser executable)
import { mkdirSync, writeFileSync } from "node:fs";
const { chromium } = await import(process.env.PLAYWRIGHT_MODULE || "playwright");
const BASE = process.env.BASE_URL || "http://localhost:3000", API = process.env.BATTLE_API_URL || "http://localhost:8080";
const USER = process.env.ADMIN_USER, PASSWORD = process.env.ADMIN_PASSWORD;
if (!USER || !PASSWORD) throw new Error("Set ADMIN_USER and ADMIN_PASSWORD");
const OUT = "artifacts/admin"; mkdirSync(OUT, { recursive: true });
const report = { checks: [], pageErrors: [], consoleErrors: [] };
const check = (name, ok, detail = "") => { report.checks.push({ name, ok, detail }); console.log(`${ok ? "PASS" : "FAIL"} ${name}${detail ? " — " + detail : ""}`); if (!ok) process.exitCode = 1; };

const browser = await chromium.launch({ executablePath: process.env.CHROME_PATH || "C:/Program Files/Google/Chrome/Application/chrome.exe", headless: true });
const context = await browser.newContext({ viewport: { width: 1440, height: 1000 } });
const page = await context.newPage();
page.on("pageerror", e => report.pageErrors.push(e.message));
page.on("console", m => { if (m.type() === "error" && !/Failed to load resource|ERR_CONNECTION|WebSocket/.test(m.text())) report.consoleErrors.push(m.text()); });
const overflow = () => page.evaluate(() => document.documentElement.scrollWidth > innerWidth + 1);

// 1. Route protection and sign-in.
await page.goto(`${BASE}/admin/rooms`);
await page.waitForURL(/\/admin\/login/);
check("signed-out visitor is redirected to the login page", page.url().includes("/admin/login?next=%2Fadmin%2Frooms"));
await page.getByLabel("Username").fill(USER);
await page.getByLabel("Password").fill("definitely-wrong-password");
await page.getByRole("button", { name: /sign in/i }).click();
const loginError = page.locator(".a-login-card .a-banner.bad");
await loginError.waitFor();
check("invalid credentials show an error", /invalid username or password/i.test(await loginError.innerText()));
await page.screenshot({ path: `${OUT}/login-error.png` });
await page.getByLabel("Password").fill(PASSWORD);
await page.getByRole("button", { name: /sign in/i }).click();
await page.waitForURL(`${BASE}/admin/rooms`);
await page.getByRole("heading", { name: "Live rooms" }).waitFor();
check("login returns to the requested page", true);
const cookies = await context.cookies();
const session = cookies.find(c => c.name === "ky_admin_session");
check("session cookie is HttpOnly and SameSite=Strict", !!session && session.httpOnly && session.sameSite === "Strict");
check("no admin token in localStorage", await page.evaluate(() => !Object.keys(localStorage).some(k => /token|session|admin/i.test(k) && !/ky-admin-(tz|collapsed)/.test(k))));

// 2. Every page renders without errors at desktop width.
const pages = [["/admin", "Dashboard"], ["/admin/analytics", "Analytics & growth"], ["/admin/games", "Games"], ["/admin/rooms", "Live rooms"], ["/admin/matches", "Match history"],
  ["/admin/players", "Players"], ["/admin/reports", "Reports & feedback"], ["/admin/revenue", "Revenue & ads"], ["/admin/announcements", "Announcements"],
  ["/admin/system", "System health"], ["/admin/audit-logs", "Audit logs"], ["/admin/settings", "Settings"]];
for (const [path, title] of pages) {
  await page.goto(`${BASE}${path}`);
  await page.getByRole("heading", { level: 1, name: title }).waitFor();
  await page.waitForLoadState("networkidle");
  await page.waitForTimeout(400);
  const errors = await page.locator(".a-error").count();
  check(`${path} renders without data errors`, errors === 0, errors ? await page.locator(".a-error").first().innerText() : "");
  await page.screenshot({ path: `${OUT}/desktop${path.replace(/\//g, "-") || "-dashboard"}.png`, fullPage: true });
}
const body = await page.evaluate(() => document.body.innerText);
check("no question-editing interface exists", !/(add|create|edit|delete|import|export) question/i.test(body));

// 3. Responsive layouts.
for (const width of [1024, 768, 390]) {
  await page.setViewportSize({ width, height: 900 });
  for (const path of ["/admin", "/admin/rooms", "/admin/games", "/admin/analytics", "/admin/system"]) {
    await page.goto(`${BASE}${path}`); await page.waitForLoadState("networkidle"); await page.waitForTimeout(300);
    check(`${path} has no horizontal overflow at ${width}px`, !(await overflow()));
  }
  await page.goto(`${BASE}/admin`); await page.waitForLoadState("networkidle"); await page.waitForTimeout(500);
  await page.screenshot({ path: `${OUT}/dashboard-${width}.png`, fullPage: true });
}
await page.getByRole("button", { name: "Open navigation" }).click();
await page.getByRole("link", { name: "Players" }).click();
await page.getByRole("heading", { level: 1, name: "Players" }).waitFor();
check("mobile navigation opens and navigates", true);
await page.setViewportSize({ width: 1440, height: 1000 });

// 4. Sidebar collapse.
await page.goto(`${BASE}/admin`);
await page.getByRole("button", { name: "Collapse sidebar" }).click();
check("sidebar collapses", await page.locator(".a-shell.collapsed").count() === 1);
await page.screenshot({ path: `${OUT}/sidebar-collapsed.png` });
await page.getByRole("button", { name: "Expand sidebar" }).click();

// 5. Live room monitoring and closure (a real room created through the public API).
const guest = await (await fetch(`${API}/api/v1/guest-sessions`, { method: "POST" })).json();
const room = await (await fetch(`${API}/api/v1/bhajan-battle/rooms`, { method: "POST", headers: { "Content-Type": "application/json", "X-Guest-Token": guest.token },
  body: JSON.stringify({ name: "QA Host", avatar: "lotus", settings: { questionsPerRound: 1, questionSeconds: 15, maxPlayers: 4, category: "MIXED" } }) })).json();
const code = room.state.roomCode;
await page.goto(`${BASE}/admin/rooms`);
await page.getByLabel("Room code").fill(code);
await page.getByRole("button", { name: code }).click();
await page.getByRole("dialog", { name: `Room ${code}` }).waitFor();
await page.locator(".a-drawer").getByText("QA Host").first().waitFor();
check("room drawer shows host and never the session token", (await page.locator(".a-drawer").innerText()).includes("QA Host") && !(await page.content()).includes(room.token));
await page.screenshot({ path: `${OUT}/room-drawer.png` });
await page.getByRole("button", { name: "Close room" }).click();
const confirmDialog = page.locator("dialog.a-dialog");
check("closing requires a reason (confirm disabled)", await confirmDialog.getByRole("button", { name: "Close room" }).isDisabled());
await confirmDialog.getByLabel(/Reason/).fill("QA closure test");
await confirmDialog.getByRole("checkbox").check();
await page.screenshot({ path: `${OUT}/confirm-close.png` });
await confirmDialog.getByRole("button", { name: "Close room" }).click();
await page.locator(".a-toast").first().waitFor();
const gone = await fetch(`${API}/api/v1/bhajan-battle/rooms/${code}`, { headers: { Authorization: `Bearer ${room.token}` } });
check("closed room is gone and its credential revoked", gone.status !== 200, `status ${gone.status}`);

// 6. Game availability is enforced and shown publicly.
await page.goto(`${BASE}/admin/games`);
const card = page.locator(".a-card").filter({ has: page.getByRole("heading", { name: "Rapid Fire" }) }).first();
await card.getByLabel("Status").selectOption("MAINTENANCE");
await card.getByLabel("Public maintenance message").fill("QA: new question pack loading.");
await card.getByRole("button", { name: "Apply availability" }).click();
await confirmDialog.getByLabel(/Reason/).fill("QA maintenance test");
await confirmDialog.getByRole("button", { name: "Apply" }).click();
await page.locator(".a-toast").first().waitFor();
const blocked = await fetch(`${API}/api/v1/rapid-fire/rooms`, { method: "POST", headers: { "Content-Type": "application/json", "X-Guest-Token": guest.token },
  body: JSON.stringify({ name: "QA", avatar: "bolt", settings: { difficulty: "MIXED", categories: ["HISTORY"], questionsPerRound: 5, questionSeconds: 10, maxPlayers: 4 } }) });
check("maintenance blocks new Rapid Fire rooms on the backend", blocked.status === 503 && (await blocked.json()).code === "GAME_MAINTENANCE");
const publicPage = await context.newPage();
await publicPage.goto(`${BASE}/games/rapid-fire`); await publicPage.getByText("QA: new question pack loading.").waitFor({ timeout: 10000 });
check("players see the maintenance message", true);
await publicPage.screenshot({ path: `${OUT}/public-maintenance.png` });
await page.reload();
const card2 = page.locator(".a-card").filter({ has: page.getByRole("heading", { name: "Rapid Fire" }) }).first();
await card2.getByLabel("Status").selectOption("ENABLED");
await card2.getByRole("button", { name: "Apply availability" }).click();
await confirmDialog.getByRole("button", { name: "Apply" }).click();
await page.locator(".a-toast").first().waitFor();

// 7. Announcements render as plain text on the public site.
await page.goto(`${BASE}/admin/announcements`);
await page.getByRole("button", { name: "New announcement" }).click();
await page.getByLabel("Title").fill("<img src=x onerror=alert(1)> QA tournament");
await page.getByLabel(/^Message/).fill("Join the QA tournament tonight!");
await page.getByRole("button", { name: "Publish" }).click();
await page.locator(".a-toast").first().waitFor();
await publicPage.goto(BASE); await publicPage.waitForTimeout(1500);
await publicPage.reload(); await publicPage.getByText("Join the QA tournament tonight!").waitFor({ timeout: 10000 });
check("announcement shows on the homepage as text, not HTML", await publicPage.locator(".platform-notice img").count() === 0 && (await publicPage.locator(".platform-notice").first().innerText()).includes("<img"));
await publicPage.screenshot({ path: `${OUT}/public-announcement.png` });
await page.reload();
await page.getByRole("row").filter({ hasText: "QA tournament" }).getByRole("button", { name: "Archive" }).click();
await confirmDialog.getByRole("button", { name: "Archive" }).click();

// 8. Public feedback reaches the reports queue.
await publicPage.goto(`${BASE}/games/dots-and-boxes`);
await publicPage.getByRole("button", { name: "Feedback" }).click();
await publicPage.getByLabel("DETAILS").fill("QA feedback: the board colours are lovely.");
await publicPage.getByRole("button", { name: "SEND" }).click();
await publicPage.getByText("THANKS, YAAR!").waitFor();
check("player can submit feedback", true);
await page.goto(`${BASE}/admin/reports`);
await page.getByText("QA feedback: the board colours are lovely.").first().waitFor();
check("feedback appears in the admin reports queue", true);

// 9. Audit trail and logout.
await page.goto(`${BASE}/admin/audit-logs`);
await page.waitForLoadState("networkidle");
const audit = await page.locator("table").innerText();
check("audit log records the room closure and game change", /Room closed/.test(audit) && /Game maintenance enabled/.test(audit));
await page.getByRole("button", { name: "Sign out" }).click();
await page.waitForURL(/\/admin\/login/);
await page.goto(`${BASE}/admin`); await page.waitForURL(/\/admin\/login/);
const me = await page.evaluate(() => fetch("/admin-api/auth/me").then(r => r.status));
check("after logout the admin API rejects the browser", me === 401);

check("no uncaught page errors", report.pageErrors.length === 0, report.pageErrors.join(" | "));
writeFileSync(`${OUT}/browser-report.json`, JSON.stringify(report, null, 2));
await browser.close();
