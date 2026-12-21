package se.fk.brunnen.bifrost.error;

/**
 * An error answered with Problem Details (RFC 9457). The detail text MUST NOT
 * contain document content or personal data (T1S-API-06).
 */
public class ProblemException extends RuntimeException {

    private final ProblemType type;

    public ProblemException(ProblemType type, String detail) {
        super(detail, null, false, false);
        this.type = type;
    }

    public ProblemException(ProblemType type, String detail, Throwable cause) {
        super(detail, cause, false, false);
        this.type = type;
    }

    public ProblemType type() {
        return type;
    }

    public String detail() {
        return getMessage();
    }
}
