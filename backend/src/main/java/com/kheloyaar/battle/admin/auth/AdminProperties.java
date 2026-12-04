package com.kheloyaar.battle.admin.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Administrator provisioning and session policy. Only a BCrypt <em>hash</em> of the password is ever configured;
 * the plaintext never appears in configuration, source control or the frontend.
 *
 * @param username          the single administrator's username, used when the account is first created
 * @param passwordHash      BCrypt hash used to create the account if none exists (ignored afterwards)
 * @param resetPasswordHash break-glass: when set, replaces the stored hash at startup and disables 2FA (audited)
 * @param dataKey           base64 256-bit key encrypting the TOTP secret at rest; required to enable 2FA
 * @param cookieSecure      Secure flag for the session cookie (disable only for plain-HTTP local development)
 * @param proxySecret       shared secret the Next.js admin proxy sends; when set, requests without it are refused
 */
@ConfigurationProperties("admin")
public record AdminProperties(String username, String passwordHash, String resetPasswordHash, String dataKey,
        boolean cookieSecure, int sessionIdleMinutes, int sessionAbsoluteHours, String proxySecret,
        int maxFailedLogins, int lockoutMinutes) {
    public AdminProperties {
        if (sessionIdleMinutes <= 0) sessionIdleMinutes = 30;
        if (sessionAbsoluteHours <= 0) sessionAbsoluteHours = 12;
        if (maxFailedLogins <= 0) maxFailedLogins = 8;
        if (lockoutMinutes <= 0) lockoutMinutes = 15;
    }
    public boolean proxyRequired() { return proxySecret != null && !proxySecret.isBlank(); }

    @Configuration
    @EnableConfigurationProperties(AdminProperties.class)
    static class Registration {}
}
