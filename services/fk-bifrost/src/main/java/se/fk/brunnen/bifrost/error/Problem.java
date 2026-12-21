package se.fk.brunnen.bifrost.error;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.net.URI;

/** Problem Details body (RFC 9457). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Problem(URI type, String title, int status, String detail, String instance) {

    public static final String MEDIA_TYPE = "application/problem+json";
}
