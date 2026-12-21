package se.fk.brunnen.bifrost.error;

import java.net.URI;

/**
 * The distinct error types the API returns (T1S-API-05), so mimerklient can map
 * each one to its own error type (IF-APP-03).
 */
public enum ProblemType {
    MALFORMED_REQUEST(400, "malformed-request", "Malformed request"),
    MISSING_METADATA(400, "missing-metadata", "Missing or invalid metadata"),
    INVALID_CORRELATION_KEY(400, "invalid-correlation-key", "Missing or malformed correlation key"),
    MISSING_IDEMPOTENCY_KEY(400, "missing-idempotency-key", "Missing or malformed idempotency key"),
    UNAUTHORIZED(401, "unauthorized", "Missing or invalid token"),
    FORBIDDEN(403, "forbidden", "Access refused"),
    NOT_FOUND(404, "not-found", "No such delivery"),
    VERSION_CONFLICT(409, "version-conflict", "The version revised is no longer the current version"),
    VERSION_EXISTS(409, "version-exists", "The version IRI is already stored with different content"),
    IDEMPOTENCY_KEY_REUSED(409, "idempotency-key-reused", "Idempotency key reused with different content"),
    PAYLOAD_TOO_LARGE(413, "payload-too-large", "Document too large"),
    INVALID_JSON_LD(422, "invalid-json-ld", "Invalid JSON-LD"),
    MISSING_PROVENANCE(422, "missing-provenance", "Missing or invalid temporal provenance"),
    RECORD_TIME_OUT_OF_TOLERANCE(422, "record-time-out-of-tolerance", "Record time outside tolerance"),
    UNSUPPORTED_SCHEMA_VERSION(422, "unsupported-schema-version", "Unsupported schema version"),
    PROOF_MISSING(422, "proof-missing", "Proof missing"),
    PROOF_INVALID(422, "proof-invalid", "Proof failed verification"),
    INTERNAL_ERROR(500, "internal-error", "Internal error");

    private static final String PREFIX = "urn:fk-brunnen:bifrost:problem:";

    private final int status;
    private final String slug;
    private final String title;

    ProblemType(int status, String slug, String title) {
        this.status = status;
        this.slug = slug;
        this.title = title;
    }

    public int status() {
        return status;
    }

    /** Short name, also used as the reason label in metrics. */
    public String slug() {
        return slug;
    }

    public String title() {
        return title;
    }

    public URI uri() {
        return URI.create(PREFIX + slug);
    }
}
