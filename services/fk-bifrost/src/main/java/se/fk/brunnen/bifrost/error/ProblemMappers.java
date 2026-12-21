package se.fk.brunnen.bifrost.error;

import io.quarkus.security.AuthenticationFailedException;
import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import jakarta.ws.rs.NotAllowedException;
import jakarta.ws.rs.NotSupportedException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

/** Turns every error into Problem Details (T1S-API-05). */
public class ProblemMappers {

    private static final Logger LOG = Logger.getLogger(ProblemMappers.class);

    @ServerExceptionMapper
    public Response problem(ProblemException e, UriInfo uri) {
        return response(e.type(), e.detail(), uri);
    }

    @ServerExceptionMapper({UnauthorizedException.class, AuthenticationFailedException.class})
    public Response unauthorized(RuntimeException e, UriInfo uri) {
        return Response.fromResponse(response(ProblemType.UNAUTHORIZED, null, uri))
                .header("WWW-Authenticate", "Bearer")
                .build();
    }

    @ServerExceptionMapper
    public Response forbidden(ForbiddenException e, UriInfo uri) {
        return response(ProblemType.FORBIDDEN, null, uri);
    }

    @ServerExceptionMapper
    public Response webApplication(WebApplicationException e, UriInfo uri) {
        int status = e.getResponse().getStatus();
        if (status == 404) {
            return response(ProblemType.NOT_FOUND, null, uri);
        }
        if (e instanceof NotAllowedException || e instanceof NotSupportedException || status < 500) {
            return generic(status, e.getResponse().getStatusInfo().getReasonPhrase(), uri);
        }
        LOG.errorf("Request failed with status %d", status);
        return response(ProblemType.INTERNAL_ERROR, null, uri);
    }

    @ServerExceptionMapper(priority = jakarta.ws.rs.Priorities.USER + 1000)
    public Response unexpected(Throwable e, UriInfo uri) {
        // Log the exception type only: messages from parsers and the database
        // can echo document content (T1S-API-06).
        LOG.errorf("Unexpected error: %s", e.getClass().getName());
        LOG.debug("Unexpected error", e);
        return response(ProblemType.INTERNAL_ERROR, null, uri);
    }

    static Response response(ProblemType type, String detail, UriInfo uri) {
        Problem body = new Problem(type.uri(), type.title(), type.status(), detail, instance(uri));
        return Response.status(type.status()).type(Problem.MEDIA_TYPE).entity(body).build();
    }

    private static Response generic(int status, String title, UriInfo uri) {
        Problem body = new Problem(java.net.URI.create("about:blank"), title, status, null, instance(uri));
        return Response.status(status).type(Problem.MEDIA_TYPE).entity(body).build();
    }

    private static String instance(UriInfo uri) {
        return uri == null ? null : uri.getPath();
    }
}
