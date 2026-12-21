package se.fk.brunnen.bifrost.jsonld;

import java.time.Instant;
import java.util.List;

/** The facts the service takes from a valid document version (DB-TP-01, DB-T1-25). */
public record ValidatedDocument(
        String versionIri,
        String entityIri,
        List<String> types,
        String contextVersion,
        List<String> revisionOf,
        Instant generatedAt) {
}
