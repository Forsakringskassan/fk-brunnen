package se.fk.brunnen.bifrost.store;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A stored document version (module spec section 6). Never changed once stored (T1S-WR-03). */
@Entity
@Immutable
@Table(name = "document_version")
public class DocumentVersion extends PanacheEntityBase {

    @Id
    @Column(name = "delivery_id")
    public UUID deliveryId;

    @Column(name = "version_iri", nullable = false, updatable = false)
    public String versionIri;

    @Column(name = "entity_iri", nullable = false, updatable = false)
    public String entityIri;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "types", nullable = false, updatable = false)
    public String[] types;

    @Column(name = "context_version", nullable = false, updatable = false)
    public String contextVersion;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "revision_of", nullable = false, updatable = false)
    public String[] revisionOf;

    @Column(name = "generated_at", nullable = false, updatable = false)
    public Instant generatedAt;

    @Column(name = "accepted_at", nullable = false, updatable = false)
    public Instant acceptedAt;

    @Column(name = "correlation_key", nullable = false, updatable = false)
    public String correlationKey;

    @Column(name = "owner_client_id", nullable = false, updatable = false)
    public String ownerClientId;

    @Column(name = "producent", nullable = false, updatable = false)
    public String producent;

    @Column(name = "publicerare", nullable = false, updatable = false)
    public String publicerare;

    @Column(name = "breadcrumb_id", nullable = false, updatable = false)
    public String breadcrumbId;

    @Column(name = "client_version", updatable = false)
    public String clientVersion;

    @Column(name = "datamodels_version", updatable = false)
    public String datamodelsVersion;

    /** The document as received, with its proofs. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "document", nullable = false, updatable = false, columnDefinition = "jsonb")
    public String document;

    public static Optional<DocumentVersion> findByVersionIri(String versionIri) {
        return find("versionIri", versionIri).firstResultOptional();
    }
}
