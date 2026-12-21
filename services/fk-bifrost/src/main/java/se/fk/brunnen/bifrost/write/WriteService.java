package se.fk.brunnen.bifrost.write;

import io.micrometer.core.instrument.MeterRegistry;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.Clock;
import java.util.List;
import org.jboss.logging.Logger;
import se.fk.brunnen.bifrost.access.AccessInput;
import se.fk.brunnen.bifrost.config.BifrostConfig;
import se.fk.brunnen.bifrost.error.ProblemException;
import se.fk.brunnen.bifrost.error.ProblemType;
import se.fk.brunnen.bifrost.store.AccessLog;

/**
 * Stores document versions. Runs the write transaction, retries it once when a
 * concurrent write got there first, and records refused writes in the access
 * log and in metrics (T1S-OPS-05).
 */
@ApplicationScoped
public class WriteService {

    private static final Logger LOG = Logger.getLogger(WriteService.class);

    private final WriteTransaction transaction;
    private final AccessLog accessLog;
    private final MeterRegistry metrics;
    private final BifrostConfig config;
    private final Clock clock;

    WriteService(WriteTransaction transaction, AccessLog accessLog, MeterRegistry metrics,
            BifrostConfig config, Clock clock) {
        this.transaction = transaction;
        this.accessLog = accessLog;
        this.metrics = metrics;
        this.config = config;
        this.clock = clock;
    }

    public StoredDelivery store(WriteCommand command) {
        try {
            StoredDelivery result = storeWithRetry(command);
            metrics.counter("bifrost.writes", "result", result.replayed() ? "replayed" : "stored").increment();
            return result;
        } catch (ProblemException e) {
            refused(command, e.type());
            throw e;
        } catch (RuntimeException e) {
            refused(command, ProblemType.INTERNAL_ERROR);
            throw e;
        }
    }

    /** Records a write refused before it reached the write transaction. */
    public void refused(String clientId, AccessInput.Purpose purpose, ProblemType reason) {
        countRejected(reason);
        accessLog.separately(clientId, purpose, AccessInput.Action.WRITE, List.of(), outcome(reason));
    }

    private StoredDelivery storeWithRetry(WriteCommand command) {
        try {
            return transaction.store(command);
        } catch (ConcurrentWriteException first) {
            // Another write committed first. A new attempt sees its result:
            // a replay, a retry of the same version, or a conflict.
            try {
                return transaction.store(command);
            } catch (ConcurrentWriteException second) {
                throw new ProblemException(ProblemType.VERSION_CONFLICT,
                        "a concurrent write changed the entity; read it again");
            }
        }
    }

    private void refused(WriteCommand command, ProblemType reason) {
        refused(command.caller().clientId(), command.purpose(), reason);
    }

    private void countRejected(ProblemType reason) {
        metrics.counter("bifrost.writes.rejected", "reason", reason.slug()).increment();
        if (reason == ProblemType.VERSION_CONFLICT) {
            metrics.counter("bifrost.writes.conflicts").increment();
        }
    }

    private static AccessLog.Outcome outcome(ProblemType reason) {
        return reason.status() >= 500 ? AccessLog.Outcome.ERROR : AccessLog.Outcome.REFUSED;
    }

    @Scheduled(every = "${bifrost.idempotency.cleanup-every}", delayed = "1m",
            concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void removeExpiredIdempotencyRecords() {
        long removed = transaction.removeIdempotencyRecordsBefore(
                clock.instant().minus(config.idempotency().lifetime()));
        if (removed > 0) {
            LOG.infof("Removed %d expired idempotency records", removed);
        }
    }
}
