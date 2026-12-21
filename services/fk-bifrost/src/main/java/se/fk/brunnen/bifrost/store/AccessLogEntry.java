package se.fk.brunnen.bifrost.store;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** An entry in the access log for personal data (DB-DP-31). Append-only (T1S-DM-01). */
@Entity
@Immutable
@Table(name = "access_log")
public class AccessLogEntry extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "at", nullable = false)
    public Instant at;

    @Column(name = "client_id")
    public String clientId;

    @Column(name = "avsandare")
    public String avsandare;

    @Column(name = "kortnr")
    public String kortnr;

    @Column(name = "breadcrumb_id")
    public String breadcrumbId;

    @Column(name = "action", nullable = false)
    public String action;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "delivery_ids", nullable = false)
    public UUID[] deliveryIds;

    @Column(name = "outcome", nullable = false)
    public String outcome;
}
