package com.kheloyaar.battle.admin.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kheloyaar.battle.admin.dto.PageResult;
import com.kheloyaar.battle.common.GameException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Advertising revenue (read-only, via the official AdSense Management API v2 when credentials are configured) and
 * manually recorded operating expenses. Revenue is never estimated or scraped: without credentials the response
 * says the integration is not configured. Amounts in different currencies are never converted or summed together.
 */
@Service
public class RevenueService {
    public static final List<String> CATEGORIES = List.of("HOSTING", "DATABASE", "DOMAIN", "MONITORING", "INFRASTRUCTURE", "OTHER");
    public record Expense(UUID id, String category, BigDecimal amount, String currency, LocalDate billingDate, String description, Instant createdAt, Instant updatedAt) {}
    public record ExpenseDraft(String category, BigDecimal amount, String currency, LocalDate billingDate, String description) {}

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final Clock clock;
    private final String clientId, clientSecret, refreshToken, account;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private volatile String accessToken; private volatile Instant accessTokenExpiry = Instant.EPOCH;
    private final Map<String,Map.Entry<Instant,Map<String,Object>>> cache = new java.util.concurrent.ConcurrentHashMap<>();

    public RevenueService(JdbcTemplate jdbc, ObjectMapper json, Clock clock,
            @Value("${adsense.client-id:}") String clientId, @Value("${adsense.client-secret:}") String clientSecret,
            @Value("${adsense.refresh-token:}") String refreshToken, @Value("${adsense.account:}") String account) {
        this.jdbc = jdbc; this.json = json; this.clock = clock;
        this.clientId = clientId; this.clientSecret = clientSecret; this.refreshToken = refreshToken; this.account = account;
    }

    public boolean adsenseConfigured() {
        return !clientId.isBlank() && !clientSecret.isBlank() && !refreshToken.isBlank() && account.matches("accounts/pub-\\d{6,20}");
    }

    // ------------------------------------------------------------------ revenue summary
    public Map<String,Object> summary(ZoneId zone) {
        var today = LocalDate.now(clock.withZone(zone));
        var result = new LinkedHashMap<String,Object>();
        result.put("adsense", adsense(today));
        result.put("expenses", expenseSummary(today));
        result.put("placements", List.of());
        result.put("placementsNote", "This build has no advertisement placements. The global switch in Settings is stored for future placements; placements never appear during active gameplay.");
        return result;
    }

    private Map<String,Object> adsense(LocalDate today) {
        if (!adsenseConfigured()) return Map.of("configured", false,
                "note", "AdSense reporting is not configured. Set ADSENSE_CLIENT_ID, ADSENSE_CLIENT_SECRET, ADSENSE_REFRESH_TOKEN and ADSENSE_ACCOUNT on the backend to enable read-only reporting.");
        var key = "adsense|" + today;
        var hit = cache.get(key);
        if (hit != null && hit.getKey().isAfter(clock.instant())) return hit.getValue();
        Map<String,Object> value;
        try {
            var from = today.minusDays(89);
            JsonNode report = report(from, today, "DATE");
            value = parseDaily(report, today);
        } catch (Exception e) {
            LoggerFactory.getLogger(getClass()).warn("AdSense report request failed: {}", e.getMessage());
            value = Map.of("configured", true, "error", "The AdSense API request failed. Check the credentials and account ID; figures are unavailable until it succeeds.");
        }
        cache.put(key, Map.entry(clock.instant().plus(Duration.ofMinutes(30)), value));
        return value;
    }

    private String token() throws Exception {
        if (accessToken != null && clock.instant().isBefore(accessTokenExpiry)) return accessToken;
        String form = "client_id=" + enc(clientId) + "&client_secret=" + enc(clientSecret) + "&refresh_token=" + enc(refreshToken) + "&grant_type=refresh_token";
        var res = http.send(HttpRequest.newBuilder(URI.create("https://oauth2.googleapis.com/token")).timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(form)).build(), HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() != 200) throw new IllegalStateException("token endpoint returned " + res.statusCode());
        var body = json.readTree(res.body());
        accessToken = body.path("access_token").asText();
        accessTokenExpiry = clock.instant().plusSeconds(Math.max(60, body.path("expires_in").asLong(3600) - 120));
        return accessToken;
    }

    private JsonNode report(LocalDate from, LocalDate to, String dimension) throws Exception {
        var url = "https://adsense.googleapis.com/v2/" + account + "/reports:generate?dateRange=CUSTOM"
                + "&startDate.year=" + from.getYear() + "&startDate.month=" + from.getMonthValue() + "&startDate.day=" + from.getDayOfMonth()
                + "&endDate.year=" + to.getYear() + "&endDate.month=" + to.getMonthValue() + "&endDate.day=" + to.getDayOfMonth()
                + "&metrics=ESTIMATED_EARNINGS&metrics=PAGE_VIEWS&metrics=IMPRESSIONS&metrics=PAGE_VIEWS_RPM&metrics=IMPRESSIONS_RPM"
                + "&dimensions=" + dimension + "&reportingTimeZone=ACCOUNT_TIME_ZONE";
        var res = http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15)).header("Authorization", "Bearer " + token()).GET().build(), HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() != 200) throw new IllegalStateException("reports:generate returned " + res.statusCode());
        return json.readTree(res.body());
    }

    private Map<String,Object> parseDaily(JsonNode report, LocalDate today) {
        var headers = new ArrayList<String>(); String currency = null;
        for (var h : report.path("headers")) { headers.add(h.path("name").asText()); if (h.hasNonNull("currencyCode")) currency = h.path("currencyCode").asText(); }
        var days = new ArrayList<Map<String,Object>>();
        for (var row : report.path("rows")) {
            var cells = row.path("cells"); var m = new LinkedHashMap<String,Object>();
            for (int i = 0; i < headers.size(); i++) m.put(headers.get(i), cells.path(i).path("value").asText());
            days.add(m);
        }
        BigDecimal todayRev = BigDecimal.ZERO, yesterdayRev = BigDecimal.ZERO, monthRev = BigDecimal.ZERO; long impressions = 0, pageViews = 0;
        var trend = new ArrayList<Map<String,Object>>();
        for (var d : days) {
            var date = LocalDate.parse(String.valueOf(d.get("DATE")));
            var earnings = new BigDecimal(String.valueOf(d.getOrDefault("ESTIMATED_EARNINGS", "0")));
            if (date.equals(today)) todayRev = earnings;
            if (date.equals(today.minusDays(1))) yesterdayRev = earnings;
            if (date.getYear() == today.getYear() && date.getMonth() == today.getMonth()) {
                monthRev = monthRev.add(earnings);
                impressions += Long.parseLong(String.valueOf(d.getOrDefault("IMPRESSIONS", "0")));
                pageViews += Long.parseLong(String.valueOf(d.getOrDefault("PAGE_VIEWS", "0")));
            }
            trend.add(Map.of("date", date.toString(), "earnings", earnings));
        }
        var result = new LinkedHashMap<String,Object>();
        result.put("configured", true);
        result.put("currency", currency);
        result.put("today", todayRev); result.put("yesterday", yesterdayRev); result.put("monthToDate", monthRev);
        result.put("monthImpressions", impressions); result.put("monthPageViews", pageViews);
        result.put("pageRpm", pageViews == 0 ? null : monthRev.multiply(BigDecimal.valueOf(1000)).divide(BigDecimal.valueOf(pageViews), 2, RoundingMode.HALF_UP));
        result.put("impressionRpm", impressions == 0 ? null : monthRev.multiply(BigDecimal.valueOf(1000)).divide(BigDecimal.valueOf(impressions), 2, RoundingMode.HALF_UP));
        result.put("trend", trend);
        result.put("estimated", true);
        result.put("note", "AdSense reports estimated earnings; amounts become final after AdSense finalizes the month. Revenue by game requires URL channels in AdSense and is not available here.");
        return result;
    }

    private static String enc(String v) { return URLEncoder.encode(v, StandardCharsets.UTF_8); }

    // ------------------------------------------------------------------ expenses
    private Map<String,Object> expenseSummary(LocalDate today) {
        var monthStart = today.withDayOfMonth(1);
        var byCurrency = new ArrayList<Map<String,Object>>();
        jdbc.query("SELECT currency, sum(amount) FILTER (WHERE billing_date>=?) month_total, sum(amount) FILTER (WHERE billing_date>=?) year_total, sum(amount) all_total FROM operating_expenses GROUP BY currency ORDER BY currency",
                rs -> { byCurrency.add(Map.of("currency", rs.getString("currency"), "monthToDate", nz(rs.getBigDecimal("month_total")), "last12Months", nz(rs.getBigDecimal("year_total")), "allTime", nz(rs.getBigDecimal("all_total")))); },
                java.sql.Date.valueOf(monthStart), java.sql.Date.valueOf(today.minusMonths(12)));
        var monthly = new ArrayList<Map<String,Object>>();
        jdbc.query("SELECT to_char(date_trunc('month',billing_date),'YYYY-MM') m, currency, category, sum(amount) total FROM operating_expenses WHERE billing_date>=? GROUP BY 1,2,3 ORDER BY 1,2,3",
                rs -> { monthly.add(Map.of("month", rs.getString("m"), "currency", rs.getString("currency"), "category", rs.getString("category"), "total", rs.getBigDecimal("total"))); },
                java.sql.Date.valueOf(today.minusMonths(11).withDayOfMonth(1)));
        return Map.of("byCurrency", byCurrency, "monthly", monthly);
    }
    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    private Expense map(ResultSet rs, int i) throws SQLException {
        return new Expense(rs.getObject("id", UUID.class), rs.getString("category"), rs.getBigDecimal("amount"), rs.getString("currency"),
                rs.getDate("billing_date").toLocalDate(), rs.getString("description"), rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant());
    }

    public PageResult<Expense> expenses(String category, String currency, LocalDate from, LocalDate to, int page, int size) {
        var where = new StringBuilder(" WHERE 1=1"); var args = new ArrayList<Object>();
        if (category != null && !category.isBlank()) { where.append(" AND category=?"); args.add(category); }
        if (currency != null && !currency.isBlank()) { where.append(" AND currency=?"); args.add(currency.toUpperCase(Locale.ROOT)); }
        if (from != null) { where.append(" AND billing_date>=?"); args.add(java.sql.Date.valueOf(from)); }
        if (to != null) { where.append(" AND billing_date<=?"); args.add(java.sql.Date.valueOf(to)); }
        long total = jdbc.queryForObject("SELECT count(*) FROM operating_expenses" + where, Long.class, args.toArray());
        var pageArgs = new ArrayList<>(args); pageArgs.add(size); pageArgs.add((long) page * size);
        return new PageResult<>(jdbc.query("SELECT * FROM operating_expenses" + where + " ORDER BY billing_date DESC, created_at DESC LIMIT ? OFFSET ?", this::map, pageArgs.toArray()), page, size, total);
    }

    public Expense expense(UUID id) {
        var rows = jdbc.query("SELECT * FROM operating_expenses WHERE id=?", this::map, id);
        if (rows.isEmpty()) throw new GameException(HttpStatus.NOT_FOUND, "EXPENSE_NOT_FOUND", "Expense not found.");
        return rows.getFirst();
    }

    private ExpenseDraft validate(ExpenseDraft d) {
        if (d.category() == null || !CATEGORIES.contains(d.category())) throw GameException.bad("INVALID_EXPENSE", "Choose an expense category.");
        if (d.amount() == null || d.amount().signum() <= 0 || d.amount().compareTo(new BigDecimal("1000000000")) >= 0 || d.amount().scale() > 2)
            throw GameException.bad("INVALID_EXPENSE", "Enter a positive amount with at most two decimal places.");
        String currency = d.currency() == null ? "" : d.currency().strip().toUpperCase(Locale.ROOT);
        try { if (!currency.matches("[A-Z]{3}")) throw new IllegalArgumentException(); Currency.getInstance(currency); }
        catch (IllegalArgumentException e) { throw GameException.bad("INVALID_EXPENSE", "Use a valid three-letter ISO currency code, e.g. INR or USD."); }
        if (d.billingDate() == null || d.billingDate().isAfter(LocalDate.now(clock).plusYears(1)) || d.billingDate().isBefore(LocalDate.of(2020, 1, 1)))
            throw GameException.bad("INVALID_EXPENSE", "Choose a billing date between 2020 and one year from now.");
        String description = d.description() == null ? null : d.description().strip();
        if (description != null && (description.length() > 240 || description.chars().anyMatch(c -> c < 0x20))) throw GameException.bad("INVALID_EXPENSE", "Use a single-line description of at most 240 characters.");
        return new ExpenseDraft(d.category(), d.amount().setScale(2, RoundingMode.UNNECESSARY), currency, d.billingDate(), description == null || description.isEmpty() ? null : description);
    }

    public Expense create(ExpenseDraft draft) {
        var d = validate(draft); var id = UUID.randomUUID(); var now = Timestamp.from(clock.instant());
        jdbc.update("INSERT INTO operating_expenses(id,category,amount,currency,billing_date,description,created_at,updated_at) VALUES(?,?,?,?,?,?,?,?)",
                id, d.category(), d.amount(), d.currency(), java.sql.Date.valueOf(d.billingDate()), d.description(), now, now);
        return expense(id);
    }

    public Expense update(UUID id, ExpenseDraft patch) {
        var current = expense(id);
        var d = validate(new ExpenseDraft(patch.category() == null ? current.category() : patch.category(), patch.amount() == null ? current.amount() : patch.amount(),
                patch.currency() == null ? current.currency() : patch.currency(), patch.billingDate() == null ? current.billingDate() : patch.billingDate(),
                patch.description() == null ? current.description() : patch.description()));
        jdbc.update("UPDATE operating_expenses SET category=?,amount=?,currency=?,billing_date=?,description=?,updated_at=? WHERE id=?",
                d.category(), d.amount(), d.currency(), java.sql.Date.valueOf(d.billingDate()), d.description(), Timestamp.from(clock.instant()), id);
        return expense(id);
    }

    public Expense delete(UUID id) {
        var current = expense(id);
        jdbc.update("DELETE FROM operating_expenses WHERE id=?", id);
        return current;
    }
}
