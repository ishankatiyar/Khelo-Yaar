package com.kheloyaar.battle.platform.observability;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.core.AppenderBase;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Bounded, sanitized summary of recent WARN/ERROR log events since the last restart. Similar events are grouped
 * by fingerprint and counted. Messages are scrubbed of tokens, secrets, e-mail addresses and IP addresses, and
 * never include stack traces or request headers. Full logs remain in the hosting platform's log viewer.
 */
@Service
public class ErrorSummaryService {
    public record ErrorGroup(String fingerprint, String severity, String category, String component, String message,
            String correlationId, String gameType, String roomCode, Instant firstSeen, Instant lastSeen, long occurrences) {}

    static final int MAX_GROUPS = 200;
    private static final Pattern UUID_TEXT = Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    private static final List<Pattern> SCRUB = List.of(
            Pattern.compile("(?i)(bearer|basic)\\s+[A-Za-z0-9._~+/=-]+"),
            Pattern.compile("(?i)(password|passwd|secret|token|api[_-]?key|authorization|cookie|session)([\"']?\\s*[:=]\\s*)[^\\s,;\"'}]+"),
            Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"),
            Pattern.compile("\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b"),
            Pattern.compile("\\b[A-Za-z0-9_-]{32,}\\b"),
            Pattern.compile("jdbc:[^\\s]+"));
    private final LinkedHashMap<String,ErrorGroup> groups = new LinkedHashMap<>(64, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String,ErrorGroup> eldest) { return size() > MAX_GROUPS; }
    };
    private Appender appender;

    @PostConstruct
    void attach() {
        if (!(LoggerFactory.getILoggerFactory() instanceof LoggerContext context)) return;
        appender = new Appender();
        appender.setContext(context);
        appender.setName("kheloyaar-error-summary");
        appender.start();
        context.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME).addAppender(appender);
    }

    @PreDestroy
    void detach() {
        if (appender != null && LoggerFactory.getILoggerFactory() instanceof LoggerContext context) {
            context.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME).detachAppender(appender);
            appender.stop();
        }
    }

    public static String scrub(String text) {
        if (text == null) return "";
        String result = text;
        for (var p : SCRUB) result = p.matcher(result).replaceAll(m -> {
            if (UUID_TEXT.matcher(m.group()).matches()) return java.util.regex.Matcher.quoteReplacement(m.group()); // identifiers are not secrets
            return java.util.regex.Matcher.quoteReplacement(m.groupCount() >= 2 && m.group(2) != null ? m.group(1) + m.group(2) + "[redacted]" : "[redacted]");
        });
        result = result.replaceAll("[\\r\\n\\t]+", " ").strip();
        return result.length() > 300 ? result.substring(0, 300) + "…" : result;
    }

    void capture(ILoggingEvent event) {
        if (!event.getLevel().isGreaterOrEqual(Level.WARN)) return;
        IThrowableProxy error = event.getThrowableProxy();
        String category = error == null ? "LOGGED_" + event.getLevel() : simple(error.getClassName());
        String logger = event.getLoggerName();
        String component = component(logger);
        String message = scrub(event.getFormattedMessage() + (error != null && error.getMessage() != null ? " — " + error.getMessage() : ""));
        String fingerprint = Integer.toHexString(Objects.hash(event.getLevel().toString(), logger, category, scrub(event.getMessage())));
        var mdc = event.getMDCPropertyMap();
        var now = Instant.ofEpochMilli(event.getTimeStamp());
        synchronized (groups) {
            var old = groups.get(fingerprint);
            groups.put(fingerprint, new ErrorGroup(fingerprint, event.getLevel().toString(), category, component, message,
                    mdc.get("correlationId"), mdc.get("gameType"), mdc.get("roomCode"),
                    old == null ? now : old.firstSeen(), now, old == null ? 1 : old.occurrences() + 1));
        }
    }

    private static String simple(String className) { int dot = className.lastIndexOf('.'); return dot < 0 ? className : className.substring(dot + 1); }

    /** Maps a logger to a coarse component: game, dots, websocket, admin, analytics, database, framework. */
    static String component(String logger) {
        if (logger == null) return "unknown";
        if (logger.startsWith("com.kheloyaar.battle.")) {
            String rest = logger.substring("com.kheloyaar.battle.".length());
            int dot = rest.indexOf('.');
            return dot < 0 ? rest : rest.substring(0, dot);
        }
        if (logger.startsWith("org.hibernate") || logger.startsWith("com.zaxxer") || logger.startsWith("org.postgresql") || logger.startsWith("org.flywaydb")) return "database";
        if (logger.contains("websocket") || logger.contains("messaging")) return "websocket";
        return "framework";
    }

    public List<ErrorGroup> recent(String severity, String component, Instant since, int limit) {
        List<ErrorGroup> copy;
        synchronized (groups) { copy = new ArrayList<>(groups.values()); }
        return copy.stream()
                .filter(g -> severity == null || severity.isBlank() || g.severity().equalsIgnoreCase(severity))
                .filter(g -> component == null || component.isBlank() || g.component().equalsIgnoreCase(component))
                .filter(g -> since == null || !g.lastSeen().isBefore(since))
                .sorted(Comparator.comparing(ErrorGroup::lastSeen).reversed())
                .limit(Math.max(1, Math.min(limit, MAX_GROUPS))).toList();
    }

    private final class Appender extends AppenderBase<ILoggingEvent> {
        @Override protected void append(ILoggingEvent event) {
            try { capture(event); } catch (RuntimeException ignored) { /* never let monitoring break logging */ }
        }
    }
}
