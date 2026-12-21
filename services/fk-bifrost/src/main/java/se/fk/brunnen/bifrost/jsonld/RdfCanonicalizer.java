package se.fk.brunnen.bifrost.jsonld;

import com.apicatalog.jsonld.JsonLd;
import com.apicatalog.jsonld.JsonLdError;
import com.apicatalog.jsonld.document.JsonDocument;
import com.apicatalog.rdf.canon.RdfCanon;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.json.JsonObject;

/**
 * Turns a JSON-LD document into its RDF Dataset Canonicalization (RDFC-1.0)
 * form as canonical N-Quads (DB-T1-42), loading contexts only from pinned copies.
 */
@ApplicationScoped
public class RdfCanonicalizer {

    private final PinnedContextLoader loader;

    public RdfCanonicalizer(PinnedContextLoader loader) {
        this.loader = loader;
    }

    public String canonicalNQuads(JsonObject document) throws JsonLdError {
        RdfCanon canon = RdfCanon.create("SHA-256");
        JsonLd.toRdf(JsonDocument.of(document)).loader(loader).provide(canon);
        StringBuilder nquads = new StringBuilder();
        canon.provide(line -> {
            nquads.append(line);
            if (!line.endsWith("\n")) {
                nquads.append('\n');
            }
        });
        return nquads.toString();
    }
}
