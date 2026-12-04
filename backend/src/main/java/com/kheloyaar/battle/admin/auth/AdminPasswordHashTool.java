package com.kheloyaar.battle.admin.auth;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * Prints a BCrypt hash for ADMIN_PASSWORD_HASH. The password is read from the console (hidden) or stdin — never
 * from command-line arguments, which would leak into shell history and process listings.
 *
 * <pre>java -cp bhajan-battle-1.0.0.jar -Dloader.main=com.kheloyaar.battle.admin.auth.AdminPasswordHashTool org.springframework.boot.loader.launch.PropertiesLauncher</pre>
 */
public final class AdminPasswordHashTool {
    private AdminPasswordHashTool() {}

    public static void main(String[] args) throws Exception {
        char[] password;
        var console = System.console();
        if (console != null) {
            password = console.readPassword("New administrator password (12-128 characters): ");
            char[] repeat = console.readPassword("Repeat password: ");
            if (password == null || repeat == null || !java.util.Arrays.equals(password, repeat)) { System.err.println("Passwords do not match."); System.exit(1); }
        } else {
            String line = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)).readLine();
            // Windows PowerShell prefixes piped text with a byte-order mark; it is never part of the password.
            if (line != null && line.startsWith("﻿")) line = line.substring(1);
            if (line != null) line = line.replaceAll("[\\r\\n]+$", "");
            password = line == null ? new char[0] : line.toCharArray();
        }
        if (password.length < 12 || password.length > 128) { System.err.println("Use a password of 12-128 characters."); System.exit(1); }
        System.out.println(new BCryptPasswordEncoder(12).encode(new String(password)));
        java.util.Arrays.fill(password, '\0');
    }
}
