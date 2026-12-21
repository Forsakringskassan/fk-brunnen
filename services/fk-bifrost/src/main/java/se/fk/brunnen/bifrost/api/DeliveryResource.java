package se.fk.brunnen.bifrost.api;

import io.quarkus.security.Authenticated;
import jakarta.json.JsonObject;
import jakarta.json.JsonValue;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.core.Context;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement;
import se.fk.brunnen.bifrost.access.AccessDecision;
import se.fk.brunnen.bifrost.access.AccessInput;
import se.fk.brunnen.bifrost.access.AccessPolicy;
import se.fk.brunnen.bifrost.api.DeliveryDtos.Delivery;
import se.fk.brunnen.bifrost.api.DeliveryDtos.DeliveryPage;
import se.fk.brunnen.bifrost.api.DeliveryDtos.StoreResponse;
import se.fk.brunnen.bifrost.config.BifrostConfig;
import se.fk.brunnen.bifrost.error.Problem;
import se.fk.brunnen.bifrost.error.ProblemException;
import se.fk.brunnen.bifrost.error.ProblemType;
import se.fk.brunnen.bifrost.jsonld.Json;
import se.fk.brunnen.bifrost.read.ReadService;
import se.fk.brunnen.bifrost.security.Caller;
import se.fk.brunnen.bifrost.security.CallerResolver;
import se.fk.brunnen.bifrost.write.StoredDelivery;
import se.fk.brunnen.bifrost.write.WriteCommand;
import se.fk.brunnen.bifrost.write.WriteMetadata;
import se.fk.brunnen.bifrost.write.WriteService;

/**
 * The fk-bifrost API (module spec section 4). Mirrors the three Mimer API V2
 * operations the upstream client uses. The base path is provisional (Q1).
 */
@Path(DeliveryResource.BASE_PATH)
@Authenticated
@SecurityRequirement(name = "oidc")
@Produces(MediaType.APPLICATION_JSON)
public class DeliveryResource {

    public static final String BASE_PATH = "/api/v2/dataleveranser";

    private final CallerResolver callers;
    private final WriteService writes;
    private final ReadService reads;
    private final AccessPolicy policy;
    private final BifrostConfig config;

    public DeliveryResource(CallerResolver callers, WriteService writes, ReadService reads,
            AccessPolicy policy, BifrostConfig config) {
        this.callers = callers;
        this.writes = writes;
        this.reads = reads;
        this.policy = policy;
        this.config = config;
    }

    @POST
    @Consumes({MediaType.APPLICATION_JSON, "application/ld+json"})
    @Operation(summary = "Store a delivery: one signed JSON-LD document version")
    @RequestBody(content = @Content(schema = @Schema(
            implementation = StoreRequestSchema.class)))
    @APIResponse(responseCode = "201", description = "Stored, or a retry of an earlier write",
            content = @Content(schema = @Schema(implementation = StoreResponse.class)))
    @APIResponse(responseCode = "400", description = "Malformed request or metadata",
            content = @Content(mediaType = Problem.MEDIA_TYPE, schema = @Schema(implementation = Problem.class)))
    @APIResponse(responseCode = "409", description = "Version conflict or reused idempotency key",
            content = @Content(mediaType = Problem.MEDIA_TYPE, schema = @Schema(implementation = Problem.class)))
    @APIResponse(responseCode = "422", description = "Invalid document or proof",
            content = @Content(mediaType = Problem.MEDIA_TYPE, schema = @Schema(implementation = Problem.class)))
    public Response store(
            @HeaderParam("avsandare") String avsandare,
            @HeaderParam("kortnr") String kortnr,
            @HeaderParam("breadcrumbId") String breadcrumbId,
            @HeaderParam("Idempotency-Key") String idempotencyKey,
            String body,
            @Context UriInfo uri) {
        Caller caller = callers.caller();
        AccessInput.Purpose purpose = new AccessInput.Purpose(avsandare, kortnr, breadcrumbId, null);
        WriteCommand command;
        try {
            purpose = purpose(avsandare, kortnr, breadcrumbId, null);
            command = command(caller, purpose, idempotencyKey, body);
            AccessDecision decision = policy.decide(new AccessInput(
                    new AccessInput.Subject(caller.clientId(), caller.claims()),
                    AccessInput.Action.WRITE,
                    new AccessInput.Resource(AccessInput.Resource.DOCUMENT_VERSION, null, null,
                            command.metadata().korrelationsId()),
                    purpose));
            if (!decision.allowed()) {
                throw new ProblemException(ProblemType.FORBIDDEN, null);
            }
        } catch (ProblemException e) {
            writes.refused(caller.clientId(), purpose, e.type());
            throw e;
        }

        StoredDelivery stored = writes.store(command);
        Response.ResponseBuilder response = Response
                .created(uri.getBaseUriBuilder().path(BASE_PATH).path(stored.deliveryId().toString()).build())
                .entity(StoreResponse.of(stored));
        if (stored.replayed()) {
            response.header("Idempotent-Replayed", "true");
        }
        return response.build();
    }

    @GET
    @Path("{id}")
    @Operation(summary = "Fetch a delivery, with the document exactly as stored")
    @APIResponse(responseCode = "200", content = @Content(schema = @Schema(implementation = Delivery.class)))
    @APIResponse(responseCode = "403", description = "The delivery is owned by another client",
            content = @Content(mediaType = Problem.MEDIA_TYPE, schema = @Schema(implementation = Problem.class)))
    @APIResponse(responseCode = "404", description = "No such delivery",
            content = @Content(mediaType = Problem.MEDIA_TYPE, schema = @Schema(implementation = Problem.class)))
    public Delivery fetch(
            @PathParam("id") String id,
            @HeaderParam("avsandare") String avsandare,
            @HeaderParam("kortnr") String kortnr,
            @HeaderParam("breadcrumbId") String breadcrumbId,
            @HeaderParam("konsument") String konsument) {
        Caller caller = callers.caller();
        AccessInput.Purpose purpose = purpose(avsandare, kortnr, breadcrumbId, konsument);
        RequestChecks.required(konsument, "konsument");
        UUID deliveryId;
        try {
            deliveryId = UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new ProblemException(ProblemType.NOT_FOUND, null);
        }
        return Delivery.of(reads.fetch(caller, purpose, deliveryId));
    }

    @GET
    @Operation(summary = "List the caller's deliveries under a correlation key, ordered by accept time")
    @APIResponse(responseCode = "200", content = @Content(schema = @Schema(implementation = DeliveryPage.class)))
    @APIResponse(responseCode = "400", description = "Missing or malformed correlation key or paging",
            content = @Content(mediaType = Problem.MEDIA_TYPE, schema = @Schema(implementation = Problem.class)))
    public DeliveryPage list(
            @QueryParam("korrelationsId") String korrelationsId,
            @QueryParam("from") String from,
            @QueryParam("tom") String tom,
            @QueryParam("page") @DefaultValue("0") int page,
            @QueryParam("size") Integer size,
            @HeaderParam("avsandare") String avsandare,
            @HeaderParam("kortnr") String kortnr,
            @HeaderParam("breadcrumbId") String breadcrumbId,
            @HeaderParam("konsument") String konsument) {
        Caller caller = callers.caller();
        AccessInput.Purpose purpose = purpose(avsandare, kortnr, breadcrumbId, konsument);
        RequestChecks.required(konsument, "konsument");
        String key = RequestChecks.correlationKey(korrelationsId);
        Instant fromTime = RequestChecks.time(from, "from");
        Instant tomTime = RequestChecks.time(tom, "tom");
        int pageSize = size == null ? config.list().defaultPageSize() : size;
        if (page < 0) {
            throw new ProblemException(ProblemType.MALFORMED_REQUEST, "page must be 0 or more");
        }
        if (pageSize < 1 || pageSize > config.list().maxPageSize()) {
            throw new ProblemException(ProblemType.MALFORMED_REQUEST,
                    "size must be between 1 and " + config.list().maxPageSize());
        }
        if ((long) page * pageSize > Integer.MAX_VALUE - pageSize - 1) {
            throw new ProblemException(ProblemType.MALFORMED_REQUEST, "page is too large");
        }
        ReadService.Page result = reads.list(caller, purpose, key, fromTime, tomTime, page, pageSize);
        return new DeliveryPage(key, page, pageSize, result.hasMore(),
                result.items().stream().map(Delivery::of).toList());
    }

    private static AccessInput.Purpose purpose(String avsandare, String kortnr, String breadcrumbId,
            String konsument) {
        return new AccessInput.Purpose(
                RequestChecks.required(avsandare, "avsandare"),
                RequestChecks.required(kortnr, "kortnr"),
                RequestChecks.uuid(breadcrumbId, "breadcrumbId"),
                RequestChecks.optional(konsument, "konsument"));
    }

    private WriteCommand command(Caller caller, AccessInput.Purpose purpose, String idempotencyKey, String body) {
        String key = RequestChecks.idempotencyKey(idempotencyKey);
        if (body == null || body.isEmpty()) {
            throw new ProblemException(ProblemType.MALFORMED_REQUEST, "the request has no body");
        }
        if (body.getBytes(StandardCharsets.UTF_8).length > config.write().maxDocumentBytes()) {
            throw new ProblemException(ProblemType.PAYLOAD_TOO_LARGE,
                    "the request is larger than " + config.write().maxDocumentBytes() + " bytes");
        }
        JsonObject request = Json.parseObject(body).orElseThrow(() -> new ProblemException(
                ProblemType.MALFORMED_REQUEST, "the body must be a JSON object without duplicate member names"));
        JsonObject metadata = object(request, "metadata", ProblemType.MISSING_METADATA);
        JsonObject data = object(request, "data", ProblemType.MALFORMED_REQUEST);

        WriteMetadata writeMetadata = new WriteMetadata(
                RequestChecks.required(text(metadata, "producent"), "producent"),
                RequestChecks.required(text(metadata, "publicerare"), "publicerare"),
                RequestChecks.correlationKey(text(metadata, "korrelationsId")),
                RequestChecks.optional(text(metadata, "mimerklientVersion"), "mimerklientVersion"),
                RequestChecks.optional(text(metadata, "mimerDatamodelsVersion"), "mimerDatamodelsVersion"));
        byte[] requestHash = Json.sha256(Json.canonical(request));
        return new WriteCommand(caller, purpose, writeMetadata, data, key, requestHash);
    }

    private static JsonObject object(JsonObject request, String name, ProblemType missing) {
        JsonValue value = request.get(name);
        if (value == null || value.getValueType() != JsonValue.ValueType.OBJECT) {
            throw new ProblemException(missing, name + " must be a JSON object");
        }
        return value.asJsonObject();
    }

    /** A string member; a member of another type counts as missing. */
    private static String text(JsonObject object, String name) {
        JsonValue value = object.get(name);
        if (value != null && value.getValueType() != JsonValue.ValueType.STRING
                && value.getValueType() != JsonValue.ValueType.NULL) {
            throw new ProblemException(
                    "korrelationsId".equals(name) ? ProblemType.INVALID_CORRELATION_KEY : ProblemType.MISSING_METADATA,
                    name + " must be a string");
        }
        return Json.string(object, name).orElse(null);
    }

    /** OpenAPI description of the write request body. */
    @Schema(name = "StoreRequest")
    public record StoreRequestSchema(MetadataSchema metadata,
            @Schema(type = org.eclipse.microprofile.openapi.annotations.enums.SchemaType.OBJECT,
                    description = "One JSON-LD document version with its Data Integrity proofs") Object data) {
    }

    @Schema(name = "StoreMetadata")
    public record MetadataSchema(
            @Schema(required = true) String producent,
            @Schema(required = true) String publicerare,
            @Schema(required = true, pattern = "^[A-Za-z0-9._:-]{1,128}$") String korrelationsId,
            String mimerklientVersion,
            String mimerDatamodelsVersion,
            @Schema(description = "Ignored in R1") String s3Prefix) {
    }
}
