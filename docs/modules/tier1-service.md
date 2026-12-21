# Module: Tier 1 service

Status: Draft
Last updated: 2026-12-21

The key words MUST, SHOULD and MAY are used as in RFC 2119.

## 1. Overview

The tier 1 service is the first application in fk-brunnen. It is the service
that mimerklient talks to (database.md section 3.7, interfaces.md section 3).
It sits in front of the tier 1 PostgreSQL database and is the only component
that may connect to it (DB-T1-60).

The first release (R1) lets applications:

1. **Store** a JSON-LD document version through mimerklient.
2. **Fetch** documents again using a **correlation key** that the application
   chose and sent with them.

```
 [Application] --mimerklient (sign, REST over TLS)--> [Tier 1 service] --JDBC/TLS--> [PostgreSQL]
                                                          |
                                                    [OIDC provider]
```

Authorisation with OPA (interfaces.md section 8.2) is **not part of R1**. It
needs a profile directory that says which applications and people may do
what, and that directory does not exist yet. Section 7 describes the interim
rule R1 uses instead and what it means for how R1 may be used.

### 1.1 Scope of R1

| Area | In R1 | Later |
|------|-------|-------|
| Store a document version | Yes | |
| Fetch by delivery ID and by correlation key | Yes | |
| JSON-LD validation (DB-LD-06) and temporal provenance checks (DB-TP-01) | Yes | |
| Proof verification (DB-T1-40) | Yes, with test keys | Production keys and HSM (DB-T1-46) |
| Conflict check on the current version (IF-IL-04) | Yes | |
| Idempotent writes (DB-T1-65) | Yes | |
| Authentication (OIDC, IF-SEC-01) | Yes | |
| Authorisation (OPA, IF-SEC-10) | No, interim owner rule (section 7) | Needs profile directory |
| Access log for personal data (DB-DP-31) | Basic table | Tamper protection, retention |
| Reads by entity IRI, version IRI, history (DB-T1-67) | No | R2 |
| Outbox and sync to tier 2 (DB-T1-11) | No | |
| Rehydration from tier 2 (section 3.8 of database.md) | No | |
| Satellite deployment (DB-T1-12) | No | |

## 2. Tech stack

The service follows tech-stack.md.

- **T1S-TS-01** The service MUST be written in Java, using the LTS release in
  TS-BE-01 (currently Java 25).
- **T1S-TS-02** The service MUST be built on Quarkus, using a supported
  release stream that runs on that Java release (TS-BE-04).
- **T1S-TS-03** The service MUST be built with Maven and include the Maven
  Wrapper (TS-BE-05, TS-BE-06).
- **T1S-TS-04** The database MUST be PostgreSQL, using a major version that is
  supported by the PostgreSQL project and by the Postgres operator chosen
  under DB-T1-04. Documents are stored in `jsonb` (DB-T1-24).

Proposed Quarkus extensions and libraries:

| Need | Extension / library |
|------|---------------------|
| REST API | `quarkus-rest`, `quarkus-rest-jackson` |
| Database access | `quarkus-jdbc-postgresql`, `quarkus-hibernate-orm-panache` (`jsonb` mapped with `@JdbcTypeCode(SqlTypes.JSON)`) |
| Schema migrations (DB-T1-22) | `quarkus-flyway` |
| Authentication | `quarkus-oidc` |
| Health and metrics (DB-GEN-06) | `quarkus-smallrye-health`, `quarkus-micrometer-registry-prometheus` |
| Tracing (DB-T1-69) | `quarkus-opentelemetry` |
| API description | `quarkus-smallrye-openapi` |
| JSON-LD processing (DB-T1-26) | Titanium JSON-LD (`com.apicatalog`), to be confirmed |
| RDFC-1.0 and proof verification (DB-T1-42) | Titanium RDFC and a Data Integrity library, to be evaluated (Q3) |

- **T1S-TS-05** Quarkus Dev Services SHOULD start PostgreSQL in local
  development and tests, so a developer needs only Docker or Podman to run
  the service.

## 3. Correlation keys

The upstream Mimer API already has a correlation ID (`korrelationsId`): a
field the producer sets when it stores a delivery, which consumers can later
filter on. fk-brunnen keeps this model: the **application that uses
mimerklient chooses the value** and sends it with each write. Because the
application knows the key before it writes, it can find its JSON-LD documents
again afterwards without having to keep the delivery IDs the service returns.

A correlation key groups the documents that belong together for one caller,
for example everything one process instance writes. An application can use
many correlation keys.

- **T1S-CK-01** A correlation key MUST be chosen by the caller (the
  application using mimerklient) and sent in `korrelationsId` on every write.
  A write without a correlation key MUST be rejected with `400`.
- **T1S-CK-02** A correlation key MUST be a string of 1 to 128 characters from
  `A-Z`, `a-z`, `0-9`, `-`, `_`, `.` and `:`. Other values MUST be rejected
  with `400`. Callers SHOULD use a UUID or another value that is unique within
  the application, for example the ID of the process instance.
- **T1S-CK-03** Correlation keys MUST be scoped to the OIDC client that wrote
  under them (the **owner**). The same key used by two clients names two
  separate groups; a caller never sees documents another client stored under
  the same key. The owner MUST be stored with each document (section 6).
- **T1S-CK-04** The service MUST NOT require a key to be registered before it
  is used. The first write under a key creates the group; later writes under
  the same key add to it.
- **T1S-CK-05** The service MUST return the correlation key in the write
  response and when a delivery is fetched (T1S-API-02, T1S-API-03).
- **T1S-CK-06** A correlation key MUST NOT contain or be derived from personal
  data (LG-SHR-02), for example a personal identity number or a name. This is
  the caller's responsibility; mimerklient SHOULD document it. A correlation
  key is not an IRI and MUST NOT appear in stored JSON-LD documents; it is
  metadata kept next to them.
- **T1S-CK-07** A correlation key is not a secret and MUST NOT be used as
  proof of access. Whether a caller may read data is decided by the caller's
  identity (section 7), not by knowing the key.

## 4. API

The API is a REST API over TLS. It mirrors the three Mimer API V2 operations
that the upstream client uses, so that mimerklient needs as few changes as
possible (DB-T1-61). `{base}` is the base URI configured in mimerklient.

| Operation | Upstream client method | Request |
|-----------|-----------------------|---------|
| Store a delivery | `sparaUnderlag`, `sparaYrkande`, `sparaHandlaggning` | `POST {base}` |
| Fetch a delivery | `hamtaLeverans` | `GET {base}/{id}` |
| List deliveries | `listaLeveranser` | `GET {base}?korrelationsId=…&from=…&tom=…` |

The proposed base path is `/api/v2/dataleveranser`; it is fixed once the
upstream Mimer API description has been checked (Q1).

### 4.1 Metadata

The upstream client sends metadata as HTTP headers and in the request body.
The service keeps these fields and uses them for traceability and the access
log (DB-T1-68).

| Field | Where | Meaning | R1 |
|-------|-------|---------|----|
| `avsandare` | Header | Who or where the call comes from | Required |
| `kortnr` | Header | Card number of the case officer behind the call | Required; personal data, see T1S-API-06 |
| `breadcrumbId` | Header | UUID for tracing a flow across calls | Required |
| `konsument` | Header (reads) | Consuming system | Required on reads |
| `producent` | Body (writes) | Producing system | Required on writes |
| `publicerare` | Body (writes) | Service that published the data | Required on writes |
| `korrelationsId` | Body (writes), query (reads) | Correlation key chosen by the caller (section 3) | Required on writes and lists |
| `mimerklientVersion`, `mimerDatamodelsVersion` | Body (writes) | Client and model versions | Stored |
| `s3Prefix` | Body (writes) | Upstream storage path | Ignored in R1 (Q2) |

### 4.2 Requirements

- **T1S-API-01** `POST {base}` MUST take a request with `metadata` and `data`,
  where `data` is one JSON-LD document version (DB-TP-01) with its proofs.
  It MUST also take an idempotency key (DB-T1-65) in an `Idempotency-Key`
  header.
- **T1S-API-02** A successful write MUST answer `201 Created` with the delivery
  ID (a UUID assigned by the service), the version IRI, the entity IRI, the
  correlation key, and the time the service accepted the version (DB-TP-10).
- **T1S-API-03** `GET {base}/{id}` MUST return the stored document exactly as
  stored, with its proofs, in the `data` field, together with the same
  information as T1S-API-02 (IF-MK-11, IF-MK-13).
- **T1S-API-04** `GET {base}` MUST require `korrelationsId` in R1, and MUST
  return the deliveries the caller stored under that key (T1S-CK-03),
  optionally limited by accept time with `from` and `tom`. A key the caller
  has not written under MUST give an empty result, not an error. Results MUST
  be ordered by accept time and MUST be paged; page size MUST have a
  configurable maximum.
- **T1S-API-05** Errors MUST be returned as Problem Details (RFC 9457). The
  error types MUST be distinct, so mimerklient can map them to its own error
  types (IF-APP-03):

  | Status | Error |
  |--------|-------|
  | 400 | Malformed request, missing metadata, or missing or malformed correlation key |
  | 401 | Missing or invalid token |
  | 403 | Delivery not owned by the caller (section 7) |
  | 404 | No such delivery |
  | 409 | Conflict: the version revised is no longer current (IF-IL-04) |
  | 409 | Idempotency key reused with different content |
  | 422 | Invalid JSON-LD, missing temporal provenance, record time outside tolerance, or unsupported schema version |
  | 422 | Proof missing or failed verification |

- **T1S-API-06** Error messages, logs and metrics MUST NOT contain document
  content or personal data such as `kortnr` (LG-SEC-04).
- **T1S-API-07** The service MUST publish an OpenAPI description of its API,
  and the mimerklient fork MUST be tested against it.

## 5. Writing a document

A write goes through these steps. Steps 3 to 7 run in one database
transaction, so the proof is verified in the same transaction that stores the
document (DB-T1-40).

1. Authenticate the caller from its OIDC token (section 7).
2. Check the metadata (section 4.1), including that the correlation key is
   present and well formed (T1S-CK-01, T1S-CK-02), and the idempotency key.
   If the same caller already sent the same idempotency key with the same
   content, answer with the stored result and stop.
3. Validate the document:
   - expand it with a standard JSON-LD processor, loading contexts only from
     the pinned local copies (DB-LD-06, DB-T1-44);
   - check that the context version, and so the schema version, is one the
     service accepts writes in (IF-MK-20);
   - check temporal provenance: version IRI, `dcterms:isVersionOf`,
     `prov:generatedAtTime`, `prov:wasGeneratedBy`, `prov:wasAttributedTo`
     (DB-TP-02, DB-TP-10, DB-TP-12);
   - check that the record time is within the configured tolerance of the
     service's clock (IF-SIG-08);
   - verify every proof (DB-T1-40 to DB-T1-42), and check that the
     verification method belongs to the caller (IF-SIG-05).
4. Check the version chain: a first version of an entity MUST NOT have
   `prov:wasRevisionOf`; a later version MUST point to the entity's current
   version, or the write is rejected with a conflict (IF-IL-04).
5. Store the document, its indexed columns and its correlation key
   (section 6).
6. Move the entity's current version to the new version.
7. Write an access log entry.

- **T1S-WR-01** A document that fails any check in step 3 or 4 MUST NOT be
  stored, and nothing from the request MUST remain in the database.
- **T1S-WR-02** A version IRI MUST be stored only once. A second write of the
  same version IRI with the same content MUST be treated as a retry; with
  different content it MUST be rejected.
- **T1S-WR-03** Stored documents MUST NOT be updated or deleted through the API
  (DB-T1-49). The database user the service runs as SHOULD have no `UPDATE`
  or `DELETE` rights on the document table.

## 6. Data model

Flyway migrations (DB-T1-22) create the schema. The tables below are a
starting point.

**`document_version`**

| Column | Type | Notes |
|--------|------|-------|
| `delivery_id` | `uuid` | Primary key, the `{id}` in `GET {base}/{id}` |
| `version_iri` | `text` | Unique (DB-TP-02) |
| `entity_iri` | `text` | Indexed |
| `types` | `text[]` | Expanded `@type` IRIs, GIN index (DB-T1-25) |
| `context_version` | `text` | Indexed (DB-T1-25) |
| `revision_of` | `text[]` | Version IRIs from `prov:wasRevisionOf` |
| `generated_at` | `timestamptz` | Record time from the document (DB-TP-10) |
| `accepted_at` | `timestamptz` | Time the service accepted it (DB-TP-10) |
| `correlation_key` | `text` | Chosen by the caller (T1S-CK-01). Indexed together with `owner_client_id` and `accepted_at` |
| `owner_client_id` | `text` | Caller that wrote it; also scopes the correlation key (T1S-CK-03) |
| `producent`, `publicerare`, `breadcrumb_id` | `text` | Metadata (section 4.1) |
| `client_version`, `datamodels_version` | `text` | Metadata |
| `document` | `jsonb` | The document exactly as received, with proofs |

The document is kept as received. Because `jsonb` does not keep key order or
whitespace, the proof is verified on the meaning of the document (RDFC-1.0,
DB-T1-42), not on its bytes, so this is safe.

**`entity_head`**

| Column | Type | Notes |
|--------|------|-------|
| `entity_iri` | `text` | Primary key |
| `version_iri` | `text` | Current version, references `document_version` |

**`idempotency_record`**

| Column | Type | Notes |
|--------|------|-------|
| `owner_client_id`, `idempotency_key` | `text` | Primary key together |
| `request_hash` | `bytea` | Hash of the request, to spot reuse with different content |
| `delivery_id` | `uuid` | Result of the first write |
| `created_at` | `timestamptz` | Records MAY be removed after a configurable time |

**`access_log`**

| Column | Type | Notes |
|--------|------|-------|
| `id` | `bigint` | Primary key |
| `at` | `timestamptz` | |
| `client_id`, `avsandare`, `kortnr`, `breadcrumb_id` | `text` | Who and from where |
| `action` | `text` | `write`, `read`, `list` |
| `delivery_ids` | `uuid[]` | What was touched |
| `outcome` | `text` | Allowed, refused, error |

- **T1S-DM-01** The `access_log` table MUST be append-only for the service's
  database user. Tamper protection and retention (DB-DP-31) are needed before
  production.
- **T1S-DM-02** Satellite ID (DB-T1-12), the outbox (DB-T1-11) and rehydration
  markers (DB-T1-85) are not in R1. Migrations that add them later MUST work
  on a database that already holds R1 data.

## 7. Authentication and interim access rule

### 7.1 Authentication

- **T1S-SEC-01** Every call MUST carry a valid OIDC access token, validated as
  in IF-SEC-04. Applications get tokens with the client credentials flow
  (IF-SEC-02); mimerklient gets and renews them (IF-SEC-05).
- **T1S-SEC-02** The caller's identity is the token's client ID. It is used as
  the owner of stored deliveries, to scope correlation keys (T1S-CK-03), and
  to check that a proof's
  verification method belongs to the caller (IF-SIG-05).
- **T1S-SEC-03** In R1 the mapping from client ID to verification methods MUST
  come from configuration. It moves to the profile directory when that
  exists.

### 7.2 Interim access rule (until OPA)

Until OPA and the profile directory exist, the service uses one fixed rule:

- **T1S-SEC-10** A caller MAY list and fetch only deliveries that it owns.
  Fetching another client's delivery MUST be refused with `403`. Listing by
  correlation key MUST return only the caller's own deliveries (T1S-CK-03).
- **T1S-SEC-11** The rule MUST be implemented in one place, behind an
  interface that takes the same input as an OPA decision (IF-SEC-11), so that
  it can be replaced by a call to OPA without changing the rest of the
  service.

This rule is a hard-coded access rule, which IF-SEC-10 forbids. It is a known,
temporary deviation. Because of it:

- **T1S-SEC-12** R1 MUST NOT be used with production personal data
  (LG-SEC-01, DB-DP-33). It MAY run in development and test environments with
  synthetic or anonymised data.
- **T1S-SEC-13** R1 MUST NOT be released for production until OPA
  authorisation (interfaces.md section 8.2) has replaced the interim rule.

## 8. Operations

- **T1S-OPS-01** The service MUST be packaged as a container image that runs
  under the OpenShift `restricted-v2` SCC (DB-GEN-03).
- **T1S-OPS-02** The service and its database MUST be installable with the
  tier 1 Helm chart (DB-T1-01). In R1 the chart MAY point at an existing
  PostgreSQL instead of installing one through an operator.
- **T1S-OPS-03** Database credentials and OIDC client settings MUST come from
  Kubernetes Secrets (DB-GEN-05). TLS MUST be used to the database and for
  the API (DB-GEN-04).
- **T1S-OPS-04** The service MUST expose liveness and readiness probes. The
  readiness probe MUST fail when the database cannot be reached.
- **T1S-OPS-05** The service MUST expose Prometheus metrics for requests,
  latency, errors, rejected writes by reason, and conflicts, without personal
  data in labels (LG-SEC-04).
- **T1S-OPS-06** The following MUST be configurable: accepted schema versions
  for writes, record-time tolerance, maximum document size, maximum page
  size, idempotency record lifetime and trusted verification methods.

## 9. Testing

- **T1S-TST-01** Unit tests MUST cover JSON-LD validation, provenance checks,
  proof verification and the version-chain check, including documents that
  must be rejected.
- **T1S-TST-02** Integration tests MUST run against a real PostgreSQL
  (Dev Services or Testcontainers), not an in-memory database.
- **T1S-TST-03** End-to-end tests MUST use the mimerklient fork against a
  running service, as DB-T1-70 requires, and cover: store under a
  caller-chosen key and find the document again by listing that key, store
  more documents under the same key, a write without a key or with a
  malformed key, fetch by ID, a retried write, a conflicting write, a fetch
  refused because the delivery belongs to another client, and two clients
  using the same key without seeing each other's documents.
- **T1S-TST-04** Tests MUST use software signing keys (IF-SIG-09) and synthetic
  data only.

## 10. Open questions

- **Q1** What exactly are the Mimer API V2 paths, header names and response
  bodies? The upstream client is the only reference so far. The API in
  section 4 must be checked against the Mimer API description before it is
  fixed.
- **Q2** What should happen to `s3Prefix`? It has no meaning in tier 1, but
  could be used later to choose where a version is archived in tier 2.
- **Q3** Which Java libraries do we use for RDFC-1.0 canonicalization and Data
  Integrity proofs? Titanium is the most complete JSON-LD processor in Java,
  but the proof library must support the cryptosuite chosen in database.md
  Q12. R1 starts with `eddsa-rdfc-2022` and test keys until Q12 is decided.
- **Q4** Should a correlation key stay scoped to one application (OIDC
  client), or can a group be shared, for example between rimfrost and another
  application that works on the same case? R1 scopes keys per client
  (T1S-CK-03); sharing needs OPA and the profile directory.
- **Q5** Should a correlation key be bound to one entity or case, or may a
  caller store anything under it? R1 allows anything.
- **Q6** What is the profile directory, who owns it, and what does it hold
  (applications, people, roles, verification methods)? It is needed for
  authorisation and to replace T1S-SEC-03.
- **Q7** Where does the service's code live: in this repository (for example
  under `services/tier1/`) or in a repository of its own? And what is the
  service called?
