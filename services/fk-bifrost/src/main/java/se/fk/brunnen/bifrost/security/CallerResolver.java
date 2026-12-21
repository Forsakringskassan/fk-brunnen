package se.fk.brunnen.bifrost.security;

import io.quarkus.security.UnauthorizedException;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.context.RequestScoped;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.eclipse.microprofile.jwt.JsonWebToken;
import se.fk.brunnen.bifrost.config.BifrostConfig;

/** Finds the caller's client ID in the validated access token (T1S-SEC-01, T1S-SEC-02). */
@RequestScoped
public class CallerResolver {

    private final SecurityIdentity identity;
    private final List<String> claimNames;

    public CallerResolver(SecurityIdentity identity, BifrostConfig config) {
        this.identity = identity;
        this.claimNames = config.security().clientIdClaims();
    }

    public Caller caller() {
        if (identity.isAnonymous() || !(identity.getPrincipal() instanceof JsonWebToken token)) {
            throw new UnauthorizedException();
        }
        for (String name : claimNames) {
            Object value = token.getClaim(name);
            if (value != null && !value.toString().isBlank()) {
                return new Caller(stripQuotes(value.toString()), claims(token));
            }
        }
        throw new UnauthorizedException();
    }

    private static Map<String, Object> claims(JsonWebToken token) {
        Map<String, Object> claims = new HashMap<>();
        for (String name : token.getClaimNames()) {
            if (!"raw_token".equals(name)) {
                claims.put(name, token.getClaim(name));
            }
        }
        return Map.copyOf(claims);
    }

    /** JSON string claims can come back with their quotes. */
    private static String stripQuotes(String value) {
        return value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")
                ? value.substring(1, value.length() - 1)
                : value;
    }
}
