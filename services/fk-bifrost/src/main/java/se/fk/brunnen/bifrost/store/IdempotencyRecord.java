package se.fk.brunnen.bifrost.store;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/** The result of a write, kept so a retry gets the same answer (DB-T1-65). */
@Entity
@Table(name = "idempotency_record")
public class IdempotencyRecord extends PanacheEntityBase {

    @Embeddable
    public record Key(
            @Column(name = "owner_client_id") String ownerClientId,
            @Column(name = "idempotency_key") String idempotencyKey) implements Serializable {
    }

    @EmbeddedId
    public Key id;

    @Column(name = "request_hash", nullable = false)
    public byte[] requestHash;

    @Column(name = "delivery_id", nullable = false)
    public UUID deliveryId;

    @Column(name = "created_at", nullable = false)
    public Instant createdAt;
}
