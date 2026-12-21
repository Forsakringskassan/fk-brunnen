package se.fk.brunnen.bifrost.proof;

import io.quarkus.runtime.Startup;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.security.PublicKey;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import se.fk.brunnen.bifrost.config.BifrostConfig;

/**
 * The trusted verification methods and the client each belongs to. In R1 they
 * come from configuration (T1S-SEC-03); they move to the profile directory
 * when it exists.
 */
@Startup
@ApplicationScoped
public class VerificationMethodRegistry {

    public record Method(String id, String clientId, PublicKey publicKey) {
    }

    private final Map<String, Method> methods = new HashMap<>();

    /** Trusts the given methods. */
    public VerificationMethodRegistry(java.util.Collection<Method> trusted) {
        trusted.forEach(m -> methods.put(m.id(), m));
    }

    @Inject
    public VerificationMethodRegistry(BifrostConfig config) {
        for (BifrostConfig.VerificationMethod method : config.verificationMethods()) {
            PublicKey key;
            try {
                key = Ed25519Keys.fromMultibase(method.publicKeyMultibase());
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException("Invalid public key for verification method " + method.id(), e);
            }
            if (methods.put(method.id(), new Method(method.id(), method.clientId(), key)) != null) {
                throw new IllegalStateException("Verification method configured twice: " + method.id());
            }
        }
    }

    public Optional<Method> find(String id) {
        return Optional.ofNullable(methods.get(id));
    }
}
