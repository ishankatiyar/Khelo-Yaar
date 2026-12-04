package com.kheloyaar.battle.platform.observability;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.*;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Assigns every request a correlation ID (echoed as X-Request-Id and placed in the logging MDC) and records its
 * latency and status in a fixed-size rolling window. The window is bounded (no allocation growth) and cheap to
 * update, so monitoring never competes with gameplay.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestObservabilityFilter extends OncePerRequestFilter {
    private static final Pattern VALID_ID = Pattern.compile("[A-Za-z0-9-]{8,64}");
    static final int WINDOW = 8192;
    private final long[] at = new long[WINDOW], micros = new long[WINDOW];
    private final short[] status = new short[WINDOW];
    private int next, size;
    private long total, total4xx, total5xx;
    private final long startedAt = System.currentTimeMillis();

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        String incoming = req.getHeader("X-Request-Id");
        String id = incoming != null && VALID_ID.matcher(incoming).matches() ? incoming : UUID.randomUUID().toString();
        MDC.put("correlationId", id);
        res.setHeader("X-Request-Id", id);
        long start = System.nanoTime();
        try {
            chain.doFilter(req, res);
        } finally {
            if (!"/ws".equals(req.getRequestURI()) && !"OPTIONS".equals(req.getMethod()))
                record(System.currentTimeMillis(), (System.nanoTime() - start) / 1000, res.getStatus());
            MDC.remove("correlationId");
        }
    }

    synchronized void record(long time, long durationMicros, int code) {
        at[next] = time; micros[next] = durationMicros; status[next] = (short) code;
        next = (next + 1) % WINDOW; if (size < WINDOW) size++;
        total++; if (code >= 500) total5xx++; else if (code >= 400) total4xx++;
    }

    public record Stats(long windowSeconds, int sampled, double requestsPerSecond, Double averageMs, Double p95Ms, Double p99Ms,
            Double clientErrorRate, Double serverErrorRate, long totalRequests, long total4xx, long total5xx, boolean windowFull) {}

    /** Statistics over the most recent {@code seconds} (bounded by the sample window). */
    public Stats stats(long seconds) {
        long now = System.currentTimeMillis(), from = now - seconds * 1000;
        long[] durations; int count = 0, c4 = 0, c5 = 0; long sum = 0; long oldest = now; long totals, t4, t5; int held;
        synchronized (this) {
            durations = new long[size]; held = size;
            for (int i = 0; i < size; i++) {
                if (at[i] < from) continue;
                durations[count++] = micros[i]; sum += micros[i]; oldest = Math.min(oldest, at[i]);
                if (status[i] >= 500) c5++; else if (status[i] >= 400) c4++;
            }
            totals = total; t4 = total4xx; t5 = total5xx;
        }
        // If the window wrapped inside the requested period, the effective period is shorter than requested.
        boolean full = held == WINDOW && oldest > from;
        double span = Math.max(1, (full ? now - oldest : Math.min(seconds * 1000, now - startedAt)) / 1000.0);
        if (count == 0) return new Stats(seconds, 0, 0, null, null, null, null, null, totals, t4, t5, full);
        var sorted = Arrays.copyOf(durations, count); Arrays.sort(sorted);
        return new Stats(seconds, count, count / span, sum / (double) count / 1000.0, percentile(sorted, .95), percentile(sorted, .99),
                c4 / (double) count, c5 / (double) count, totals, t4, t5, full);
    }

    private static double percentile(long[] sorted, double p) {
        int index = (int) Math.ceil(p * sorted.length) - 1;
        return sorted[Math.max(0, Math.min(sorted.length - 1, index))] / 1000.0;
    }
}
