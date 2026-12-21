package se.fk.brunnen.bifrost.security;

import java.util.Map;

/** The authenticated caller: the token's client ID (T1S-SEC-02) and its claims. */
public record Caller(String clientId, Map<String, Object> claims) {
}
