package com.kheloyaar.battle.admin.controller;

import com.kheloyaar.battle.admin.audit.AuditService;
import com.kheloyaar.battle.admin.auth.*;
import com.kheloyaar.battle.admin.security.*;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.*;
import org.springframework.web.bind.annotation.*;

/** Administrator sign-in. Intentionally there is no registration, invitation or role endpoint. */
@RestController
@RequestMapping("/api/v1/admin/auth")
public class AdminAuthController {
    private final AdminAccountService accounts;
    private final AdminSessionService sessions;
    private final AdminProperties properties;
    private final CookieCsrfTokenRepository csrf;
    private final AuditService audit;

    public AdminAuthController(AdminAccountService accounts, AdminSessionService sessions, AdminProperties properties, CookieCsrfTokenRepository csrf, AuditService audit) {
        this.accounts = accounts; this.sessions = sessions; this.properties = properties; this.csrf = csrf; this.audit = audit;
    }

    public record Login(@NotBlank @Size(max = 64) String username, @NotBlank @Size(max = 200) String password,
            @Size(max = 12) String code, @Size(max = 20) String recoveryCode) {}
    public record Me(String username, String role, Instant sessionExpiresAt, Instant idleExpiresAt, boolean totpEnabled) {}

    /** Issues the CSRF cookie the frontend must echo in the X-CSRF-Token header. */
    @GetMapping("/csrf")
    public Map<String,String> csrf(CsrfToken token) { return Map.of("headerName", token.getHeaderName()); }

    @PostMapping("/login")
    public Me login(@Valid @RequestBody Login body, HttpServletRequest req, HttpServletResponse res) {
        var result = accounts.login(body.username(), body.password(), body.code(), body.recoveryCode(), String.valueOf(req.getAttribute(AdminSecurityConfig.CLIENT_KEY)));
        res.addHeader(HttpHeaders.SET_COOKIE, cookie(result.session().token(), -1).toString());
        // Rotate the CSRF token at the privilege boundary.
        csrf.saveToken(csrf.generateToken(req), req, res);
        var status = accounts.status();
        return new Me(result.username(), "ADMIN", result.session().expiresAt(), null, status.totpEnabled());
    }

    @PostMapping("/logout") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@AuthenticationPrincipal AdminPrincipal admin, HttpServletResponse res) {
        sessions.revoke(admin.sessionKey());
        res.addHeader(HttpHeaders.SET_COOKIE, cookie("", 0).toString());
        audit.success("ADMIN_LOGOUT", "ADMIN", "1", null, null, null);
    }

    @GetMapping("/me")
    public Me me(@AuthenticationPrincipal AdminPrincipal admin, HttpServletRequest req) {
        var active = (AdminSessionService.Active) req.getAttribute("kheloyaar.adminSession");
        return new Me(admin.username(), "ADMIN", active == null ? null : active.expiresAt(), active == null ? null : active.idleExpiresAt(), accounts.status().totpEnabled());
    }

    // ------------------------------------------------------------------ account security (Settings → Security)
    public record PasswordChange(@NotBlank String currentPassword, @NotBlank @Size(min = 12, max = 128) String newPassword) {}
    public record PasswordOnly(@NotBlank @Size(max = 200) String password) {}
    public record CodeOnly(@NotBlank @Size(max = 12) String code) {}
    public record Disable(@NotBlank @Size(max = 200) String password, @Size(max = 12) String code) {}

    @GetMapping("/security")
    public AdminAccountService.Status security() { return accounts.status(); }

    @PostMapping("/password") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void password(@Valid @RequestBody PasswordChange body, @AuthenticationPrincipal AdminPrincipal admin) {
        accounts.changePassword(body.currentPassword(), body.newPassword(), admin.sessionKey());
    }

    @PostMapping("/mfa/setup")
    public AdminAccountService.Enrollment setup(@Valid @RequestBody PasswordOnly body) { return accounts.beginTotp(body.password()); }

    @PostMapping("/mfa/confirm")
    public Map<String,Object> confirm(@Valid @RequestBody CodeOnly body) { return Map.of("recoveryCodes", accounts.confirmTotp(body.code())); }

    @PostMapping("/mfa/disable") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void disable(@Valid @RequestBody Disable body) { accounts.disableTotp(body.password(), body.code()); }

    @PostMapping("/mfa/recovery-codes")
    public Map<String,Object> recovery(@Valid @RequestBody CodeOnly body) { return Map.of("recoveryCodes", accounts.regenerateRecoveryCodes(body.code())); }

    private ResponseCookie cookie(String value, long maxAge) {
        var builder = ResponseCookie.from(AdminSecurityConfig.SESSION_COOKIE, value).httpOnly(true).secure(properties.cookieSecure()).sameSite("Strict").path("/");
        if (maxAge >= 0) builder.maxAge(maxAge);
        return builder.build();
    }
}
