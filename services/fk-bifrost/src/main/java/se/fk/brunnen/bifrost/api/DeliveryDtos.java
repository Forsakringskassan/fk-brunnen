package se.fk.brunnen.bifrost.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonRawValue;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import se.fk.brunnen.bifrost.store.DocumentVersion;
import se.fk.brunnen.bifrost.write.StoredDelivery;

/** Response bodies. The field names follow the upstream client where it has them (open question Q1). */
public final class DeliveryDtos {

    private DeliveryDtos() {
    }

    /** Answer to a successful write (T1S-API-02). */
    public record StoreResponse(
            UUID id,
            String versionIri,
            String entityIri,
            String korrelationsId,
            Instant acceptedAt) {

        static StoreResponse of(StoredDelivery delivery) {
            return new StoreResponse(delivery.deliveryId(), delivery.versionIri(), delivery.entityIri(),
                    delivery.correlationKey(), delivery.acceptedAt());
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record DeliveryMetadata(
            String producent,
            String publicerare,
            String contextVersion,
            String mimerklientVersion,
            String mimerDatamodelsVersion) {
    }

    /** A stored delivery, with the document exactly as stored (T1S-API-03). */
    public record Delivery(
            UUID id,
            String versionIri,
            String entityIri,
            String korrelationsId,
            Instant acceptedAt,
            Instant generatedAt,
            DeliveryMetadata metadata,
            @Schema(type = SchemaType.OBJECT, description = "The JSON-LD document version with its proofs")
            @JsonRawValue String data) {

        static Delivery of(DocumentVersion version) {
            return new Delivery(version.deliveryId, version.versionIri, version.entityIri,
                    version.correlationKey, version.acceptedAt, version.generatedAt,
                    new DeliveryMetadata(version.producent, version.publicerare, version.contextVersion,
                            version.clientVersion, version.datamodelsVersion),
                    version.document);
        }
    }

    /** One page of deliveries under a correlation key (T1S-API-04). */
    public record DeliveryPage(
            String korrelationsId,
            int page,
            int size,
            boolean hasMore,
            List<Delivery> items) {
    }
}
