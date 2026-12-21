package se.fk.brunnen.bifrost.store;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import java.time.Clock;
import java.util.Collection;
import java.util.UUID;
import se.fk.brunnen.bifrost.access.AccessInput;

/** Writes the access log (module spec section 6, DB-DP-31). */
@ApplicationScoped
public class AccessLog {

    public enum Outcome {
        ALLOWED, REFUSED, ERROR;

        String logName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    private final Clock clock;

    public AccessLog(Clock clock) {
        this.clock = clock;
    }

    /** Writes an entry in the caller's transaction, so it is stored only if the work is. */
    @Transactional(Transactional.TxType.MANDATORY)
    public void inCurrentTransaction(String clientId, AccessInput.Purpose purpose, AccessInput.Action action,
            Collection<UUID> deliveryIds, Outcome outcome) {
        entry(clientId, purpose, action, deliveryIds, outcome).persist();
    }

    /** Writes an entry in its own transaction, so it is kept when the work is rolled back. */
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void separately(String clientId, AccessInput.Purpose purpose, AccessInput.Action action,
            Collection<UUID> deliveryIds, Outcome outcome) {
        entry(clientId, purpose, action, deliveryIds, outcome).persist();
    }

    private AccessLogEntry entry(String clientId, AccessInput.Purpose purpose, AccessInput.Action action,
            Collection<UUID> deliveryIds, Outcome outcome) {
        AccessLogEntry entry = new AccessLogEntry();
        entry.at = clock.instant();
        entry.clientId = clientId;
        if (purpose != null) {
            entry.avsandare = purpose.avsandare();
            entry.kortnr = purpose.kortnr();
            entry.breadcrumbId = purpose.breadcrumbId();
        }
        entry.action = action.logName();
        entry.deliveryIds = deliveryIds.toArray(UUID[]::new);
        entry.outcome = outcome.logName();
        return entry;
    }
}
