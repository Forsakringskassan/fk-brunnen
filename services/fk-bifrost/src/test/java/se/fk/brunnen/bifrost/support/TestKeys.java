package se.fk.brunnen.bifrost.support;

import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;

/**
 * Software keys for tests only (T1S-TST-04, IF-SIG-09). The public halves are
 * configured in the %test profile of application.properties.
 */
public final class TestKeys {

    public static final String CLIENT_A = "client-a";
    public static final String CLIENT_B = "client-b";
    public static final String CLIENT_A_METHOD = "https://example.com/fk-brunnen/apps/client-a#key-1";
    public static final String CLIENT_B_METHOD = "https://example.com/fk-brunnen/apps/client-b#key-1";

    private static final String CLIENT_A_PRIVATE = "MC4CAQAwBQYDK2VwBCIEIEIxfOX1pnyA22oNq0us4QgmUOT1AdP1Vn+hlPwOh7Kv";
    private static final String CLIENT_B_PRIVATE = "MC4CAQAwBQYDK2VwBCIEIBhri3SUCu+IGkGbtwCCq0QEPDbz5xrCSWD/ruKKV7lI";
    private static final String TOKEN_SIGNING_PRIVATE = "MIIEvQIBADANBgkqhkiG9w0BAQEFAASCBKcwggSjAgEAAoIBAQCX3IE8swc/7ovxjPjbplelASQyjkEOxUk9C4zyrSrDwqDywFwim48TMz0wvmrpwnWI8EhEKMZX0rNlxzFxnUZh65RuO0LQGOxjYoaVaJlEfVwfl4+PCK9D/Q7rs1nCrR9j9AhqK7O4/4K8fplhEswhOdgxQvqpohndiWUXmm9tQ4AJTRtVfP5J4EIu8Nq+VRCAeG37rTWGWAmvAbQPg/gMOVLnyU8dE4opFfMLDgDWj20gjjjj8g8CWg0KwhAr5GMLxi3zfkqR7xmXSPf/J/SPB1ZlC508KcyYufvJF2ePvxfzIzXZHfjAFZf3V9yYfSD0RjTiEyVQo9li0Pmp0W1vAgMBAAECggEACR+47g4tjdRFuS4Il53PXz0J0TXFx97njxDeF4h67McJR3xyLKwe9P7bms2d+8xwplkVZm7yt70ThTZqDJLv8xsl0FekJH+S2EfHoTtnFfvYKJfBCs1xRkrydgvRBUbEf4teZA6bHi7PyoZqra/k7swcZp1JFR8Foc9K8ReYwT44w3toaBmPZ6B9I6SQKUBM++q7/fluuRZpk6iYwSQy2/VSAQdq1/gVL8XTojhh8CPUAyUPOhw60IkQE3i7BqrC4tKe38pmZuK7RagIw2ZTNTYs5Bj4fJ3esTQIArYpmM3o8gS8gFlszIk4/FdbG8qjuyzsOnzEWL2WW4Xo1JusfQKBgQDLOuh74NWk0j79uvUWlWfGvxOlvN44RLTdnWTld6lb4VvEgNq7PbToMwDnChP38MnjzSR1SGCeLsX/LIEI2PymgvqGxPZEq1m4XDTJTIQyBb5RP0qJLGqfvDUAy0UQrIwWoHnD90nfk+VppLtGRc9tCsUcZnmp0X10tt8LOKj3NQKBgQC/SwRwaou//DRIkrC32fe1Nmh2JjR3WtrQpuCwcV4axpEZnGFOcWZsqFrY9psJSULYOW9EKmDYo7wQbx84czMNzHoDSFMnEp+DFC3vFYXpHu1Gqm2XrjMkustQTxzcLBTi9xNBw8vEQ7CmoWOBq7vwlX5nWlgep00zi4Rr9DrSkwKBgQCul6cOdXNVK8It3KWdhzEmTxUj94O5N11iXktFz21Rn+Nkh4ZiAXsfWGHYGpJZGSV4bM57a3iFrI0w0RzxauhybGepzB/9km97sMswfGm9R63ews7X1a6sF9Y5HmfxESswbSDut81hI/+cqIayslqmxO/dnDO9LlnnIQuw6jZOWQKBgGI8rDLvBIW7hz4d1xMTpNoy7sJ+LEN/LRAqIwl5rtIhVzLH1FDse6UhcEYrnsLOFL3mAPYIrWOT8mieKHJc9sMHV0GISuut7KzsGArICtUFROUdcNqMY0dhhjff6PpIyRElwYXsfyBzgqyQBQH6p7GNlDSPeOGFGWh3JbIq4mpxAoGAB+JTopszVI8r8CP1LBCcMysNvw1RAD/zVUMBNHbQa9Cno1gvKBkUn8/7vz+Seyf0uhBxw6a4AmqxiDfYIvUpzrmCWr8oZtaDbZAvOE/cBCspDOgTv8M/4vbLGyoLklVKnaHbdHxl0q/dAmUOp7NqqQgOHseXRhQm9eFSL8NlHIM=";

    private TestKeys() {
    }

    public static PrivateKey clientA() {
        return key("Ed25519", CLIENT_A_PRIVATE);
    }

    public static PrivateKey clientB() {
        return key("Ed25519", CLIENT_B_PRIVATE);
    }

    /** A key no configured verification method matches. */
    public static PrivateKey untrusted() {
        try {
            return KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPrivate();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static PrivateKey tokenSigning() {
        return key("RSA", TOKEN_SIGNING_PRIVATE);
    }

    private static PrivateKey key(String algorithm, String pkcs8) {
        try {
            return KeyFactory.getInstance(algorithm)
                    .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(pkcs8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
