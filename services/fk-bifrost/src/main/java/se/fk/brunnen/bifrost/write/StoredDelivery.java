package se.fk.brunnen.bifrost.write;

import java.time.Instant;
import java.util.UUID;
import se.fk.brunnen.bifrost.store.DocumentVersion;

/**
 * The result of a write (T1S-API-02).
 *
 * @param replayed true when the write was a retry answered from an earlier result
 */
public record StoredDelivery(
        UUID deliveryId,
        String versionIri,
        String entityIri,
        String correlationKey,
        Instant acceptedAt,
        boolean replayed) {

    static StoredDelivery of(DocumentVersion version, boolean replayed) {
        return new StoredDelivery(version.deliveryId, version.versionIri, version.entityIri,
                version.correlationKey, version.acceptedAt, replayed);
    }
}
