package com.kheloyaar.battle.admin.audit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kheloyaar.battle.admin.dto.PageResult;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.regex.Pattern;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * Append-only administrative audit trail. Values are sanitized before storage: any key that looks like a credential
 * (password, token, secret, code, hash, cookie) is dropped, so secrets can never be written even by mistake.
 * The table itself rejects UPDATE/DELETE/TRUNCATE via triggers.
 */
@Service
public class AuditService {
    public record Entry(UUID id, Instant occurredAt, String action, String actor, String targetType, String targetId,
            String result, String reason, Object previousValues, Object updatedValues, String correlationId) {}

    private static final Pattern SENSITIVE = Pattern.compile("(?i).*(password|token|secret|recovery|otp|totp|hash|cookie|credential|apikey|api_key).*|(?i)(code|codes|mfacode)");
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final Clock clock;

    public AuditService(JdbcTemplate jdbc, ObjectMapper json, Clock clock) { this.jdbc = jdbc; this.json = json; this.clock = clock; }

    public static String currentActor() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof com.kheloyaar.battle.admin.security.AdminPrincipal p ? p.username() : "anonymous";
    }

    public void success(String action, String targetType, Object targetId, String reason, Object before, Object after) {
        record(action, currentActor(), targetType, targetId, "SUCCESS", reason, before, after);
    }

    public void record(String action, String actor, String targetType, Object targetId, String result, String reason, Object before, Object after) {
        try {
            jdbc.update("INSERT INTO admin_audit_logs(id,occurred_at,action,actor,target_type,target_id,result,reason,previous_values,updated_values,correlation_id) VALUES(?,?,?,?,?,?,?,?,?::jsonb,?::jsonb,?)",
                    UUID.randomUUID(), Timestamp.from(clock.instant()), action, truncate(actor, 64), targetType, targetId == null ? null : truncate(String.valueOf(targetId), 100),
                    result, reason == null ? null : truncate(reason, 1000), toJson(before), toJson(after), MDC.get("correlationId"));
        } catch (RuntimeException e) {
            // Auditing must not silently disappear: log loudly (it surfaces in System Health) but do not mask the action's outcome.
            LoggerFactory.getLogger(getClass()).error("Audit record could not be written for action {}", action, e);
        }
    }

    private String toJson(Object value) {
        if (value == null) return null;
        try { return json.writeValueAsString(sanitize(json.convertValue(value, Object.class))); }
        catch (Exception e) { return "{\"unserializable\":true}"; }
    }

    @SuppressWarnings("unchecked")
    static Object sanitize(Object value) {
        if (value instanceof Map<?,?> map) {
            var clean = new LinkedHashMap<String,Object>();
            map.forEach((k, v) -> { if (!SENSITIVE.matcher(String.valueOf(k)).matches()) clean.put(String.valueOf(k), sanitize(v)); });
            return clean;
        }
        if (value instanceof List<?> list) return list.stream().map(AuditService::sanitize).toList();
        if (value instanceof String s) return truncate(s, 1000);
        return value;
    }

    private static String truncate(String s, int max) { return s.length() > max ? s.substring(0, max) : s; }

    public PageResult<Entry> search(String action, String targetType, String targetId, String result, Instant from, Instant to,
            String query, boolean ascending, int page, int size) {
        var where = new StringBuilder(" WHERE 1=1");
        var args = new ArrayList<Object>();
        if (action != null && !action.isBlank()) { where.append(" AND action=?"); args.add(action); }
        if (targetType != null && !targetType.isBlank()) { where.append(" AND target_type=?"); args.add(targetType); }
        if (targetId != null && !targetId.isBlank()) { where.append(" AND target_id=?"); args.add(targetId); }
        if (result != null && !result.isBlank()) { where.append(" AND result=?"); args.add(result); }
        if (from != null) { where.append(" AND occurred_at>=?"); args.add(Timestamp.from(from)); }
        if (to != null) { where.append(" AND occurred_at<?"); args.add(Timestamp.from(to)); }
        if (query != null && !query.isBlank()) {
            where.append(" AND (action ILIKE ? OR target_id ILIKE ? OR reason ILIKE ?)");
            String like = "%" + query.strip().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            args.add(like); args.add(like); args.add(like);
        }
        long total = jdbc.queryForObject("SELECT count(*) FROM admin_audit_logs" + where, Long.class, args.toArray());
        var pageArgs = new ArrayList<>(args); pageArgs.add(size); pageArgs.add((long) page * size);
        var rows = jdbc.query("SELECT * FROM admin_audit_logs" + where + " ORDER BY occurred_at " + (ascending ? "ASC" : "DESC") + " LIMIT ? OFFSET ?", (rs, i) -> new Entry(
                rs.getObject("id", UUID.class), rs.getTimestamp("occurred_at").toInstant(), rs.getString("action"), rs.getString("actor"),
                rs.getString("target_type"), rs.getString("target_id"), rs.getString("result"), rs.getString("reason"),
                parse(rs.getString("previous_values")), parse(rs.getString("updated_values")), rs.getString("correlation_id")), pageArgs.toArray());
        return new PageResult<>(rows, page, size, total);
    }

    public List<String> actions() { return jdbc.queryForList("SELECT DISTINCT action FROM admin_audit_logs ORDER BY action LIMIT 200", String.class); }

    private Object parse(String text) {
        if (text == null) return null;
        try { return json.readValue(text, Object.class); } catch (Exception e) { return null; }
    }
}
