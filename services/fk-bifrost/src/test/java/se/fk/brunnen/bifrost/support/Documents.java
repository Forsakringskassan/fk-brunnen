package se.fk.brunnen.bifrost.support;

import jakarta.json.JsonObject;
import jakarta.json.JsonObjectBuilder;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import se.fk.brunnen.bifrost.jsonld.Json;

/** Builds synthetic test documents (T1S-TST-04). */
public final class Documents {

    public static final String DATA_INTEGRITY_CONTEXT = "https://w3id.org/security/data-integrity/v2";
    public static final String EXAMPLE_CONTEXT = "https://example.com/fk-brunnen/contexts/example/v1";

    private Documents() {
    }

    public static String newEntityIri() {
        return "https://example.com/fk-brunnen/id/decision/" + UUID.randomUUID();
    }

    public static String versionIri(String entityIri, int version) {
        return entityIri + "/version/" + version;
    }

    private static final DateTimeFormatter RECORD_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSX").withZone(java.time.ZoneOffset.UTC);

    /** The current time as a record time: UTC, millisecond precision. */
    public static String now() {
        return RECORD_TIME.format(Instant.now());
    }

    public static String format(Instant instant) {
        return RECORD_TIME.format(instant);
    }

    /** An unsigned first version of an entity. */
    public static JsonObjectBuilder version(String entityIri, int version) {
        return Json.provider().createObjectBuilder()
                .add("@context", Json.provider().createArrayBuilder()
                        .add(DATA_INTEGRITY_CONTEXT).add(EXAMPLE_CONTEXT))
                .add("id", versionIri(entityIri, version))
                .add("type", "Decision")
                .add("isVersionOf", entityIri)
                .add("generatedAtTime", now())
                .add("wasGeneratedBy", "urn:uuid:" + UUID.randomUUID())
                .add("wasAttributedTo", "https://example.com/fk-brunnen/apps/client-a")
                .add("status", "approved")
                .add("amount", "1250.50");
    }

    /** An unsigned later version that revises the given version. */
    public static JsonObjectBuilder revision(String entityIri, int version, String revises) {
        return version(entityIri, version).add("wasRevisionOf", revises);
    }

    public static JsonObject request(JsonObject document, String correlationKey) {
        JsonObjectBuilder metadata = Json.provider().createObjectBuilder()
                .add("producent", "test-producent")
                .add("publicerare", "test-publicerare")
                .add("mimerklientVersion", "0.0.0-test")
                .add("mimerDatamodelsVersion", "0.0.0-test");
        if (correlationKey != null) {
            metadata.add("korrelationsId", correlationKey);
        }
        return Json.provider().createObjectBuilder()
                .add("metadata", metadata)
                .add("data", document)
                .build();
    }
}
