package se.fk.brunnen.bifrost.write;

import jakarta.json.JsonObject;
import se.fk.brunnen.bifrost.access.AccessInput;
import se.fk.brunnen.bifrost.security.Caller;

/**
 * A checked write request.
 *
 * @param requestHash SHA-256 of the canonical (RFC 8785) request body, to spot
 *     an idempotency key reused with different content
 */
public record WriteCommand(
        Caller caller,
        AccessInput.Purpose purpose,
        WriteMetadata metadata,
        JsonObject document,
        String idempotencyKey,
        byte[] requestHash) {
}
