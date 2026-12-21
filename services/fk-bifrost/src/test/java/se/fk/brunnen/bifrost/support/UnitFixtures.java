package se.fk.brunnen.bifrost.support;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import se.fk.brunnen.bifrost.jsonld.DocumentValidator;
import se.fk.brunnen.bifrost.jsonld.PinnedContextLoader;
import se.fk.brunnen.bifrost.jsonld.RdfCanonicalizer;
import se.fk.brunnen.bifrost.proof.Ed25519Keys;
import se.fk.brunnen.bifrost.proof.ProofVerifier;
import se.fk.brunnen.bifrost.proof.VerificationMethodRegistry;

/** Builds the JSON-LD and proof components without starting Quarkus. */
public final class UnitFixtures {

    public static final String CLIENT_A_PUBLIC = "z6MkoCmgaxVycB81VkjJq5Ygty7yVRpjjdvwfScuiV3JN1t9";
    public static final String CLIENT_B_PUBLIC = "z6Mkjr2GokgVvQu22fPiruhnk5wHRRcNNo55sqvc3kFsvyLr";

    private UnitFixtures() {
    }

    public static PinnedContextLoader loader() {
        return new PinnedContextLoader(Map.of(
                Documents.DATA_INTEGRITY_CONTEXT, "contexts/data-integrity-v2.jsonld",
                Documents.EXAMPLE_CONTEXT, "contexts/example-v1.jsonld"));
    }

    public static RdfCanonicalizer canonicalizer() {
        return new RdfCanonicalizer(loader());
    }

    public static DocumentValidator validator(Clock clock) {
        return new DocumentValidator(loader(), Set.of(Documents.EXAMPLE_CONTEXT), Duration.ofMinutes(5), clock);
    }

    public static ProofVerifier verifier() {
        VerificationMethodRegistry registry = new VerificationMethodRegistry(List.of(
                new VerificationMethodRegistry.Method(TestKeys.CLIENT_A_METHOD, TestKeys.CLIENT_A,
                        Ed25519Keys.fromMultibase(CLIENT_A_PUBLIC)),
                new VerificationMethodRegistry.Method(TestKeys.CLIENT_B_METHOD, TestKeys.CLIENT_B,
                        Ed25519Keys.fromMultibase(CLIENT_B_PUBLIC))));
        return new ProofVerifier(canonicalizer(), registry, Clock.systemUTC());
    }
}
