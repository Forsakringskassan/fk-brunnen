package se.fk.brunnen.bifrost.write;

import io.quarkus.hibernate.orm.panache.Panache;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.json.JsonObject;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceException;
import jakarta.transaction.Transactional;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import se.fk.brunnen.bifrost.access.AccessInput;
import se.fk.brunnen.bifrost.error.ProblemException;
import se.fk.brunnen.bifrost.error.ProblemType;
import se.fk.brunnen.bifrost.jsonld.DocumentValidator;
import se.fk.brunnen.bifrost.jsonld.Json;
import se.fk.brunnen.bifrost.jsonld.ValidatedDocument;
import se.fk.brunnen.bifrost.proof.ProofVerifier;
import se.fk.brunnen.bifrost.store.AccessLog;
import se.fk.brunnen.bifrost.store.DocumentVersion;
import se.fk.brunnen.bifrost.store.EntityHead;
import se.fk.brunnen.bifrost.store.IdempotencyRecord;

/**
 * Steps 2 to 7 of a write (module spec section 5), in one database
 * transaction: the proof is verified in the same transaction that stores the
 * document (DB-T1-40), and nothing remains if any check fails (T1S-WR-01).
 */
@ApplicationScoped
class WriteTransaction {

    private final DocumentValidator validator;
    private final ProofVerifier proofVerifier;
    private final AccessLog accessLog;
    private final Clock clock;

    WriteTransaction(DocumentValidator validator, ProofVerifier proofVerifier, AccessLog accessLog, Clock clock) {
        this.validator = validator;
        this.proofVerifier = proofVerifier;
        this.accessLog = accessLog;
        this.clock = clock;
    }

    @Transactional
    StoredDelivery store(WriteCommand command) {
        String owner = command.caller().clientId();

        Optional<StoredDelivery> earlier = replay(command);
        if (earlier.isPresent()) {
            return earlier.get();
        }

        ValidatedDocument document = validator.validate(command.document());

        // A second write of a stored version IRI is a retry if the content is
        // the same, and is refused otherwise (T1S-WR-02). The stored content
        // was verified when it was first written.
        Optional<DocumentVersion> stored = DocumentVersion.findByVersionIri(document.versionIri());
        if (stored.isPresent()) {
            DocumentVersion version = stored.get();
            if (!version.ownerClientId.equals(owner) || !sameContent(version.document, command.document())) {
                throw new ProblemException(ProblemType.VERSION_EXISTS,
                        "the version IRI is already stored with different content");
            }
            finish(command, version);
            return StoredDelivery.of(version, true);
        }

        validator.checkRecordTime(document);
        proofVerifier.verify(command.document(), owner);
        EntityHead head = checkVersionChain(document);

        DocumentVersion version = newVersion(command, document);
        version.persist();
        if (head == null) {
            head = new EntityHead();
            head.entityIri = document.entityIri();
            head.versionIri = document.versionIri();
            head.persist();
        } else {
            head.versionIri = document.versionIri();
        }
        finish(command, version);
        return StoredDelivery.of(version, false);
    }

    /** Answers a retry of an earlier write with its stored result (DB-T1-65). */
    @Transactional
    Optional<StoredDelivery> replay(WriteCommand command) {
        IdempotencyRecord record = IdempotencyRecord.findById(
                new IdempotencyRecord.Key(command.caller().clientId(), command.idempotencyKey()));
        if (record == null) {
            return Optional.empty();
        }
        if (!MessageDigest.isEqual(record.requestHash, command.requestHash())) {
            throw new ProblemException(ProblemType.IDEMPOTENCY_KEY_REUSED,
                    "the idempotency key was used before for a different request");
        }
        DocumentVersion version = DocumentVersion.findById(record.deliveryId);
        accessLog.inCurrentTransaction(command.caller().clientId(), command.purpose(), AccessInput.Action.WRITE,
                List.of(version.deliveryId), AccessLog.Outcome.ALLOWED);
        return Optional.of(StoredDelivery.of(version, true));
    }

    /**
     * A first version must not revise anything; a later version must revise
     * the entity's current version (IF-IL-04). Locks the head row, so two
     * writes to one entity are checked one after the other.
     */
    private static EntityHead checkVersionChain(ValidatedDocument document) {
        EntityHead head = EntityHead.findById(document.entityIri(), LockModeType.PESSIMISTIC_WRITE);
        List<String> revisionOf = document.revisionOf();
        if (revisionOf.isEmpty()) {
            if (head != null) {
                throw new ProblemException(ProblemType.VERSION_CONFLICT,
                        "the entity already has a current version, which the new version must revise");
            }
            return null;
        }
        if (head == null) {
            throw new ProblemException(ProblemType.VERSION_CONFLICT,
                    "the version revises a version of an entity that has no stored versions");
        }
        if (!revisionOf.contains(head.versionIri)) {
            throw new ProblemException(ProblemType.VERSION_CONFLICT,
                    "the version revised is no longer the current version of the entity");
        }
        for (String revised : revisionOf) {
            boolean ofSameEntity = DocumentVersion.findByVersionIri(revised)
                    .map(v -> v.entityIri.equals(document.entityIri()))
                    .orElse(false);
            if (!ofSameEntity) {
                throw new ProblemException(ProblemType.VERSION_CONFLICT,
                        "prov:wasRevisionOf names a version that is not a stored version of the entity");
            }
        }
        return head;
    }

    private DocumentVersion newVersion(WriteCommand command, ValidatedDocument document) {
        WriteMetadata metadata = command.metadata();
        DocumentVersion version = new DocumentVersion();
        version.deliveryId = UUID.randomUUID();
        version.versionIri = document.versionIri();
        version.entityIri = document.entityIri();
        version.types = document.types().toArray(String[]::new);
        version.contextVersion = document.contextVersion();
        version.revisionOf = document.revisionOf().toArray(String[]::new);
        version.generatedAt = document.generatedAt();
        // PostgreSQL keeps microseconds; truncate so the answer matches what is stored.
        version.acceptedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
        version.correlationKey = metadata.korrelationsId();
        version.ownerClientId = command.caller().clientId();
        version.producent = metadata.producent();
        version.publicerare = metadata.publicerare();
        version.breadcrumbId = command.purpose().breadcrumbId();
        version.clientVersion = metadata.mimerklientVersion();
        version.datamodelsVersion = metadata.mimerDatamodelsVersion();
        version.document = command.document().toString();
        return version;
    }

    /** Records the idempotency key and the access log entry, then flushes to surface concurrent writes. */
    private void finish(WriteCommand command, DocumentVersion version) {
        IdempotencyRecord record = new IdempotencyRecord();
        record.id = new IdempotencyRecord.Key(command.caller().clientId(), command.idempotencyKey());
        record.requestHash = command.requestHash();
        record.deliveryId = version.deliveryId;
        record.createdAt = clock.instant();
        record.persist();
        accessLog.inCurrentTransaction(command.caller().clientId(), command.purpose(), AccessInput.Action.WRITE,
                List.of(version.deliveryId), AccessLog.Outcome.ALLOWED);
        try {
            Panache.getEntityManager().flush();
        } catch (PersistenceException e) {
            throw constraintViolation(e);
        }
    }

    private static RuntimeException constraintViolation(PersistenceException e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof ConstraintViolationException violation) {
                return new ConcurrentWriteException(violation.getConstraintName());
            }
        }
        return e;
    }

    private static boolean sameContent(String storedDocument, JsonObject received) {
        return Json.parseObject(storedDocument)
                .map(stored -> Json.canonical(stored).equals(Json.canonical(received)))
                .orElse(false);
    }

    /** Removes idempotency records older than the cutoff. */
    @Transactional
    long removeIdempotencyRecordsBefore(Instant cutoff) {
        return IdempotencyRecord.delete("createdAt < ?1", cutoff);
    }
}
