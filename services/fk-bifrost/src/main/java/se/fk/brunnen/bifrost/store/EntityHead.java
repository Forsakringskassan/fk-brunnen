package se.fk.brunnen.bifrost.store;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** The current version of an entity (IF-IL-04). */
@Entity
@Table(name = "entity_head")
public class EntityHead extends PanacheEntityBase {

    @Id
    @Column(name = "entity_iri")
    public String entityIri;

    @Column(name = "version_iri", nullable = false)
    public String versionIri;
}
