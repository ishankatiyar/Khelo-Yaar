package com.kheloyaar.battle.admin.security;

/** The authenticated administrator. {@code sessionKey} is the digest of the session cookie, never the cookie itself. */
public record AdminPrincipal(String username, String sessionKey) {}
