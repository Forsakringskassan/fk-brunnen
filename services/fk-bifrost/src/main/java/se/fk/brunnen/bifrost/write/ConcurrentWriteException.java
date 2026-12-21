package se.fk.brunnen.bifrost.write;

/** A unique constraint was hit because another write committed first. */
class ConcurrentWriteException extends RuntimeException {

    ConcurrentWriteException(String constraint) {
        super(constraint, null, false, false);
    }
}
