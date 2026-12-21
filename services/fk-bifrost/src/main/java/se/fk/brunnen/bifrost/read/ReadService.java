package se.fk.brunnen.bifrost.read;

import io.quarkus.panache.common.Parameters;
import io.quarkus.panache.common.Sort;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import se.fk.brunnen.bifrost.access.AccessDecision;
import se.fk.brunnen.bifrost.access.AccessInput;
import se.fk.brunnen.bifrost.access.AccessPolicy;
import se.fk.brunnen.bifrost.error.ProblemException;
import se.fk.brunnen.bifrost.error.ProblemType;
import se.fk.brunnen.bifrost.security.Caller;
import se.fk.brunnen.bifrost.store.AccessLog;
import se.fk.brunnen.bifrost.store.DocumentVersion;

/** Fetches and lists deliveries, after asking the access policy (T1S-SEC-10, T1S-SEC-11). */
@ApplicationScoped
public class ReadService {

    public record Page(List<DocumentVersion> items, boolean hasMore) {
    }

    private final AccessPolicy policy;
    private final AccessLog accessLog;

    public ReadService(AccessPolicy policy, AccessLog accessLog) {
        this.policy = policy;
        this.accessLog = accessLog;
    }

    @Transactional
    public DocumentVersion fetch(Caller caller, AccessInput.Purpose purpose, UUID deliveryId) {
        DocumentVersion version = DocumentVersion.findById(deliveryId);
        if (version == null) {
            accessLog.separately(caller.clientId(), purpose, AccessInput.Action.READ, List.of(),
                    AccessLog.Outcome.REFUSED);
            throw new ProblemException(ProblemType.NOT_FOUND, null);
        }
        AccessInput input = new AccessInput(
                new AccessInput.Subject(caller.clientId(), caller.claims()),
                AccessInput.Action.READ,
                new AccessInput.Resource(AccessInput.Resource.DOCUMENT_VERSION, version.deliveryId,
                        version.ownerClientId, version.correlationKey),
                purpose);
        if (!policy.decide(input).allowed()) {
            accessLog.separately(caller.clientId(), purpose, AccessInput.Action.READ, List.of(deliveryId),
                    AccessLog.Outcome.REFUSED);
            throw new ProblemException(ProblemType.FORBIDDEN, "the delivery is not owned by the caller");
        }
        accessLog.inCurrentTransaction(caller.clientId(), purpose, AccessInput.Action.READ, List.of(deliveryId),
                AccessLog.Outcome.ALLOWED);
        return version;
    }

    /**
     * Lists deliveries under a correlation key, ordered by accept time
     * (T1S-API-04). A key the caller has not written under gives an empty page.
     */
    @Transactional
    public Page list(Caller caller, AccessInput.Purpose purpose, String correlationKey,
            Instant from, Instant tom, int page, int size) {
        AccessInput input = new AccessInput(
                new AccessInput.Subject(caller.clientId(), caller.claims()),
                AccessInput.Action.LIST,
                new AccessInput.Resource(AccessInput.Resource.DOCUMENT_VERSION, null, null, correlationKey),
                purpose);
        AccessDecision decision = policy.decide(input);
        if (!decision.allowed()) {
            accessLog.separately(caller.clientId(), purpose, AccessInput.Action.LIST, List.of(),
                    AccessLog.Outcome.REFUSED);
            throw new ProblemException(ProblemType.FORBIDDEN, null);
        }

        StringBuilder query = new StringBuilder("correlationKey = :key");
        Parameters parameters = Parameters.with("key", correlationKey);
        if (decision.restrictToOwner().isPresent()) {
            query.append(" and ownerClientId = :owner");
            parameters.and("owner", decision.restrictToOwner().get());
        }
        if (from != null) {
            query.append(" and acceptedAt >= :from");
            parameters.and("from", from);
        }
        if (tom != null) {
            query.append(" and acceptedAt <= :tom");
            parameters.and("tom", tom);
        }
        int first = page * size;
        // Fetch one more than a page, to know if there is a next page.
        List<DocumentVersion> rows = DocumentVersion
                .<DocumentVersion>find(query.toString(), Sort.by("acceptedAt").and("deliveryId"), parameters)
                .range(first, first + size)
                .list();
        boolean hasMore = rows.size() > size;
        List<DocumentVersion> items = hasMore ? rows.subList(0, size) : rows;

        accessLog.inCurrentTransaction(caller.clientId(), purpose, AccessInput.Action.LIST,
                items.stream().map(v -> v.deliveryId).toList(), AccessLog.Outcome.ALLOWED);
        return new Page(List.copyOf(items), hasMore);
    }
}
