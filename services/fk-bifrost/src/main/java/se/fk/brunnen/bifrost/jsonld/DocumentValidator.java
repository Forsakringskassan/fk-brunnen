package se.fk.brunnen.bifrost.jsonld;

import com.apicatalog.jsonld.JsonLd;
import com.apicatalog.jsonld.JsonLdError;
import com.apicatalog.jsonld.document.JsonDocument;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.json.JsonArray;
import jakarta.json.JsonObject;
import jakarta.json.JsonValue;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import se.fk.brunnen.bifrost.config.BifrostConfig;
import se.fk.brunnen.bifrost.error.ProblemException;
import se.fk.brunnen.bifrost.error.ProblemType;

/**
 * Checks that a document is valid JSON-LD (DB-LD-06) in an accepted schema
 * version (IF-MK-20), and carries temporal provenance (DB-TP-01, DB-TP-02,
 * DB-TP-10, DB-TP-12) with a record time within tolerance (IF-SIG-08).
 *
 * <p>Error details name the rule that failed, never document content (T1S-API-06).
 */
@ApplicationScoped
public class DocumentValidator {

    static final String DCTERMS_IS_VERSION_OF = "http://purl.org/dc/terms/isVersionOf";
    static final String PROV = "http://www.w3.org/ns/prov#";
    static final String PROV_GENERATED_AT_TIME = PROV + "generatedAtTime";
    static final String PROV_WAS_GENERATED_BY = PROV + "wasGeneratedBy";
    static final String PROV_WAS_ATTRIBUTED_TO = PROV + "wasAttributedTo";
    static final String PROV_WAS_REVISION_OF = PROV + "wasRevisionOf";
    static final String XSD_DATE_TIME = "http://www.w3.org/2001/XMLSchema#dateTime";

    /** UTC, with at least millisecond precision (DB-TP-10). */
    private static final Pattern RECORD_TIME =
            Pattern.compile("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3,9}(Z|\\+00:00)");

    private final PinnedContextLoader loader;
    private final Set<String> acceptedSchemaContexts;
    private final Duration tolerance;
    private final Clock clock;

    @jakarta.inject.Inject
    public DocumentValidator(PinnedContextLoader loader, BifrostConfig config, Clock clock) {
        this(loader, Set.copyOf(config.write().acceptedSchemaContexts()), config.write().recordTimeTolerance(), clock);
    }

    public DocumentValidator(PinnedContextLoader loader, Set<String> acceptedSchemaContexts, Duration tolerance,
            Clock clock) {
        this.loader = loader;
        this.acceptedSchemaContexts = Set.copyOf(acceptedSchemaContexts);
        this.tolerance = tolerance;
        this.clock = clock;
    }

    public ValidatedDocument validate(JsonObject document) {
        String contextVersion = schemaContext(document);
        JsonObject node = expandSingleNode(document);

        String versionIri = absoluteIri(node.get("@id"))
                .orElseThrow(() -> provenance("the version has no absolute IRI as @id"));
        String entityIri = single(node, DCTERMS_IS_VERSION_OF, "dcterms:isVersionOf")
                .flatMap(DocumentValidator::idOf)
                .orElseThrow(() -> provenance("dcterms:isVersionOf must name one entity IRI"));
        if (entityIri.equals(versionIri)) {
            throw provenance("the version IRI must differ from the entity IRI");
        }
        Instant generatedAt = recordTime(node);
        requireReference(node, PROV_WAS_GENERATED_BY, "prov:wasGeneratedBy");
        requireReference(node, PROV_WAS_ATTRIBUTED_TO, "prov:wasAttributedTo");

        List<String> revisionOf = new ArrayList<>();
        for (JsonValue value : values(node, PROV_WAS_REVISION_OF)) {
            revisionOf.add(idOf(value).orElseThrow(() -> provenance("prov:wasRevisionOf must name version IRIs")));
        }
        if (revisionOf.contains(versionIri)) {
            throw provenance("a version cannot be a revision of itself");
        }

        List<String> types = new ArrayList<>();
        for (JsonValue type : values(node, "@type")) {
            if (type.getValueType() == JsonValue.ValueType.STRING) {
                types.add(((jakarta.json.JsonString) type).getString());
            }
        }

        return new ValidatedDocument(versionIri, entityIri, List.copyOf(types), contextVersion,
                List.copyOf(revisionOf), generatedAt);
    }

    /**
     * The document must reference its contexts by IRI only, all of them pinned
     * (DB-LD-03, DB-T1-44), and exactly one of them must be an accepted schema
     * context. That context is the document's context version (DB-T1-25).
     */
    private String schemaContext(JsonObject document) {
        JsonValue context = document.get("@context");
        if (context == null) {
            throw new ProblemException(ProblemType.INVALID_JSON_LD, "the document has no @context");
        }
        List<String> iris = new ArrayList<>();
        if (context.getValueType() == JsonValue.ValueType.STRING) {
            iris.add(((jakarta.json.JsonString) context).getString());
        } else if (context.getValueType() == JsonValue.ValueType.ARRAY) {
            for (JsonValue entry : context.asJsonArray()) {
                if (entry.getValueType() != JsonValue.ValueType.STRING) {
                    throw new ProblemException(ProblemType.INVALID_JSON_LD,
                            "@context must list context IRIs only, not inline contexts");
                }
                iris.add(((jakarta.json.JsonString) entry).getString());
            }
        } else {
            throw new ProblemException(ProblemType.INVALID_JSON_LD,
                    "@context must be a context IRI or a list of context IRIs");
        }
        for (String iri : iris) {
            if (!loader.isPinned(iri)) {
                throw new ProblemException(ProblemType.UNSUPPORTED_SCHEMA_VERSION,
                        "context is not one the service knows: " + iri);
            }
        }
        List<String> schema = iris.stream().filter(acceptedSchemaContexts::contains).toList();
        if (schema.size() != 1) {
            throw new ProblemException(ProblemType.UNSUPPORTED_SCHEMA_VERSION,
                    "the document must reference exactly one accepted schema context");
        }
        return schema.getFirst();
    }

    private JsonObject expandSingleNode(JsonObject document) {
        JsonArray expanded;
        try {
            expanded = JsonLd.expand(JsonDocument.of(document)).loader(loader).get();
        } catch (JsonLdError e) {
            throw new ProblemException(ProblemType.INVALID_JSON_LD,
                    "JSON-LD expansion failed: " + e.getCode());
        } catch (RuntimeException e) {
            throw new ProblemException(ProblemType.INVALID_JSON_LD, "JSON-LD expansion failed");
        }
        if (expanded.size() != 1 || expanded.get(0).getValueType() != JsonValue.ValueType.OBJECT) {
            throw provenance("the document must describe exactly one version node at the top level");
        }
        JsonObject node = expanded.getJsonObject(0);
        if (node.containsKey("@graph")) {
            throw provenance("the document must describe exactly one version node at the top level");
        }
        return node;
    }

    private Instant recordTime(JsonObject node) {
        JsonObject value = single(node, PROV_GENERATED_AT_TIME, "prov:generatedAtTime")
                .filter(v -> v.getValueType() == JsonValue.ValueType.OBJECT)
                .map(JsonValue::asJsonObject)
                .orElseThrow(() -> provenance("prov:generatedAtTime must have one value"));
        if (!XSD_DATE_TIME.equals(Json.string(value, "@type").orElse(null))) {
            throw provenance("prov:generatedAtTime must be an xsd:dateTime");
        }
        String text = Json.string(value, "@value")
                .orElseThrow(() -> provenance("prov:generatedAtTime must be an xsd:dateTime"));
        if (!RECORD_TIME.matcher(text).matches()) {
            throw provenance("prov:generatedAtTime must be in UTC with at least millisecond precision");
        }
        try {
            return OffsetDateTime.parse(text).withOffsetSameInstant(ZoneOffset.UTC).toInstant();
        } catch (DateTimeParseException e) {
            throw provenance("prov:generatedAtTime is not a valid xsd:dateTime");
        }
    }

    /** Checks the record time against the service clock (IF-SIG-08). */
    public void checkRecordTime(ValidatedDocument document) {
        Instant generatedAt = document.generatedAt();
        Duration skew = Duration.between(clock.instant(), generatedAt).abs();
        if (skew.compareTo(tolerance) > 0) {
            throw new ProblemException(ProblemType.RECORD_TIME_OUT_OF_TOLERANCE,
                    "prov:generatedAtTime differs from the service clock by more than " + tolerance);
        }
    }

    private static void requireReference(JsonObject node, String property, String name) {
        List<JsonValue> values = values(node, property);
        if (values.isEmpty() || values.stream().anyMatch(v -> idOf(v).isEmpty())) {
            throw provenance(name + " must name at least one IRI");
        }
    }

    private static java.util.Optional<JsonValue> single(JsonObject node, String property, String name) {
        List<JsonValue> values = values(node, property);
        if (values.size() > 1) {
            throw provenance(name + " must have exactly one value");
        }
        return values.stream().findFirst();
    }

    private static List<JsonValue> values(JsonObject node, String property) {
        JsonValue value = node.get(property);
        if (value == null) {
            return List.of();
        }
        return value.getValueType() == JsonValue.ValueType.ARRAY ? value.asJsonArray() : List.of(value);
    }

    private static java.util.Optional<String> idOf(JsonValue value) {
        if (value.getValueType() != JsonValue.ValueType.OBJECT) {
            return java.util.Optional.empty();
        }
        JsonObject object = value.asJsonObject();
        return absoluteIri(object.get("@id"));
    }

    private static java.util.Optional<String> absoluteIri(JsonValue value) {
        if (value == null || value.getValueType() != JsonValue.ValueType.STRING) {
            return java.util.Optional.empty();
        }
        String text = ((jakarta.json.JsonString) value).getString();
        if (text.startsWith("_:")) {
            return java.util.Optional.empty();
        }
        try {
            return URI.create(text).isAbsolute() ? java.util.Optional.of(text) : java.util.Optional.empty();
        } catch (IllegalArgumentException e) {
            return java.util.Optional.empty();
        }
    }

    private static ProblemException provenance(String detail) {
        return new ProblemException(ProblemType.MISSING_PROVENANCE, detail);
    }
}
