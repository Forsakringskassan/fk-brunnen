package se.fk.brunnen.bifrost.api;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import java.util.regex.Pattern;
import se.fk.brunnen.bifrost.error.ProblemException;
import se.fk.brunnen.bifrost.error.ProblemType;

/** Checks on request values. Details name the field, never its value (T1S-API-06). */
final class RequestChecks {

    /** T1S-CK-02. */
    private static final Pattern CORRELATION_KEY = Pattern.compile("[A-Za-z0-9._:-]{1,128}");
    /** Visible ASCII, 1 to 255 characters. */
    private static final Pattern IDEMPOTENCY_KEY = Pattern.compile("[\\x21-\\x7E]{1,255}");

    private RequestChecks() {
    }

    static String correlationKey(String value) {
        if (value == null || !CORRELATION_KEY.matcher(value).matches()) {
            throw new ProblemException(ProblemType.INVALID_CORRELATION_KEY,
                    "korrelationsId must be 1 to 128 characters from A-Z, a-z, 0-9, '-', '_', '.' and ':'");
        }
        return value;
    }

    static String idempotencyKey(String value) {
        if (value == null || !IDEMPOTENCY_KEY.matcher(value).matches()) {
            throw new ProblemException(ProblemType.MISSING_IDEMPOTENCY_KEY,
                    "the Idempotency-Key header must hold 1 to 255 visible ASCII characters");
        }
        return value;
    }

    static String required(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new ProblemException(ProblemType.MISSING_METADATA, name + " is required");
        }
        if (value.length() > 255) {
            throw new ProblemException(ProblemType.MISSING_METADATA, name + " is longer than 255 characters");
        }
        return value;
    }

    static String optional(String value, String name) {
        if (value != null && value.length() > 255) {
            throw new ProblemException(ProblemType.MISSING_METADATA, name + " is longer than 255 characters");
        }
        return value;
    }

    static String uuid(String value, String name) {
        required(value, name);
        try {
            UUID.fromString(value);
            return value;
        } catch (IllegalArgumentException e) {
            throw new ProblemException(ProblemType.MISSING_METADATA, name + " must be a UUID");
        }
    }

    static Instant time(String value, String name) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(value).toInstant();
        } catch (DateTimeParseException e) {
            throw new ProblemException(ProblemType.MALFORMED_REQUEST,
                    name + " must be a date and time with offset (ISO 8601)");
        }
    }
}
