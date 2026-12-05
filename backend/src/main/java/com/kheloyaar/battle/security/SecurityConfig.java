package com.kheloyaar.battle.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.config.BattleProperties;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.*;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.*;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
public class SecurityConfig {
    /** Guest/game chain. Administration has its own chain (AdminSecurityConfig, order 1) for /api/v1/admin/**. */
    @Bean @org.springframework.core.annotation.Order(2) SecurityFilterChain security(HttpSecurity http,RateLimiter limiter,CorsConfigurationSource cors) throws Exception {
        // Bearer tokens are explicitly authorized by the room service; no ambient cookies or login sessions.
        return http.csrf(c->c.disable()).cors(c->c.configurationSource(cors)).sessionManagement(s->s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a->a.requestMatchers("/api/v1/guest-sessions","/api/v1/rooms/**","/api/v1/bhajan-battle/**","/api/v1/dots-and-boxes/**","/api/v1/maths-mayhem/**","/api/v1/rapid-fire/**","/api/v1/ultimate-tic-tac-toe/**","/api/v1/code-breaker/**",
                        "/api/v1/platform/status","/api/v1/reports","/api/v1/analytics/events","/ws","/actuator/health").permitAll().anyRequest().denyAll())
                .addFilterBefore(new OncePerRequestFilter() {
                    @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain) throws ServletException,IOException {
                        if(req.getMethod().equals("OPTIONS")){chain.doFilter(req,res);return;}
                        try {limiter.check("http:"+req.getRemoteAddr(),180,60);
                            if(req.getRequestURI().equals("/ws"))limiter.check("ws-connect:"+req.getRemoteAddr(),30,60);
                            chain.doFilter(req,res);
                        }catch(GameException e){res.setStatus(e.status.value());res.setContentType("application/json");res.setHeader("Retry-After","60");res.getWriter().write("{\"code\":\"RATE_LIMITED\",\"message\":\"Too many requests. Try again shortly.\"}");}
                    }
                },UsernamePasswordAuthenticationFilter.class).build();
    }
    @Bean CorsConfigurationSource cors(BattleProperties properties) {
        var config=new CorsConfiguration();config.setAllowedOrigins(Arrays.stream(properties.allowedOrigins().split(",")).map(String::trim).toList());
        config.setAllowedMethods(List.of("GET","POST","PATCH","DELETE","OPTIONS"));config.setAllowedHeaders(List.of("Authorization","Content-Type","X-Guest-Token"));config.setAllowCredentials(false);config.setMaxAge(3600L);
        var source=new UrlBasedCorsConfigurationSource();source.registerCorsConfiguration("/**",config);return source;
    }
}
