# fk-bifrost

fk-bifrost stores signed JSON-LD document versions in PostgreSQL. It
is the service that mimerklient talks to. This is release R1, as described in
[docs/modules/fk-bifrost.md](../../docs/modules/fk-bifrost.md).

> R1 uses a hard-coded owner rule instead of OPA (T1S-SEC-10). It MUST NOT be
> used with production personal data (T1S-SEC-12), and MUST NOT go to
> production before OPA replaces the rule (T1S-SEC-13).

## Build and run

You need JDK 25 and Docker or Podman. Dev Services start PostgreSQL in dev
mode and in tests (T1S-TST-02), and Keycloak in dev mode.

```sh
./mvnw test          # unit and integration tests
./mvnw quarkus:dev   # dev mode, http://localhost:8080
./mvnw package       # builds target/quarkus-app
docker build -f src/main/docker/Dockerfile.jvm -t fk-brunnen/fk-bifrost .
```

| Path | What |
|------|------|
| `/api/v2/dataleveranser` | The API (section 4 of the module spec) |
| `/q/openapi` | OpenAPI description (T1S-API-07) |
| `/q/health/live`, `/q/health/ready` | Probes. Readiness fails when the database is down (T1S-OPS-04) |
| `/q/metrics` | Prometheus metrics (T1S-OPS-05) |

## API

All calls need an OIDC access token. The caller is the token's client ID,
taken from the claims in `bifrost.security.client-id-claims`.

**Store** `POST /api/v2/dataleveranser`

Headers: `Authorization`, `Idempotency-Key`, `avsandare`, `kortnr`,
`breadcrumbId` (a UUID).

```json
{
  "metadata": {
    "producent": "...",
    "publicerare": "...",
    "korrelationsId": "process-4711",
    "mimerklientVersion": "...",
    "mimerDatamodelsVersion": "..."
  },
  "data": { "@context": ["..."], "id": "...", "proof": { "...": "..." } }
}
```

Answers `201` with `id`, `versionIri`, `entityIri`, `korrelationsId` and
`acceptedAt`. A retry with the same idempotency key, or the same version
again with the same content, gets the stored result and the header
`Idempotent-Replayed: true`.

**Fetch** `GET /api/v2/dataleveranser/{id}`, with the headers above, without
`Idempotency-Key` and with `konsument`. Returns the delivery and the document
exactly as stored in `data`.

**List** `GET /api/v2/dataleveranser?korrelationsId=…&from=…&tom=…&page=…&size=…`,
with the same headers as a fetch. Returns the caller's deliveries under the key,
ordered by accept time. `from` and `tom` are ISO 8601 times with an offset,
and both are inclusive. `page` starts at 0. `size` is at most
`bifrost.list.max-page-size`.

Errors are Problem Details (RFC 9457). Each `type` is
`urn:fk-brunnen:bifrost:problem:<name>`; the names are listed in
[ProblemType.java](src/main/java/se/fk/brunnen/bifrost/error/ProblemType.java).

## Documents

A document is accepted when all of these hold:

- `@context` lists context IRIs only. Each must be pinned
  (`bifrost.contexts`), and exactly one must be an accepted schema context
  (`bifrost.write.accepted-schema-contexts`). That IRI is stored as the context
  version.
- It expands, using only the pinned contexts, to a single node. That node
  has an absolute `@id` (the version IRI), one `dcterms:isVersionOf`, one
  `prov:generatedAtTime` (an `xsd:dateTime` in UTC with milliseconds, within
  `bifrost.write.record-time-tolerance` of the service clock), and at least one
  `prov:wasGeneratedBy` and one `prov:wasAttributedTo`.
- Every proof is an `eddsa-rdfc-2022` `DataIntegrityProof` with
  `proofPurpose` `assertionMethod`, made with a trusted verification method
  (`bifrost.verification-methods`). At least one proof is made by the caller.
  Proof chains (`previousProof`) are supported.
- A first version has no `prov:wasRevisionOf`. A later version must revise
  the entity's current version.

The verifier is checked against the W3C eddsa-rdfc-2022 test vectors
([W3cTestVectorTest](src/test/java/se/fk/brunnen/bifrost/proof/W3cTestVectorTest.java)).

## Configuration

| Property | Default | Meaning |
|----------|---------|---------|
| `bifrost.contexts[n].iri`, `.resource` | Data Integrity v2 | Pinned JSON-LD contexts, as class path resources |
| `bifrost.write.accepted-schema-contexts` | none, required | Context IRIs that writes are accepted in |
| `bifrost.write.record-time-tolerance` | `PT5M` | Allowed difference between record time and the service clock |
| `bifrost.write.max-document-bytes` | `1048576` | Largest request body |
| `bifrost.list.default-page-size`, `max-page-size` | `20`, `100` | Paging |
| `bifrost.idempotency.lifetime`, `cleanup-every` | `P7D`, `1h` | How long idempotency records are kept |
| `bifrost.verification-methods[n].id`, `.client-id`, `.public-key-multibase` | none | Trusted Ed25519 verification methods and their owners |
| `bifrost.security.client-id-claims` | `client_id,azp` | Token claims that hold the client ID |

In production these come from the environment, set from Kubernetes Secrets
(T1S-OPS-03): `BIFROST_DB_URL`, `BIFROST_DB_USERNAME`, `BIFROST_DB_PASSWORD`,
`BIFROST_OIDC_AUTH_SERVER_URL`, `BIFROST_OIDC_CLIENT_ID` and `BIFROST_OIDC_AUDIENCE`.
Use `sslmode=verify-full` in the database URL, and serve the API over TLS
(DB-GEN-04).

The `example-v1` context and the test keys in `application.properties` are
for development and tests only.

## Not done yet, or differs from the spec

- **Base path, header names and response fields** are provisional until the
  Mimer API description has been checked (Q1).
- **Helm chart** (T1S-OPS-02) is not written yet. There is a container image
  (T1S-OPS-01).
- **End-to-end tests with the mimerklient fork** (T1S-TST-03) need the fork.
  The same scenarios are covered at the HTTP level in
  [DeliveryResourceTest](src/test/java/se/fk/brunnen/bifrost/api/DeliveryResourceTest.java).
- **Append-only tables.** Triggers reject `UPDATE`, `DELETE` and `TRUNCATE` on
  `document_version` and `access_log`, even for the table owner. A deployment
  SHOULD also run the service as a database user without those rights
  (T1S-WR-03), and keep migrations on a separate user.
- **Access log** has no tamper protection or retention yet (T1S-DM-01).
- **Not-found reads** are logged with the outcome `refused`.
- `s3Prefix` is accepted and ignored (Q2).
