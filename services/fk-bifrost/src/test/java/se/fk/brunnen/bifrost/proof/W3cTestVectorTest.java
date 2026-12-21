package se.fk.brunnen.bifrost.proof;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import jakarta.json.JsonObject;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import se.fk.brunnen.bifrost.error.ProblemException;
import se.fk.brunnen.bifrost.error.ProblemType;
import se.fk.brunnen.bifrost.jsonld.Json;
import se.fk.brunnen.bifrost.jsonld.PinnedContextLoader;
import se.fk.brunnen.bifrost.jsonld.RdfCanonicalizer;

/**
 * Checks canonicalization and verification against the eddsa-rdfc-2022 test
 * vectors of Data Integrity EdDSA Cryptosuites v1.0
 * (https://github.com/w3c/vc-di-eddsa/tree/main/TestVectors).
 */
class W3cTestVectorTest {

    private static final String VC_V2 = "https://www.w3.org/ns/credentials/v2";
    private static final String VC_EXAMPLES_V2 = "https://www.w3.org/ns/credentials/examples/v2";

    private final RdfCanonicalizer canonicalizer = new RdfCanonicalizer(new PinnedContextLoader(Map.of(
            VC_V2, "contexts/credentials-v2.jsonld",
            VC_EXAMPLES_V2, "contexts/credentials-examples-v2.jsonld")));

    private final JsonObject signed = Json.parseObject(resource("vectors/signedDataInt.json")).orElseThrow();
    private final String publicKey = Json.parseObject(resource("vectors/keyPair.json")).orElseThrow()
            .getString("publicKeyMultibase");

    @Test
    void canonicalDocumentMatchesVector() throws Exception {
        JsonObject unsecured = Json.provider().createObjectBuilder(signed).remove("proof").build();
        assertEquals(resource("vectors/canonDocDataInt.txt").strip(),
                canonicalizer.canonicalNQuads(unsecured).strip());
    }

    @Test
    void canonicalProofConfigurationMatchesVector() throws Exception {
        JsonObject config = Json.provider().createObjectBuilder(signed.getJsonObject("proof"))
                .remove("proofValue")
                .add("@context", signed.get("@context"))
                .build();
        assertEquals(resource("vectors/proofCanonDataInt.txt").strip(),
                canonicalizer.canonicalNQuads(config).strip());
    }

    @Test
    void verifiesTheSignedVector() {
        verifier().verify(signed, "w3c");
    }

    @Test
    void rejectsTheVectorWhenChanged() {
        JsonObject changed = Json.provider().createObjectBuilder(signed)
                .add("name", "Changed Credential").build();
        ProblemException e = assertThrows(ProblemException.class, () -> verifier().verify(changed, "w3c"));
        assertEquals(ProblemType.PROOF_INVALID, e.type());
    }

    @Test
    void rejectsTheVectorForAnotherCaller() {
        ProblemException e = assertThrows(ProblemException.class, () -> verifier().verify(signed, "someone-else"));
        assertEquals(ProblemType.PROOF_INVALID, e.type());
    }

    private ProofVerifier verifier() {
        String method = signed.getJsonObject("proof").getString("verificationMethod");
        VerificationMethodRegistry registry = new VerificationMethodRegistry(List.of(
                new VerificationMethodRegistry.Method(method, "w3c", Ed25519Keys.fromMultibase(publicKey))));
        return new ProofVerifier(canonicalizer, registry, Clock.systemUTC());
    }

    private static String resource(String name) {
        try (InputStream in = W3cTestVectorTest.class.getClassLoader().getResourceAsStream(name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
