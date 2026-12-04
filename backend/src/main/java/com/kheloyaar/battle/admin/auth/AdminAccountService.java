package com.kheloyaar.battle.admin.auth;

import com.kheloyaar.battle.admin.audit.AuditService;
import com.kheloyaar.battle.common.GameException;
import com.kheloyaar.battle.security.RateLimiter;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.regex.Pattern;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The single administrator account. There is no registration path: the account is provisioned once from a BCrypt
 * hash in deployment configuration, and the database enforces that at most one row can exist.
 */
@Service
public class AdminAccountService {
    public record LoginResult(String username, AdminSessionService.Created session) {}
    public record Status(String username, boolean totpEnabled, boolean totpPending, int recoveryCodesRemaining, Instant lastLoginAt,
            Instant passwordChangedAt, boolean dataKeyConfigured) {}
    public record Enrollment(String secret, String otpauthUri) {}

    private static final Pattern BCRYPT = Pattern.compile("^\\$2[aby]?\\$\\d{2}\\$[./A-Za-z0-9]{53}$");
    private final JdbcTemplate jdbc;
    private final AdminProperties properties;
    private final AdminSessionService sessions;
    private final SecretCipher cipher;
    private final AuditService audit;
    private final RateLimiter limiter;
    private final Clock clock;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(12);
    private final SecureRandom random = new SecureRandom();
    /** Spends equal BCrypt time when no account matches, so response timing does not reveal it. */
    private final String dummyHash = encoder.encode(UUID.randomUUID().toString());

    public AdminAccountService(JdbcTemplate jdbc, AdminProperties properties, AdminSessionService sessions, SecretCipher cipher,
            AuditService audit, RateLimiter limiter, Clock clock) {
        this.jdbc = jdbc; this.properties = properties; this.sessions = sessions; this.cipher = cipher; this.audit = audit; this.limiter = limiter; this.clock = clock;
    }

    // ------------------------------------------------------------------ provisioning
    @EventListener(ApplicationReadyEvent.class)
    public void provision() {
        try {
            boolean exists = jdbc.queryForObject("SELECT count(*) FROM admin_account", Integer.class) > 0;
            if (!exists && present(properties.username()) && present(properties.passwordHash())) {
                requireHash(properties.passwordHash(), "ADMIN_PASSWORD_HASH");
                String username = properties.username().strip();
                if (!username.matches("[A-Za-z0-9._@-]{3,64}")) throw new IllegalStateException("ADMIN_USERNAME must be 3–64 letters, digits or ._@-");
                jdbc.update("INSERT INTO admin_account(id,username,password_hash) VALUES(1,?,?) ON CONFLICT(id) DO NOTHING", username, properties.passwordHash().strip());
                audit.record("ADMIN_PROVISIONED", "deployment", "ADMIN", username, "SUCCESS", "Administrator created from deployment configuration", null, Map.of("username", username));
                LoggerFactory.getLogger(getClass()).info("Administrator account provisioned from deployment configuration");
            } else if (!exists) {
                LoggerFactory.getLogger(getClass()).warn("No administrator account exists. Set ADMIN_USERNAME and ADMIN_PASSWORD_HASH to provision one.");
            }
            if (exists && present(properties.resetPasswordHash())) {
                requireHash(properties.resetPasswordHash(), "ADMIN_RESET_PASSWORD_HASH");
                String current = jdbc.queryForObject("SELECT password_hash FROM admin_account WHERE id=1", String.class);
                if (!properties.resetPasswordHash().strip().equals(current)) {
                    jdbc.update("UPDATE admin_account SET password_hash=?,totp_enabled=false,totp_secret_encrypted=NULL,totp_last_step=NULL,failed_attempts=0,locked_until=NULL,password_changed_at=? WHERE id=1",
                            properties.resetPasswordHash().strip(), Timestamp.from(clock.instant()));
                    jdbc.update("DELETE FROM admin_recovery_codes");
                    sessions.revokeAllExcept(null);
                    audit.record("ADMIN_CREDENTIALS_RESET", "deployment", "ADMIN", "1", "SUCCESS", "Break-glass reset from ADMIN_RESET_PASSWORD_HASH; 2FA disabled; all sessions revoked", null, null);
                    LoggerFactory.getLogger(getClass()).warn("Administrator password reset from ADMIN_RESET_PASSWORD_HASH. Remove that variable now.");
                }
            }
        } catch (RuntimeException e) {
            LoggerFactory.getLogger(getClass()).error("Administrator provisioning failed", e);
        }
    }

    private static boolean present(String value) { return value != null && !value.isBlank(); }
    private static void requireHash(String hash, String name) {
        if (!BCRYPT.matcher(hash.strip()).matches()) throw new IllegalStateException(name + " must be a BCrypt hash ($2a$/$2b$/$2y$), never a plaintext password");
    }

    // ------------------------------------------------------------------ login
    public LoginResult login(String username, String password, String code, String recoveryCode, String clientKey) {
        limiter.check("admin-login:" + clientKey, 5, 60);
        limiter.check("admin-login:global", 30, 60);
        var rows = jdbc.queryForList("SELECT * FROM admin_account WHERE id=1");
        if (rows.isEmpty() || username == null || password == null || password.length() > 200) {
            encoder.matches(password == null ? "" : password, dummyHash);
            audit.record("ADMIN_LOGIN_FAILED", safeName(username), "ADMIN", null, "FAILURE", rows.isEmpty() ? "No administrator provisioned" : "Missing credentials", null, null);
            throw invalid();
        }
        var account = rows.getFirst();
        var now = clock.instant();
        var locked = (Timestamp) account.get("locked_until");
        if (locked != null && now.isBefore(locked.toInstant())) {
            audit.record("ADMIN_LOGIN_FAILED", safeName(username), "ADMIN", "1", "DENIED", "Account temporarily locked", null, null);
            throw new GameException(HttpStatus.TOO_MANY_REQUESTS, "ACCOUNT_LOCKED", "Too many failed sign-in attempts. Try again in a few minutes.");
        }
        boolean nameOk = MessageDigest.isEqual(((String) account.get("username")).getBytes(StandardCharsets.UTF_8), username.strip().getBytes(StandardCharsets.UTF_8));
        boolean passwordOk = encoder.matches(password, (String) account.get("password_hash"));
        if (!nameOk || !passwordOk) { fail(username, "Invalid username or password"); throw invalid(); }

        if (Boolean.TRUE.equals(account.get("totp_enabled"))) {
            if (!present(code) && !present(recoveryCode))
                throw new GameException(HttpStatus.UNAUTHORIZED, "MFA_REQUIRED", "Enter the 6-digit code from your authenticator app.");
            if (present(code)) {
                byte[] secret = cipher.decrypt((String) account.get("totp_secret_encrypted"));
                long step = Totp.verify(secret, code.strip(), now.getEpochSecond());
                Long last = (Long) account.get("totp_last_step");
                if (step < 0 || (last != null && step <= last)) { fail(username, "Invalid or reused authenticator code"); throw mfaInvalid(); }
                if (jdbc.update("UPDATE admin_account SET totp_last_step=? WHERE id=1 AND (totp_last_step IS NULL OR totp_last_step<?)", step, step) == 0) { fail(username, "Authenticator code replay"); throw mfaInvalid(); }
            } else {
                String hash = AdminSessionService.digest(normalize(recoveryCode));
                if (jdbc.update("UPDATE admin_recovery_codes SET used_at=? WHERE code_hash=? AND used_at IS NULL", Timestamp.from(now), hash) == 0) { fail(username, "Invalid recovery code"); throw mfaInvalid(); }
                audit.record("ADMIN_RECOVERY_CODE_USED", safeName(username), "ADMIN", "1", "SUCCESS", "A recovery code was consumed", null, null);
            }
        }
        jdbc.update("UPDATE admin_account SET failed_attempts=0,locked_until=NULL,last_login_at=? WHERE id=1", Timestamp.from(now));
        var session = sessions.create();
        audit.record("ADMIN_LOGIN", safeName(username), "ADMIN", "1", "SUCCESS", null, null, null);
        return new LoginResult((String) account.get("username"), session);
    }

    private void fail(String username, String reason) {
        int attempts = jdbc.queryForObject("UPDATE admin_account SET failed_attempts=failed_attempts+1 WHERE id=1 RETURNING failed_attempts", Integer.class);
        if (attempts >= properties.maxFailedLogins()) {
            jdbc.update("UPDATE admin_account SET failed_attempts=0,locked_until=? WHERE id=1", Timestamp.from(clock.instant().plus(Duration.ofMinutes(properties.lockoutMinutes()))));
            audit.record("ADMIN_ACCOUNT_LOCKED", safeName(username), "ADMIN", "1", "DENIED", "Locked after " + attempts + " consecutive failures", null, null);
        }
        audit.record("ADMIN_LOGIN_FAILED", safeName(username), "ADMIN", "1", "FAILURE", reason, null, null);
    }

    private static String safeName(String username) {
        if (username == null) return "unknown";
        String clean = username.strip().replaceAll("[^A-Za-z0-9._@-]", "");
        return clean.isEmpty() ? "unknown" : clean.length() > 64 ? clean.substring(0, 64) : clean;
    }
    private static GameException invalid() { return new GameException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid username or password."); }
    private static GameException mfaInvalid() { return new GameException(HttpStatus.UNAUTHORIZED, "INVALID_MFA_CODE", "That code is not valid. Check your authenticator app and try again."); }

    // ------------------------------------------------------------------ account management
    public Status status() {
        var account = jdbc.queryForMap("SELECT * FROM admin_account WHERE id=1");
        int remaining = jdbc.queryForObject("SELECT count(*) FROM admin_recovery_codes WHERE used_at IS NULL", Integer.class);
        boolean enabled = Boolean.TRUE.equals(account.get("totp_enabled"));
        return new Status((String) account.get("username"), enabled, !enabled && account.get("totp_secret_encrypted") != null, enabled ? remaining : 0,
                instant(account.get("last_login_at")), instant(account.get("password_changed_at")), cipher.configured());
    }

    private void verifyPassword(String password) {
        String hash = jdbc.queryForObject("SELECT password_hash FROM admin_account WHERE id=1", String.class);
        if (password == null || !encoder.matches(password, hash)) throw new GameException(HttpStatus.FORBIDDEN, "INVALID_PASSWORD", "Your current password is incorrect.");
    }

    @Transactional
    public void changePassword(String current, String next, String keepSessionKey) {
        limiter.check("admin-password", 5, 300);
        verifyPassword(current);
        if (next == null || next.length() < 12 || next.length() > 128) throw GameException.bad("WEAK_PASSWORD", "Use a password of 12–128 characters.");
        if (next.equals(current)) throw GameException.bad("WEAK_PASSWORD", "Choose a password different from the current one.");
        jdbc.update("UPDATE admin_account SET password_hash=?,password_changed_at=? WHERE id=1", encoder.encode(next), Timestamp.from(clock.instant()));
        int revoked = sessions.revokeAllExcept(keepSessionKey);
        audit.success("ADMIN_PASSWORD_CHANGED", "ADMIN", "1", null, null, Map.of("otherSessionsRevoked", revoked));
    }

    public Enrollment beginTotp(String password) {
        limiter.check("admin-mfa", 10, 300);
        verifyPassword(password);
        if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT totp_enabled FROM admin_account WHERE id=1", Boolean.class)))
            throw new GameException(HttpStatus.CONFLICT, "MFA_ALREADY_ENABLED", "Two-factor authentication is already enabled.");
        byte[] secret = Totp.newSecret(random);
        jdbc.update("UPDATE admin_account SET totp_secret_encrypted=?,totp_last_step=NULL WHERE id=1", cipher.encrypt(secret));
        String username = jdbc.queryForObject("SELECT username FROM admin_account WHERE id=1", String.class);
        String base32 = Totp.base32(secret);
        String uri = "otpauth://totp/" + url("Khelo Yaar Admin:" + username) + "?secret=" + base32 + "&issuer=" + url("Khelo Yaar") + "&algorithm=SHA1&digits=6&period=30";
        audit.success("ADMIN_MFA_ENROLLMENT_STARTED", "ADMIN", "1", null, null, null);
        return new Enrollment(base32, uri);
    }

    @Transactional
    public List<String> confirmTotp(String code) {
        limiter.check("admin-mfa", 10, 300);
        String stored = jdbc.queryForObject("SELECT totp_secret_encrypted FROM admin_account WHERE id=1", String.class);
        if (stored == null) throw new GameException(HttpStatus.CONFLICT, "MFA_NOT_STARTED", "Start two-factor setup first.");
        long step = Totp.verify(cipher.decrypt(stored), code == null ? "" : code.strip(), clock.instant().getEpochSecond());
        if (step < 0) throw mfaInvalid();
        jdbc.update("UPDATE admin_account SET totp_enabled=true,totp_last_step=? WHERE id=1", step);
        var codes = newRecoveryCodes();
        audit.success("ADMIN_MFA_ENABLED", "ADMIN", "1", null, Map.of("totpEnabled", false), Map.of("totpEnabled", true));
        return codes;
    }

    @Transactional
    public void disableTotp(String password, String code) {
        limiter.check("admin-mfa", 10, 300);
        verifyPassword(password);
        String stored = jdbc.queryForObject("SELECT totp_secret_encrypted FROM admin_account WHERE id=1", String.class);
        if (stored != null && Boolean.TRUE.equals(jdbc.queryForObject("SELECT totp_enabled FROM admin_account WHERE id=1", Boolean.class))
                && Totp.verify(cipher.decrypt(stored), code == null ? "" : code.strip(), clock.instant().getEpochSecond()) < 0) throw mfaInvalid();
        jdbc.update("UPDATE admin_account SET totp_enabled=false,totp_secret_encrypted=NULL,totp_last_step=NULL WHERE id=1");
        jdbc.update("DELETE FROM admin_recovery_codes");
        audit.success("ADMIN_MFA_DISABLED", "ADMIN", "1", null, Map.of("totpEnabled", true), Map.of("totpEnabled", false));
    }

    @Transactional
    public List<String> regenerateRecoveryCodes(String code) {
        limiter.check("admin-mfa", 10, 300);
        String stored = jdbc.queryForObject("SELECT totp_secret_encrypted FROM admin_account WHERE id=1 AND totp_enabled", String.class);
        if (Totp.verify(cipher.decrypt(stored), code == null ? "" : code.strip(), clock.instant().getEpochSecond()) < 0) throw mfaInvalid();
        var codes = newRecoveryCodes();
        audit.success("ADMIN_RECOVERY_CODES_REGENERATED", "ADMIN", "1", null, null, Map.of("count", codes.size()));
        return codes;
    }

    private List<String> newRecoveryCodes() {
        jdbc.update("DELETE FROM admin_recovery_codes");
        var alphabet = "abcdefghjkmnpqrstuvwxyz23456789";
        var codes = new ArrayList<String>();
        for (int i = 0; i < 10; i++) {
            var sb = new StringBuilder();
            for (int c = 0; c < 10; c++) { if (c == 5) sb.append('-'); sb.append(alphabet.charAt(random.nextInt(alphabet.length()))); }
            codes.add(sb.toString());
            jdbc.update("INSERT INTO admin_recovery_codes(code_hash,created_at) VALUES(?,?)", AdminSessionService.digest(normalize(sb.toString())), Timestamp.from(clock.instant()));
        }
        return codes;
    }

    private static String normalize(String code) { return code == null ? "" : code.strip().toLowerCase(Locale.ROOT).replace(" ", ""); }
    private static String url(String value) { return java.net.URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20"); }
    private static Instant instant(Object value) { return value instanceof Timestamp t ? t.toInstant() : null; }
}
