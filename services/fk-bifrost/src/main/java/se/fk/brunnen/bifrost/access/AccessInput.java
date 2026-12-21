package se.fk.brunnen.bifrost.access;

import java.util.Map;
import java.util.UUID;

/**
 * The input to an access decision. It has the shape IF-SEC-11 asks of an OPA
 * decision input: the caller and its token claims, the action, the resource
 * and the purpose of the call (DB-T1-68).
 */
public record AccessInput(Subject subject, Action action, Resource resource, Purpose purpose) {

    public enum Action {
        WRITE, READ, LIST;

        public String logName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public record Subject(String clientId, Map<String, Object> claims) {
    }

    /**
     * What is acted on. For a read, the delivery and its owner. For a write or
     * a list, the correlation key; the owner is not known in advance.
     */
    public record Resource(String type, UUID deliveryId, String ownerClientId, String correlationKey) {

        public static final String DOCUMENT_VERSION = "document_version";
    }

    /** Why the call is made: the metadata the caller sends (section 4.1 of the module spec). */
    public record Purpose(String avsandare, String kortnr, String breadcrumbId, String konsument) {
    }
}
