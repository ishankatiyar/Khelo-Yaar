package com.kheloyaar.battle.admin.security;

import com.kheloyaar.battle.admin.auth.*;
import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.security.RateLimiter;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.springframework.context.annotation.*;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.*;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Security for {@code /api/v1/admin/**}, separate from the guest/game chain. The browser reaches these endpoints
 * only through the same-origin Next.js proxy, so no CORS is granted. Authentication is a server-side session in an
 * HttpOnly, SameSite=Strict cookie; every state-changing request additionally needs a CSRF token. The only
 * authority that exists is ROLE_ADMIN.
 */
@Configuration
public class AdminSecurityConfig {
    public static final String SESSION_COOKIE = "ky_admin_session";
    public static final String CSRF_COOKIE = "ky_admin_csrf";
    public static final String CSRF_HEADER = "X-CSRF-Token";
    public static final String CLIENT_KEY = "kheloyaar.adminClientKey";
    private static final Pattern IP = Pattern.compile("[0-9A-Fa-f:.]{2,45}");

    @Bean
    CookieCsrfTokenRepository adminCsrfRepository(AdminProperties properties) {
        var repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookieName(CSRF_COOKIE);
        repository.setHeaderName(CSRF_HEADER);
        repository.setCookiePath("/");
        repository.setCookieCustomizer(c -> c.sameSite("Strict").secure(properties.cookieSecure()));
        return repository;
    }

    @Bean @Order(1)
    SecurityFilterChain adminChain(HttpSecurity http, AdminSessionService sessions, AdminProperties properties, RateLimiter limiter,
            CookieCsrfTokenRepository csrfRepository) throws Exception {
        return http.securityMatcher("/api/v1/admin/**")
                .cors(c -> c.disable())
                .csrf(c -> c.csrfTokenRepository(csrfRepository).csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler()))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .formLogin(f -> f.disable()).httpBasic(b -> b.disable()).logout(l -> l.disable()).requestCache(r -> r.disable())
                .headers(h -> h.contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'none'; frame-ancestors 'none'")))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/auth/csrf").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/admin/auth/login").permitAll()
                        .anyRequest().hasRole("ADMIN"))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) -> json(res, 401, "ADMIN_AUTH_REQUIRED", "Sign in to continue."))
                        .accessDeniedHandler((req, res, ex) -> {
                            if (ex instanceof CsrfException) json(res, 403, "CSRF_REJECTED", "Your security token expired. Refresh the page and try again.");
                            else json(res, 403, "FORBIDDEN", "You do not have access to this resource.");
                        }))
                .addFilterBefore(new GateFilter(properties, limiter), CsrfFilter.class)
                .addFilterBefore(new SessionFilter(sessions), UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    static void json(HttpServletResponse res, int status, String code, String message) throws IOException {
        res.setStatus(status);
        res.setContentType("application/json");
        res.setHeader("Cache-Control", "no-store");
        res.getWriter().write("{\"code\":\"" + code + "\",\"message\":\"" + message.replace("\"", "'") + "\"}");
    }

    /** Proxy authentication (when configured), trusted client address resolution and coarse rate limiting. */
    static final class GateFilter extends OncePerRequestFilter {
        private final AdminProperties properties; private final RateLimiter limiter;
        GateFilter(AdminProperties properties, RateLimiter limiter) { this.properties = properties; this.limiter = limiter; }
        @Override protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
            boolean viaProxy = false;
            if (properties.proxyRequired()) {
                String supplied = req.getHeader("X-Admin-Proxy-Secret");
                viaProxy = supplied != null && MessageDigest.isEqual(supplied.getBytes(StandardCharsets.UTF_8), properties.proxySecret().getBytes(StandardCharsets.UTF_8));
                if (!viaProxy) { json(res, 404, "NOT_FOUND", "Not found."); return; }
            }
            String forwarded = req.getHeader("X-Admin-Client-IP");
            String client = viaProxy && forwarded != null && IP.matcher(forwarded).matches() ? forwarded : req.getRemoteAddr();
            req.setAttribute(CLIENT_KEY, client);
            try { limiter.check("admin-api:" + client, 240, 60); }
            catch (GameException limited) { res.setHeader("Retry-After", "60"); json(res, 429, "RATE_LIMITED", "Too many requests. Please wait a moment."); return; }
            res.setHeader("Cache-Control", "no-store");
            chain.doFilter(req, res);
        }
    }

    /** Resolves the session cookie into the single ROLE_ADMIN authority. */
    static final class SessionFilter extends OncePerRequestFilter {
        private final AdminSessionService sessions;
        SessionFilter(AdminSessionService sessions) { this.sessions = sessions; }
        @Override protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
            String token = null;
            if (req.getCookies() != null) for (var c : req.getCookies()) if (SESSION_COOKIE.equals(c.getName())) token = c.getValue();
            if (token != null) sessions.validate(token).ifPresent(active -> {
                var auth = new UsernamePasswordAuthenticationToken(new AdminPrincipal(active.username(), active.key()), null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
                SecurityContextHolder.getContext().setAuthentication(auth);
                req.setAttribute("kheloyaar.adminSession", active);
            });
            try { chain.doFilter(req, res); } finally { SecurityContextHolder.clearContext(); }
        }
    }

    /** Spring Security's recommended handler for single-page apps: BREACH-safe tokens, plain header values accepted. */
    static final class SpaCsrfTokenRequestHandler implements CsrfTokenRequestHandler {
        private final CsrfTokenRequestHandler plain = new CsrfTokenRequestAttributeHandler();
        private final CsrfTokenRequestHandler xor = new XorCsrfTokenRequestAttributeHandler();
        @Override public void handle(HttpServletRequest req, HttpServletResponse res, Supplier<CsrfToken> token) {
            xor.handle(req, res, token);
            token.get(); // render the cookie on every response
        }
        @Override public String resolveCsrfTokenValue(HttpServletRequest req, CsrfToken token) {
            String header = req.getHeader(token.getHeaderName());
            return (StringUtils.hasText(header) ? plain : xor).resolveCsrfTokenValue(req, token);
        }
    }
}
