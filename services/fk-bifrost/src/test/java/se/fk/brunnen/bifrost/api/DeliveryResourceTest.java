package se.fk.brunnen.bifrost.api;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import jakarta.json.JsonObject;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import se.fk.brunnen.bifrost.jsonld.Json;
import se.fk.brunnen.bifrost.jsonld.RdfCanonicalizer;
import se.fk.brunnen.bifrost.store.AccessLogEntry;
import se.fk.brunnen.bifrost.store.DocumentVersion;
import se.fk.brunnen.bifrost.support.Documents;
import se.fk.brunnen.bifrost.support.TestKeys;
import se.fk.brunnen.bifrost.support.TestSigner;
import se.fk.brunnen.bifrost.support.Tokens;

/**
 * The API against a real PostgreSQL started by Dev Services (T1S-TST-02),
 * covering the scenarios in T1S-TST-03 at the HTTP level.
 */
@QuarkusTest
class DeliveryResourceTest {

    private static final String BASE = DeliveryResource.BASE_PATH;
    private static final String PROBLEM = "urn:fk-brunnen:bifrost:problem:";

    @Inject
    RdfCanonicalizer canonicalizer;

    @Inject
    EntityManager entityManager;

    // --- Store and find again by correlation key ------------------------------------

    @Test
    void storesUnderACallerChosenKeyAndFindsItByListing() {
        String key = newKey();
        String entity = Documents.newEntityIri();
        JsonObject document = signA(Documents.version(entity, 1).build());

        ExtractableResponse<Response> stored = store(TestKeys.CLIENT_A, Documents.request(document, key))
                .statusCode(201)
                .contentType(ContentType.JSON)
                .body("versionIri", equalTo(Documents.versionIri(entity, 1)))
                .body("entityIri", equalTo(entity))
                .body("korrelationsId", equalTo(key))
                .body("acceptedAt", notNullValue())
                .extract();
        String id = stored.path("id");
        assertEquals(BASE + "/" + id, java.net.URI.create(stored.header("Location")).getPath());

        list(TestKeys.CLIENT_A, key)
                .statusCode(200)
                .body("korrelationsId", equalTo(key))
                .body("items.id", contains(id))
                .body("items[0].data.id", equalTo(Documents.versionIri(entity, 1)))
                .body("hasMore", equalTo(false));
    }

    @Test
    void addsMoreDocumentsUnderTheSameKeyAndPagesThem() {
        String key = newKey();
        List<String> ids = new java.util.ArrayList<>();
        for (int i = 0; i < 3; i++) {
            JsonObject document = signA(Documents.version(Documents.newEntityIri(), 1).build());
            ids.add(store(TestKeys.CLIENT_A, Documents.request(document, key)).statusCode(201).extract().path("id"));
        }

        // Default page size is 2 in the test profile.
        list(TestKeys.CLIENT_A, key).statusCode(200)
                .body("items.id", contains(ids.get(0), ids.get(1)))
                .body("hasMore", equalTo(true));
        reader(TestKeys.CLIENT_A).queryParam("korrelationsId", key).queryParam("page", 1).get(BASE).then()
                .statusCode(200)
                .body("items.id", contains(ids.get(2)))
                .body("hasMore", equalTo(false));
        reader(TestKeys.CLIENT_A).queryParam("korrelationsId", key).queryParam("size", 5).get(BASE).then()
                .statusCode(200)
                .body("items.id", contains(ids.toArray()));
    }

    @Test
    void listsByAcceptTime() {
        String key = newKey();
        String id = store(TestKeys.CLIENT_A, Documents.request(signA(Documents.version(Documents.newEntityIri(), 1)
                .build()), key)).statusCode(201).extract().path("id");
        String acceptedAt = reader(TestKeys.CLIENT_A).get(BASE + "/" + id).then().extract().path("acceptedAt");

        reader(TestKeys.CLIENT_A).queryParam("korrelationsId", key).queryParam("from", acceptedAt)
                .queryParam("tom", acceptedAt).get(BASE).then()
                .statusCode(200).body("items.id", contains(id));
        reader(TestKeys.CLIENT_A).queryParam("korrelationsId", key).queryParam("from", "2999-01-01T00:00:00Z")
                .get(BASE).then()
                .statusCode(200).body("items", empty());
    }

    @Test
    void listingAnUnusedKeyGivesAnEmptyResult() {
        list(TestKeys.CLIENT_A, newKey()).statusCode(200).body("items", empty()).body("hasMore", equalTo(false));
    }

    @Test
    void listingRequiresAWellFormedKeyAndValidPaging() {
        reader(TestKeys.CLIENT_A).get(BASE).then().statusCode(400)
                .body("type", equalTo(PROBLEM + "invalid-correlation-key"));
        reader(TestKeys.CLIENT_A).queryParam("korrelationsId", "has space").get(BASE).then().statusCode(400)
                .body("type", equalTo(PROBLEM + "invalid-correlation-key"));
        reader(TestKeys.CLIENT_A).queryParam("korrelationsId", newKey()).queryParam("size", 6).get(BASE).then()
                .statusCode(400).body("type", equalTo(PROBLEM + "malformed-request"));
        reader(TestKeys.CLIENT_A).queryParam("korrelationsId", newKey()).queryParam("from", "yesterday")
                .get(BASE).then()
                .statusCode(400).body("type", equalTo(PROBLEM + "malformed-request"));
    }

    // --- Correlation key and metadata checks -----------------------------------------

    @Test
    void refusesAWriteWithoutAKey() {
        JsonObject document = signA(Documents.version(Documents.newEntityIri(), 1).build());
        store(TestKeys.CLIENT_A, Documents.request(document, null))
                .statusCode(400)
                .contentType("application/problem+json")
                .body("type", equalTo(PROBLEM + "invalid-correlation-key"))
                .body("status", equalTo(400));
    }

    @Test
    void refusesAWriteWithAMalformedKey() {
        for (String key : List.of("", "has space", "a/b", "x".repeat(129), "åäö")) {
            JsonObject document = signA(Documents.version(Documents.newEntityIri(), 1).build());
            store(TestKeys.CLIENT_A, Documents.request(document, key))
                    .statusCode(400)
                    .body("type", equalTo(PROBLEM + "invalid-correlation-key"));
        }
    }

    @Test
    void refusesAWriteWithoutRequiredMetadata() {
        JsonObject document = signA(Documents.version(Documents.newEntityIri(), 1).build());
        String body = Documents.request(document, newKey()).toString();

        given().auth().oauth2(Tokens.forClient(TestKeys.CLIENT_A)).contentType(ContentType.JSON)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .header("avsandare", "test").header("breadcrumbId", UUID.randomUUID().toString())
                .body(body).post(BASE).then()
                .statusCode(400).body("type", equalTo(PROBLEM + "missing-metadata"));

        writer(TestKeys.CLIENT_A).body(body).post(BASE).then()
                .statusCode(400).body("type", equalTo(PROBLEM + "missing-idempotency-key"));

        JsonObject noProducent = Json.provider().createObjectBuilder(Documents.request(document, newKey()))
                .add("metadata", Json.provider().createObjectBuilder().add("korrelationsId", newKey())
                        .add("publicerare", "p"))
                .build();
        store(TestKeys.CLIENT_A, noProducent).statusCode(400).body("type", equalTo(PROBLEM + "missing-metadata"));
    }

    @Test
    void refusesMalformedJson() {
        writer(TestKeys.CLIENT_A).header("Idempotency-Key", UUID.randomUUID().toString())
                .body("{\"metadata\": {}, \"metadata\": {}}").post(BASE).then()
                .statusCode(400).body("type", equalTo(PROBLEM + "malformed-request"));
        writer(TestKeys.CLIENT_A).header("Idempotency-Key", UUID.randomUUID().toString())
                .body("not json").post(BASE).then()
                .statusCode(400).body("type", equalTo(PROBLEM + "malformed-request"));
    }

    // --- Fetch --------------------------------------------------------------------------

    @Test
    void fetchesTheDocumentExactlyAsStored() {
        String key = newKey();
        JsonObject document = signA(Documents.version(Documents.newEntityIri(), 1).build());
        String id = store(TestKeys.CLIENT_A, Documents.request(document, key)).statusCode(201).extract().path("id");

        String body = reader(TestKeys.CLIENT_A).get(BASE + "/" + id).then()
                .statusCode(200)
                .body("id", equalTo(id))
                .body("korrelationsId", equalTo(key))
                .body("metadata.producent", equalTo("test-producent"))
                .body("metadata.contextVersion", equalTo(Documents.EXAMPLE_CONTEXT))
                .extract().asString();
        JsonObject data = Json.parseObject(body).orElseThrow().getJsonObject("data");
        assertEquals(Json.canonical(document), Json.canonical(data));
    }

    @Test
    void fetchOfAnUnknownDeliveryGives404() {
        reader(TestKeys.CLIENT_A).get(BASE + "/" + UUID.randomUUID()).then()
                .statusCode(404).body("type", equalTo(PROBLEM + "not-found"));
        reader(TestKeys.CLIENT_A).get(BASE + "/not-a-uuid").then()
                .statusCode(404).body("type", equalTo(PROBLEM + "not-found"));
    }

    @Test
    void fetchRequiresTheConsumer() {
        given().auth().oauth2(Tokens.forClient(TestKeys.CLIENT_A))
                .header("avsandare", "test").header("kortnr", "T0001")
                .header("breadcrumbId", UUID.randomUUID().toString())
                .get(BASE + "/" + UUID.randomUUID()).then()
                .statusCode(400).body("type", equalTo(PROBLEM + "missing-metadata"));
    }

    // --- Owner rule (T1S-SEC-10) ------------------------------------------------------

    @Test
    void refusesAFetchOfAnotherClientsDelivery() {
        JsonObject document = signA(Documents.version(Documents.newEntityIri(), 1).build());
        String id = store(TestKeys.CLIENT_A, Documents.request(document, newKey())).statusCode(201)
                .extract().path("id");

        reader(TestKeys.CLIENT_B).get(BASE + "/" + id).then()
                .statusCode(403).body("type", equalTo(PROBLEM + "forbidden"));
        assertEquals(1, accessLogEntries(id, "read", "refused"));
    }

    @Test
    void twoClientsUsingTheSameKeyDoNotSeeEachOthersDocuments() {
        String key = newKey();
        String idA = store(TestKeys.CLIENT_A, Documents.request(
                signA(Documents.version(Documents.newEntityIri(), 1).build()), key)).statusCode(201)
                .extract().path("id");
        String idB = store(TestKeys.CLIENT_B, Documents.request(
                signB(Documents.version(Documents.newEntityIri(), 1).build()), key)).statusCode(201)
                .extract().path("id");

        list(TestKeys.CLIENT_A, key).statusCode(200).body("items.id", contains(idA));
        list(TestKeys.CLIENT_B, key).statusCode(200).body("items.id", contains(idB));
    }

    // --- Retries and idempotency (DB-T1-65, T1S-WR-02) ---------------------------------

    @Test
    void answersARetriedWriteWithTheStoredResult() {
        JsonObject request = Documents.request(signA(Documents.version(Documents.newEntityIri(), 1).build()), newKey());
        String idempotencyKey = UUID.randomUUID().toString();

        String first = store(TestKeys.CLIENT_A, request, idempotencyKey).statusCode(201).extract().path("id");
        ExtractableResponse<Response> retry = store(TestKeys.CLIENT_A, request, idempotencyKey)
                .statusCode(201).extract();
        assertEquals(first, retry.path("id"));
        assertEquals("true", retry.header("Idempotent-Replayed"));
        assertEquals(1, DocumentVersionCount(request));
    }

    @Test
    void refusesAnIdempotencyKeyReusedWithDifferentContent() {
        String idempotencyKey = UUID.randomUUID().toString();
        store(TestKeys.CLIENT_A, Documents.request(signA(Documents.version(Documents.newEntityIri(), 1).build()),
                newKey()), idempotencyKey).statusCode(201);
        store(TestKeys.CLIENT_A, Documents.request(signA(Documents.version(Documents.newEntityIri(), 1).build()),
                newKey()), idempotencyKey)
                .statusCode(409).body("type", equalTo(PROBLEM + "idempotency-key-reused"));
    }

    @Test
    void treatsTheSameVersionWithTheSameContentAsARetry() {
        JsonObject request = Documents.request(signA(Documents.version(Documents.newEntityIri(), 1).build()), newKey());
        String first = store(TestKeys.CLIENT_A, request).statusCode(201).extract().path("id");
        String second = store(TestKeys.CLIENT_A, request).statusCode(201).extract().path("id");
        assertEquals(first, second);
    }

    @Test
    void refusesTheSameVersionWithDifferentContent() {
        String entity = Documents.newEntityIri();
        store(TestKeys.CLIENT_A, Documents.request(signA(Documents.version(entity, 1).build()), newKey()))
                .statusCode(201);
        store(TestKeys.CLIENT_A, Documents.request(signA(Documents.version(entity, 1).add("status", "other")
                .build()), newKey()))
                .statusCode(409).body("type", equalTo(PROBLEM + "version-exists"));
    }

    // --- Version chain (IF-IL-04) -----------------------------------------------------

    @Test
    void storesARevisionOfTheCurrentVersion() {
        String entity = Documents.newEntityIri();
        String key = newKey();
        store(TestKeys.CLIENT_A, Documents.request(signA(Documents.version(entity, 1).build()), key)).statusCode(201);
        store(TestKeys.CLIENT_A, Documents.request(signA(Documents.revision(entity, 2,
                Documents.versionIri(entity, 1)).build()), key)).statusCode(201);
        store(TestKeys.CLIENT_A, Documents.request(signA(Documents.revision(entity, 3,
                Documents.versionIri(entity, 2)).build()), key)).statusCode(201);
        list(TestKeys.CLIENT_A, key).statusCode(200).body("hasMore", equalTo(true));
    }

    @Test
    void refusesARevisionOfAVersionThatIsNoLongerCurrent() {
        String entity = Documents.newEntityIri();
        String first = Documents.versionIri(entity, 1);
        store(TestKeys.CLIENT_A, Documents.request(signA(Documents.version(entity, 1).build()), newKey()))
                .statusCode(201);
        store(TestKeys.CLIENT_A, Documents.request(signA(Documents.revision(entity, 2, first).build()), newKey()))
                .statusCode(201);

        store(TestKeys.CLIENT_A, Documents.request(signA(Documents.revision(entity, 3, first).build()), newKey()))
                .statusCode(409)
                .body("type", equalTo(PROBLEM + "version-conflict"));
    }

    @Test
    void refusesASecondFirstVersion() {
        String entity = Documents.newEntityIri();
        store(TestKeys.CLIENT_A, Documents.request(signA(Documents.version(entity, 1).build()), newKey()))
                .statusCode(201);
        store(TestKeys.CLIENT_A, Documents.request(signA(Documents.version(entity, 2).build()), newKey()))
                .statusCode(409).body("type", equalTo(PROBLEM + "version-conflict"));
    }

    @Test
    void refusesARevisionOfAnUnknownEntity() {
        String entity = Documents.newEntityIri();
        store(TestKeys.CLIENT_A, Documents.request(signA(Documents.revision(entity, 2,
                Documents.versionIri(entity, 1)).build()), newKey()))
                .statusCode(409).body("type", equalTo(PROBLEM + "version-conflict"));
    }

    // --- Rejected documents (T1S-WR-01) -----------------------------------------------

    @Test
    void refusesADocumentSignedByAnotherClientAndStoresNothing() {
        String key = newKey();
        JsonObject signedByB = signB(Documents.version(Documents.newEntityIri(), 1).build());
        store(TestKeys.CLIENT_A, Documents.request(signedByB, key))
                .statusCode(422).body("type", equalTo(PROBLEM + "proof-invalid"));
        list(TestKeys.CLIENT_A, key).statusCode(200).body("items", empty());
    }

    @Test
    void refusesAnUnsignedDocument() {
        store(TestKeys.CLIENT_A, Documents.request(Documents.version(Documents.newEntityIri(), 1).build(), newKey()))
                .statusCode(422).body("type", equalTo(PROBLEM + "proof-missing"));
    }

    @Test
    void refusesADocumentWithoutProvenance() {
        JsonObject document = signA(Documents.version(Documents.newEntityIri(), 1).remove("isVersionOf").build());
        store(TestKeys.CLIENT_A, Documents.request(document, newKey()))
                .statusCode(422).body("type", equalTo(PROBLEM + "missing-provenance"));
    }

    @Test
    void refusesARecordTimeOutsideTolerance() {
        JsonObject document = signA(Documents.version(Documents.newEntityIri(), 1)
                .add("generatedAtTime", "2020-01-01T00:00:00.000Z").build());
        store(TestKeys.CLIENT_A, Documents.request(document, newKey()))
                .statusCode(422).body("type", equalTo(PROBLEM + "record-time-out-of-tolerance"));
    }

    @Test
    void refusesAnUnsupportedSchemaVersion() {
        // The schema version is checked before the proof, so no proof is needed.
        JsonObject document = Documents.version(Documents.newEntityIri(), 1)
                .add("@context", Json.provider().createArrayBuilder()
                        .add(Documents.DATA_INTEGRITY_CONTEXT).add("https://example.com/fk-brunnen/contexts/example/v2"))
                .build();
        store(TestKeys.CLIENT_A, Documents.request(document, newKey()))
                .statusCode(422).body("type", equalTo(PROBLEM + "unsupported-schema-version"));
    }

    // --- Authentication (T1S-SEC-01) --------------------------------------------------

    @Test
    void refusesCallsWithoutAValidToken() {
        given().get(BASE + "/" + UUID.randomUUID()).then()
                .statusCode(401).body("type", equalTo(PROBLEM + "unauthorized"));
        given().auth().oauth2("not-a-token").get(BASE + "/" + UUID.randomUUID()).then()
                .statusCode(401);
        given().auth().oauth2(Tokens.withAudience(TestKeys.CLIENT_A, "another-service"))
                .get(BASE + "/" + UUID.randomUUID()).then()
                .statusCode(401);
    }

    // --- Storage rules ------------------------------------------------------------------

    @Test
    void storedDocumentsCannotBeChanged() {
        String id = store(TestKeys.CLIENT_A, Documents.request(signA(Documents.version(Documents.newEntityIri(), 1)
                .build()), newKey())).statusCode(201).extract().path("id");
        assertThrows(Exception.class, () -> QuarkusTransaction.requiringNew().run(() ->
                entityManager.createNativeQuery("UPDATE document_version SET producent = 'x' WHERE delivery_id = ?1")
                        .setParameter(1, UUID.fromString(id)).executeUpdate()));
        assertThrows(Exception.class, () -> QuarkusTransaction.requiringNew().run(() ->
                entityManager.createNativeQuery("DELETE FROM access_log").executeUpdate()));
    }

    @Test
    void logsAccess() {
        String id = store(TestKeys.CLIENT_A, Documents.request(signA(Documents.version(Documents.newEntityIri(), 1)
                .build()), newKey())).statusCode(201).extract().path("id");
        reader(TestKeys.CLIENT_A).get(BASE + "/" + id).then().statusCode(200);
        assertEquals(1, accessLogEntries(id, "write", "allowed"));
        assertEquals(1, accessLogEntries(id, "read", "allowed"));
    }

    @Test
    void publishesHealthMetricsAndOpenApi() {
        given().get("/q/health/ready").then().statusCode(200);
        given().get("/q/health/live").then().statusCode(200);
        given().get("/q/metrics").then().statusCode(200);
        given().queryParam("format", "json").get("/q/openapi").then().statusCode(200)
                .body("paths", notNullValue());
    }

    // --- Helpers -----------------------------------------------------------------------

    private JsonObject signA(JsonObject unsigned) {
        return new TestSigner(canonicalizer).sign(unsigned, TestKeys.clientA(), TestKeys.CLIENT_A_METHOD,
                Documents.now());
    }

    private JsonObject signB(JsonObject unsigned) {
        return new TestSigner(canonicalizer).sign(unsigned, TestKeys.clientB(), TestKeys.CLIENT_B_METHOD,
                Documents.now());
    }

    private static String newKey() {
        return "test:" + UUID.randomUUID();
    }

    private static RequestSpecification writer(String clientId) {
        return given().auth().oauth2(Tokens.forClient(clientId))
                .contentType(ContentType.JSON)
                .header("avsandare", "test-avsandare")
                .header("kortnr", "T0001")
                .header("breadcrumbId", UUID.randomUUID().toString());
    }

    private static RequestSpecification reader(String clientId) {
        return given().auth().oauth2(Tokens.forClient(clientId))
                .header("avsandare", "test-avsandare")
                .header("kortnr", "T0001")
                .header("breadcrumbId", UUID.randomUUID().toString())
                .header("konsument", "test-konsument");
    }

    private static io.restassured.response.ValidatableResponse store(String clientId, JsonObject request) {
        return store(clientId, request, UUID.randomUUID().toString());
    }

    private static io.restassured.response.ValidatableResponse store(String clientId, JsonObject request,
            String idempotencyKey) {
        return writer(clientId).header("Idempotency-Key", idempotencyKey).body(request.toString()).post(BASE).then();
    }

    private static io.restassured.response.ValidatableResponse list(String clientId, String key) {
        return reader(clientId).queryParam("korrelationsId", key).get(BASE).then();
    }

    private static long DocumentVersionCount(JsonObject request) {
        String versionIri = request.getJsonObject("data").getString("id");
        return QuarkusTransaction.requiringNew().call(() -> DocumentVersion.count("versionIri", versionIri));
    }

    private static long accessLogEntries(String deliveryId, String action, String outcome) {
        return QuarkusTransaction.requiringNew().call(() -> ((Number) AccessLogEntry.getEntityManager()
                .createNativeQuery("SELECT count(*) FROM access_log WHERE ?1 = ANY(delivery_ids)"
                        + " AND action = ?2 AND outcome = ?3")
                .setParameter(1, UUID.fromString(deliveryId))
                .setParameter(2, action)
                .setParameter(3, outcome)
                .getSingleResult()).longValue());
    }
}
