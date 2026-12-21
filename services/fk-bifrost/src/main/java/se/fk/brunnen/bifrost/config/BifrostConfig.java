package se.fk.brunnen.bifrost.config;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import java.time.Duration;
import java.util.List;

/** Settings that T1S-OPS-06 requires to be configurable. */
@ConfigMapping(prefix = "bifrost")
public interface BifrostConfig {

    Write write();

    Listing list();

    Idempotency idempotency();

    Security security();

    /** JSON-LD contexts that the service loads from local, pinned copies (DB-T1-44). */
    List<PinnedContext> contexts();

    /** Trusted verification methods, mapped to the client that owns them (T1S-SEC-03). */
    List<VerificationMethod> verificationMethods();

    interface Write {
        /** Context IRIs that name a schema version the service accepts writes in (IF-MK-20). */
        List<String> acceptedSchemaContexts();

        /** Largest allowed difference between a document's record time and the service clock (IF-SIG-08). */
        Duration recordTimeTolerance();

        /** Largest accepted request body, in bytes. */
        int maxDocumentBytes();
    }

    interface Listing {
        int defaultPageSize();

        int maxPageSize();
    }

    interface Idempotency {
        /** How long idempotency records are kept. */
        Duration lifetime();

        /** How often expired idempotency records are removed, as a scheduler interval. */
        @WithDefault("1h")
        String cleanupEvery();
    }

    interface Security {
        /** Token claims that hold the caller's client ID, tried in order (T1S-SEC-02). */
        List<String> clientIdClaims();
    }

    interface PinnedContext {
        String iri();

        /** Class path resource that holds the pinned copy. */
        String resource();
    }

    interface VerificationMethod {
        /** The verification method IRI, as it appears in a proof's verificationMethod. */
        String id();

        /** The OIDC client ID that the method belongs to (IF-SIG-05). */
        String clientId();

        /** Ed25519 public key as a Multikey publicKeyMultibase value (z6Mk...). */
        String publicKeyMultibase();
    }
}
