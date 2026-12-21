package se.fk.brunnen.bifrost.jsonld;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import jakarta.json.JsonObject;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import se.fk.brunnen.bifrost.error.ProblemException;
import se.fk.brunnen.bifrost.error.ProblemType;
import se.fk.brunnen.bifrost.support.Documents;
import se.fk.brunnen.bifrost.support.UnitFixtures;

/** JSON-LD validation and temporal provenance checks (T1S-TST-01, DB-LD-06, DB-TP-01). */
class DocumentValidatorTest {

    private final DocumentValidator validator = UnitFixtures.validator(Clock.systemUTC());
    private final String entity = Documents.newEntityIri();

    @Test
    void acceptsAFirstVersion() {
        ValidatedDocument document = validator.validate(Documents.version(entity, 1).build());
        assertEquals(Documents.versionIri(entity, 1), document.versionIri());
        assertEquals(entity, document.entityIri());
        assertEquals(List.of("https://example.com/fk-brunnen/vocab#Decision"), document.types());
        assertEquals(Documents.EXAMPLE_CONTEXT, document.contextVersion());
        assertEquals(List.of(), document.revisionOf());
    }

    @Test
    void readsTheRevisedVersion() {
        String first = Documents.versionIri(entity, 1);
        ValidatedDocument document = validator.validate(Documents.revision(entity, 2, first).build());
        assertEquals(List.of(first), document.revisionOf());
    }

    @Test
    void rejectsMissingContext() {
        assertProblem(ProblemType.INVALID_JSON_LD, Documents.version(entity, 1).remove("@context").build());
    }

    @Test
    void rejectsAnInlineContext() {
        JsonObject document = Documents.version(entity, 1)
                .add("@context", Json.provider().createArrayBuilder()
                        .add(Documents.EXAMPLE_CONTEXT)
                        .add(Json.provider().createObjectBuilder().add("x", "https://example.com/x")))
                .build();
        assertProblem(ProblemType.INVALID_JSON_LD, document);
    }

    @Test
    void rejectsAContextThatIsNotPinned() {
        JsonObject document = Documents.version(entity, 1)
                .add("@context", Json.provider().createArrayBuilder()
                        .add(Documents.EXAMPLE_CONTEXT).add("https://example.com/remote/context"))
                .build();
        assertProblem(ProblemType.UNSUPPORTED_SCHEMA_VERSION, document);
    }

    @Test
    void rejectsADocumentWithoutSchemaContext() {
        JsonObject document = Documents.version(entity, 1)
                .add("@context", Documents.DATA_INTEGRITY_CONTEXT).build();
        assertProblem(ProblemType.UNSUPPORTED_SCHEMA_VERSION, document);
    }

    @Test
    void rejectsInvalidJsonLd() {
        // A protected term in the pinned context may not be redefined.
        JsonObject document = Documents.version(entity, 1)
                .add("@context", Json.provider().createArrayBuilder()
                        .add(Documents.EXAMPLE_CONTEXT).add(Documents.DATA_INTEGRITY_CONTEXT))
                .add("@type", Json.provider().createObjectBuilder().add("not", "valid"))
                .build();
        assertProblem(ProblemType.INVALID_JSON_LD, document);
    }

    @Test
    void rejectsARelativeVersionIri() {
        assertProblem(ProblemType.MISSING_PROVENANCE, Documents.version(entity, 1).add("id", "version/1").build());
    }

    @Test
    void rejectsMissingIsVersionOf() {
        assertProblem(ProblemType.MISSING_PROVENANCE, Documents.version(entity, 1).remove("isVersionOf").build());
    }

    @Test
    void rejectsTwoEntities() {
        JsonObject document = Documents.version(entity, 1)
                .add("isVersionOf", Json.provider().createArrayBuilder().add(entity).add(Documents.newEntityIri()))
                .build();
        assertProblem(ProblemType.MISSING_PROVENANCE, document);
    }

    @Test
    void rejectsMissingRecordTime() {
        assertProblem(ProblemType.MISSING_PROVENANCE, Documents.version(entity, 1).remove("generatedAtTime").build());
    }

    @Test
    void rejectsRecordTimeWithoutMilliseconds() {
        JsonObject document = Documents.version(entity, 1).add("generatedAtTime", "2026-12-21T10:00:00Z").build();
        assertProblem(ProblemType.MISSING_PROVENANCE, document);
    }

    @Test
    void rejectsRecordTimeNotInUtc() {
        JsonObject document = Documents.version(entity, 1)
                .add("generatedAtTime", "2026-12-21T10:00:00.000+01:00").build();
        assertProblem(ProblemType.MISSING_PROVENANCE, document);
    }

    @Test
    void rejectsMissingActivity() {
        assertProblem(ProblemType.MISSING_PROVENANCE, Documents.version(entity, 1).remove("wasGeneratedBy").build());
    }

    @Test
    void rejectsMissingAttribution() {
        assertProblem(ProblemType.MISSING_PROVENANCE, Documents.version(entity, 1).remove("wasAttributedTo").build());
    }

    @Test
    void rejectsARevisionOfItself() {
        JsonObject document = Documents.revision(entity, 1, Documents.versionIri(entity, 1)).build();
        assertProblem(ProblemType.MISSING_PROVENANCE, document);
    }

    @Test
    void checksRecordTimeAgainstTheClock() {
        Instant now = Instant.parse("2026-12-21T10:00:00Z");
        DocumentValidator validator = UnitFixtures.validator(Clock.fixed(now, ZoneOffset.UTC));
        JsonObject inTime = Documents.version(entity, 1)
                .add("generatedAtTime", Documents.format(now.minus(Duration.ofMinutes(4)))).build();
        validator.checkRecordTime(validator.validate(inTime));

        for (Duration skew : List.of(Duration.ofMinutes(6), Duration.ofMinutes(-6))) {
            JsonObject outOfTime = Documents.version(entity, 1)
                    .add("generatedAtTime", Documents.format(now.minus(skew))).build();
            ValidatedDocument document = validator.validate(outOfTime);
            ProblemException e = assertThrows(ProblemException.class, () -> validator.checkRecordTime(document));
            assertEquals(ProblemType.RECORD_TIME_OUT_OF_TOLERANCE, e.type());
        }
    }

    private void assertProblem(ProblemType expected, JsonObject document) {
        ProblemException e = assertThrows(ProblemException.class, () -> validator.validate(document));
        assertEquals(expected, e.type(), e.detail());
    }
}
