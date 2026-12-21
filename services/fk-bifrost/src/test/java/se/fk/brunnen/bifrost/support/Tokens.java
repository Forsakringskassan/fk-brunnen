package se.fk.brunnen.bifrost.support;

import io.smallrye.jwt.build.Jwt;

/** Access tokens for tests, signed with the key the %test profile trusts. */
public final class Tokens {

    public static final String ISSUER = "https://oidc.test.invalid";
    public static final String AUDIENCE = "fk-bifrost";

    private Tokens() {
    }

    public static String forClient(String clientId) {
        return Jwt.issuer(ISSUER)
                .audience(AUDIENCE)
                .subject("service-account-" + clientId)
                .claim("azp", clientId)
                .expiresIn(300)
                .sign(TestKeys.tokenSigning());
    }

    public static String withAudience(String clientId, String audience) {
        return Jwt.issuer(ISSUER)
                .audience(audience)
                .claim("azp", clientId)
                .expiresIn(300)
                .sign(TestKeys.tokenSigning());
    }
}
