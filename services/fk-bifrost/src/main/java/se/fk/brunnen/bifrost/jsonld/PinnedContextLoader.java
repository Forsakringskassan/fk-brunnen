package se.fk.brunnen.bifrost.jsonld;

import com.apicatalog.jsonld.JsonLdError;
import com.apicatalog.jsonld.JsonLdErrorCode;
import com.apicatalog.jsonld.document.Document;
import com.apicatalog.jsonld.document.JsonDocument;
import com.apicatalog.jsonld.loader.DocumentLoader;
import com.apicatalog.jsonld.loader.DocumentLoaderOptions;
import io.quarkus.runtime.Startup;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import se.fk.brunnen.bifrost.config.BifrostConfig;

/**
 * Loads JSON-LD contexts only from the local, pinned copies in configuration
 * (DB-T1-44). Every other IRI is refused, so the processor never goes to the
 * network.
 */
@Startup
@ApplicationScoped
public class PinnedContextLoader implements DocumentLoader {

    private final Map<URI, Document> pinned = new HashMap<>();

    @Inject
    public PinnedContextLoader(BifrostConfig config) {
        this(config.contexts().stream().collect(java.util.stream.Collectors.toMap(
                BifrostConfig.PinnedContext::iri, BifrostConfig.PinnedContext::resource)));
        for (String accepted : config.write().acceptedSchemaContexts()) {
            if (!pinned.containsKey(URI.create(accepted))) {
                throw new IllegalStateException("Accepted schema context is not pinned: " + accepted);
            }
        }
    }

    /** Pins the given contexts: context IRI to class path resource. */
    public PinnedContextLoader(Map<String, String> contexts) {
        contexts.forEach((iri, resource) -> pinned.put(URI.create(iri), read(resource)));
    }

    @Override
    public Document loadDocument(URI url, DocumentLoaderOptions options) throws JsonLdError {
        Document document = pinned.get(url);
        if (document == null) {
            throw new JsonLdError(JsonLdErrorCode.LOADING_REMOTE_CONTEXT_FAILED, "Context is not pinned: " + url);
        }
        return document;
    }

    public boolean isPinned(String iri) {
        try {
            return pinned.containsKey(URI.create(iri));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public Set<URI> pinnedIris() {
        return Set.copyOf(pinned.keySet());
    }

    private static Document read(String resource) {
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        try (InputStream in = loader.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("Pinned context not found on the class path: " + resource);
            }
            return JsonDocument.of(in);
        } catch (IOException | JsonLdError e) {
            throw new IllegalStateException("Pinned context could not be read: " + resource, e);
        }
    }
}
