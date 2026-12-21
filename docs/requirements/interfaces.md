# Interface Requirements

Status: Draft
Last updated: 2026-12-21

The key words MUST, SHOULD and MAY are used as in RFC 2119.

## 1. Overview

This document describes the interfaces between fk-brunnen and the
applications that use it. It starts with the inner loop, then covers
authentication and authorisation (section 8) and queries against the
knowledge graph (section 9).

The **inner loop** is the path that applications running case processes use
to read and write operational data. A process step reads the JSON-LD documents
it needs from tier 1, does its work, and writes new versions back. Every call
in the inner loop goes through one Java client library: **mimerklient**, our
fork of rimfrost-mimerklient (database.md section 3.7).

Two kinds of application use mimerklient:

- **rimfrost**, the BPM application built on Kogito.
- **Other Java applications** that run BPM-like workflows without being part
  of rimfrost.

On top of plain reads and writes, mimerklient does two things for these
applications:

1. **Lazy migration.** Stored documents stay in the schema version they were
   written in. mimerklient upcasts and remaps them when they are read, using
   transformations written in LinkML-Map (section 4).
2. **Signing.** mimerklient signs every document it writes, before the
   document leaves the application (section 6).

```
 [rimfrost (Kogito)]        [Other Java workflow applications]
          \                         /
           +------ mimerklient ----+          <- inner loop
           |  remap / upcast       |
           |  sign / verify        |
           +-----------+-----------+
                       | REST over TLS
               [Tier 1 service] --- PostgreSQL
                       ^
                       | rehydrate (archived versions)
                 [Tier 2 RustFS]
```

Syncing to tier 2, ingesting into tier 3 and sharing with other organisations
are not part of the inner loop. They are covered by database.md. Reading
archived versions back from tier 2 is part of it, but happens behind the
tier 1 service (section 3.4). Reading from
the knowledge graph in tier 3 goes through a GraphQL API (section 9).

All interfaces use the same security model: callers authenticate with
**OpenID Connect (OIDC)**, and access decisions are made by
**Open Policy Agent (OPA)** (section 8).

## 2. Inner loop

- **IF-IL-01** Applications in the inner loop MUST read and write tier 1 only
  through mimerklient. They MUST NOT call the tier 1 service API directly or
  connect to PostgreSQL. For these applications this tightens DB-T1-60 from
  SHOULD to MUST.
- **IF-IL-02** Every document an application writes in the inner loop MUST be
  a new version (DB-TP-01), signed by mimerklient (section 6) before it leaves
  the application.
- **IF-IL-03** Applications MUST work with Java objects in the schema version
  they were built against. They MUST NOT need to know which schema version a
  stored document was written in (section 4).
- **IF-IL-04** A write that changes an entity MUST point with
  `prov:wasRevisionOf` to the version the application read (DB-TP-03). Within
  one tier 1 installation, if that version is no longer the current one, the
  write MUST be rejected with a conflict error that the application can handle.
  Conflicts between satellites follow DB-TP-04.

## 3. mimerklient

The requirements in database.md section 3.7 (DB-T1-60 to DB-T1-70) apply.
This section adds to them.

### 3.1 Packaging

- **IF-MK-01** The core library MUST be plain Java with no dependency on
  Quarkus, Kogito or any other framework, so that any Java application can use
  it.
- **IF-MK-02** A Quarkus extension SHOULD be provided on top of the core
  library. It sets up configuration, CDI beans, health checks, metrics and
  tracing (DB-T1-69) the Quarkus way. rimfrost uses it (section 7.1).
- **IF-MK-03** mimerklient MUST support the Java LTS release named in
  tech-stack.md (TS-BE-01). Whether it also supports older releases is open
  (Q3).
- **IF-MK-04** The Java classes that applications use MUST be generated from
  the LinkML schema (DB-DM-02).
- **IF-MK-05** Migration MUST work on the documents' JSON form, so that
  mimerklient does not need Java classes for older schema versions. Only the
  schema version the application is built against is turned into Java
  objects.
- **IF-MK-06** Each mimerklient release MUST include the generated
  transformations (section 5) and the pinned JSON-LD contexts (DB-T1-44) for
  every schema version it can read. It MUST state which schema versions it can
  read and which one it writes, and this MUST be part of the compatibility
  matrix (DB-T1-62).

### 3.2 Reading

On read, mimerklient fetches the stored document, verifies its proofs,
upcasts it to the application's schema version, applies the application's
remapping if it has one, and returns Java objects.

- **IF-MK-10** mimerklient MUST verify a document's proofs (DB-T1-48) before
  it migrates the document. A document that fails verification MUST NOT be
  returned. Since stored versions never change (DB-T1-49), mimerklient MAY
  cache verification results by version IRI.
- **IF-MK-11** What a read returns MUST include the version IRI, the entity
  IRI, the schema version the document was stored in, and whether it was
  migrated, so that the application can always refer to the exact stored
  version.
- **IF-MK-12** A migrated document is a derived view. Its proof covers the
  stored form only, so mimerklient MUST NOT present a migrated view as signed.
- **IF-MK-13** mimerklient MUST also offer reads of the stored document exactly
  as stored, with its proofs, for cases where the proof itself is needed (for
  example to show it to a third party).

### 3.3 Writing

On write, mimerklient takes the application's Java objects, maps them back to
the storage model if the application uses a remapping, serialises them as
JSON-LD, adds temporal provenance, signs the result and sends it to tier 1.

- **IF-MK-20** mimerklient MUST write in the schema version the application is
  built against. Tier 1 MUST state which schema versions it accepts writes in,
  and MUST reject writes in other versions with a clear error (see Q1).
- **IF-MK-21** When an application writes a change to a document it read in a
  migrated form, the result MUST be a new version in the application's schema
  version, pointing to the version that was read (IF-IL-04). The old version
  MUST stay as it is (DB-T1-49).

### 3.4 Reading archived data

A version that has been archived to tier 2 and removed from tier 1 is
rehydrated by the tier 1 service when it is read (database.md section 3.8).
It comes back in the schema version it was written in, however old.
mimerklient then upcasts it to the schema version the calling application is
built against, one step at a time. For example, an application built against
schema version 21 that reads a version stored in schema version 12 gets it
upcast 12 → 13 → … → 21 (IF-MIG-11).

- **IF-MK-30** Reading archived data MUST work like any other read: the same
  calls, the same verification (IF-MK-10) and the same lazy migration
  (section 4). Applications MUST NOT need to know whether a version came from
  tier 1 or was rehydrated from tier 2 (IF-IL-03).
- **IF-MK-31** mimerklient MUST be able to upcast from every schema version
  that may still be held in tier 2, not only from the versions in use in
  tier 1. Upcast specifications (IF-MIG-10) and pinned contexts (IF-MK-06)
  for a schema version MUST therefore be kept in every mimerklient release
  for as long as any document stored in that version is kept in tier 2 (see
  Q2).
- **IF-MK-32** What a read returns (IF-MK-11) MUST also say whether the version
  was rehydrated.
- **IF-MK-33** Reads that rehydrate can be much slower than ordinary reads,
  since tier 2 is tuned for cost, not latency (DB-T2-02). mimerklient MUST let
  the application set a separate timeout for them, and SHOULD offer the
  explicit rehydration call (DB-T1-80) so that a process can fetch what it
  needs ahead of time.
- **IF-MK-34** When archived data is not available (DB-T1-88), mimerklient MUST
  report it as its own error type, apart from "not found" (IF-APP-03), so that
  a process can wait and retry.

## 4. Lazy migration

Documents are never rewritten in storage to move them to a new schema
version. Instead, mimerklient migrates them when they are read. There are two
kinds of migration:

- **Upcasting** turns a document from an older version of our schema into a
  newer one. Each step goes from one schema version to the next, and steps
  are chained.
- **Remapping** turns a document from our schema into another model, and back.
  The other model can be an application's own model, or a view that holds only
  the properties one process needs.

Both are written in **LinkML-Map** (<https://linkml.io/linkml-map/>), the
LinkML language for transformations between schemas.

### 4.1 General

- **IF-MIG-01** Stored documents MUST NOT be rewritten to migrate them.
  Migration MUST happen when a document is read, in mimerklient.
- **IF-MIG-02** Every upcast and remapping MUST be written as a LinkML-Map
  transformation specification. Migrations MUST NOT be written by hand in
  Java.
- **IF-MIG-03** Specifications MUST use the LinkML-Map language as published.
  We MUST NOT add our own constructs, keys or expression functions. Every
  specification MUST validate against the LinkML-Map metamodel. If something
  cannot be expressed, it MUST be solved within the language (for example by
  changing the schema) or proposed upstream, not by extending the language on
  our own.
- **IF-MIG-04** The LinkML-Map version we use MUST be pinned and documented.
- **IF-MIG-05** Specifications MUST be versioned together with the LinkML
  schema (DB-DM-02) and reviewed in the same way as schema changes.
- **IF-MIG-06** A migration MUST be deterministic and have no side effects:
  the same input and specification always give the same output, with no
  network calls, clock reads or randomness.

### 4.2 Upcasting

- **IF-MIG-10** Every schema version that is not backward compatible with the
  previous one MUST come with an upcast specification from that version. A
  schema version without one MUST NOT be released.
- **IF-MIG-11** mimerklient MUST upcast across several versions by applying
  the steps in order. The generator MAY merge steps for speed if the result is
  the same as applying them one by one (IF-GEN-06).
- **IF-MIG-12** Upcasting MUST NOT lose data without anyone noticing. The
  generator MUST report every source slot that a specification does not map,
  and the build MUST fail unless that slot is listed as intentionally dropped.
  The list is kept in the generator configuration, not in the specification
  (IF-MIG-03).
- **IF-MIG-13** Upcasting MUST pass `@id`, the entity IRI (DB-TP-02) and all
  temporal provenance (section 2.3 of database.md) through unchanged.
- **IF-MIG-14** Until downcasting is decided (Q1), mimerklient MUST fail with
  a clear error when it reads a document stored in a schema version newer than
  the application's.

### 4.3 Remapping

- **IF-MIG-20** An application MAY work with its own model instead of our
  schema. Its remapping MUST be a LinkML-Map specification that maps from a
  released version of our schema.
- **IF-MIG-21** On read, remapping MUST be applied after upcasting. On write,
  the inverse remapping MUST be applied before signing (IF-SIG-02).
- **IF-MIG-22** An application that writes through a remapping MUST have an
  inverse specification for it. Round-trip tests MUST show that mapping the
  application's data to our schema and back gives the same data.
- **IF-MIG-23** A remapping SHOULD include only the properties the process
  needs (DB-DP-03). Remapping MUST NOT be used as access control: what an
  application may read is decided by the tier 1 service (DB-DP-32).
- **IF-MIG-24** A target slot derived from a personal-data slot MUST be marked
  as personal data, with at least the same category (DB-DP-01). The generator
  MUST check this.

### 4.4 JSON-LD

LinkML-Map works on instance data as plain objects, not on RDF.

- **IF-MIG-30** Before migrating a document, mimerklient MUST compact it with
  the pinned context of its source schema version (DB-T1-44). After migrating
  it, mimerklient MUST express the result with the target version's context.
  Contexts MUST be generated from the same schema version as the
  specification (DB-DM-02).
- **IF-MIG-31** The result of a migration MUST be valid JSON-LD (DB-LD-06).
  The generator's tests MUST check this.
- **IF-MIG-32** A specification MUST NOT merge slots with different IRIs into
  one target slot, unless the target schema states that the target term covers
  all of their meanings (DB-LD-04).

## 5. LinkML-Map generator

The LinkML-Map reference implementation is written in Python and reads
specifications at runtime. mimerklient runs in Java, so we write a generator
that turns LinkML-Map specifications into Java code when the library is built.
The language stays the same; only the way it is run is new.

- **IF-GEN-01** We MUST build a generator that reads a LinkML-Map
  specification together with its source and target LinkML schemas, and
  produces Java source code that performs the transformation.
- **IF-GEN-02** The generator MUST run as part of the Maven build (TS-BE-05),
  for example as a Maven plugin. Generated code MUST NOT be edited by hand.
- **IF-GEN-03** Generated code MUST NOT call Python or any other external
  process, and MUST NOT read specifications at runtime.
- **IF-GEN-04** The generator MUST support the parts of LinkML-Map that our
  specifications use, and the supported parts MUST be documented. If a
  specification uses something the generator does not support, the build MUST
  fail with an error that names it. The generator MUST NOT skip it or produce
  partial code.
- **IF-GEN-05** LinkML-Map slot derivations can hold expressions. The
  generator MUST compile them into Java with the same meaning, including how
  missing values and number types are handled. An expression it cannot
  compile MUST fail the build.
- **IF-GEN-06** For every specification, the generated Java code MUST give the
  same output as the pinned Python reference implementation (IF-MIG-04) on the
  same test inputs. These tests MUST run in CI. A difference is a bug in our
  generator, unless it turns out to be a bug upstream, in which case it MUST be
  reported there.
- **IF-GEN-07** The generator MUST be versioned with semantic versioning. A
  given generator version MUST produce the same code from the same
  specification every time.
- **IF-GEN-08** Performance targets for generated code: TBD (database.md Q4).

## 6. Signing

mimerklient signs documents in the application that writes them, instead of
the tier 1 service signing them. Signatures follow database.md section 3.6;
DB-T1-40, DB-T1-66 and DB-TP-10 there are written for this.

- **IF-SIG-01** mimerklient MUST sign every document it writes with a Data
  Integrity proof that meets DB-T1-41 to DB-T1-44, before sending it to
  tier 1.
- **IF-SIG-02** Signing MUST be the last step before sending: after inverse
  remapping, serialisation and temporal provenance. The proof covers the
  document as it will be stored.
- **IF-SIG-03** Private keys MUST stay in an HSM or external key management
  service (DB-T1-46). mimerklient MUST sign by asking that service to sign, so
  key material never enters the application process.
- **IF-SIG-04** Each application MUST have its own signing identity
  (verification method), so a proof shows which application wrote the
  document. Whether proofs must also identify a person is open (database.md
  Q13, and Q5 below).
- **IF-SIG-05** The tier 1 service MUST verify every proof in the same
  transaction that stores the document (DB-T1-40). It MUST check that the
  verification method belongs to the authenticated caller (DB-T1-64), so one
  application cannot sign as another.
- **IF-SIG-06** The tier 1 service MAY add its own seal as a second proof,
  pointing to the application's proof with `previousProof` (DB-T1-45).
- **IF-SIG-07** mimerklient MUST look up verification methods, including
  retired keys (DB-T1-47), only through a configured, trusted resolver.
- **IF-SIG-08** mimerklient MUST set the record time (`prov:generatedAtTime`,
  DB-TP-10) when it signs. The tier 1 service MUST reject a document whose
  record time differs from its own clock by more than a configured tolerance.
- **IF-SIG-09** The signing backend MUST be pluggable, so that tests can use
  software keys. Configurations that use software keys MUST be refused in
  production.

## 7. Applications

### 7.1 rimfrost (Kogito)

- **IF-APP-01** rimfrost MUST use mimerklient through its Quarkus extension
  (IF-MK-02).
- **IF-APP-02** Process instances SHOULD hold version IRIs rather than copies
  of documents. This keeps personal data out of Kogito's own persistence and
  makes every read go through the inner loop. Any document data that Kogito
  does persist is covered by the data protection requirements in
  database.md 2.2.
- **IF-APP-03** mimerklient MUST report conflicts (IF-IL-04), failed
  verification (IF-MK-10), unsupported schema versions (IF-MIG-14) and
  archived data that is not available (IF-MK-34) as separate error types, so
  that BPMN error events can handle each one.
- **IF-APP-04** The idempotency key of a write (DB-T1-65) SHOULD be derived
  from the process instance and step, so that a step Kogito runs again after a
  crash does not write a second version.

### 7.2 Other Java applications

- **IF-APP-10** Other Java applications MUST be able to use the core library
  without Quarkus or Kogito (IF-MK-01).
- **IF-APP-11** The same rules apply as for rimfrost: the inner loop only
  through mimerklient (IF-IL-01), their own signing identity (IF-SIG-04), and
  the shared upcast specifications. An application with its own model uses a
  remapping (section 4.3), not its own copy of mimerklient.
- **IF-APP-12** Each application SHOULD be registered with its identity, its
  signing identity, the data types it reads and writes, and the schema version
  it is built against. This supports access control (DB-DP-32) and the
  compatibility matrix (IF-MK-06).

## 8. Authentication and authorisation

These requirements apply to every interface in this document: the tier 1
service API used by mimerklient and the GraphQL API for the knowledge graph.
They are how DB-T1-64 and DB-DP-32 are met.

### 8.1 Authentication (OIDC)

- **IF-SEC-01** Every interface MUST authenticate its callers with OpenID
  Connect (<https://openid.net/specs/openid-connect-core-1_0.html>). Requests
  without a valid token MUST be rejected.
- **IF-SEC-02** Applications MUST authenticate as themselves with the OAuth 2.0
  client credentials flow. Each application MUST have its own client, so that
  every call can be traced to one application (IF-APP-12).
- **IF-SEC-03** People who use a GUI (TS-UI-01) MUST sign in with the
  authorization code flow with PKCE.
- **IF-SEC-04** Services MUST validate every token: signature against the
  provider's published keys, issuer, audience, expiry and not-before. Tokens
  MUST be short-lived.
- **IF-SEC-05** mimerklient MUST get and renew tokens itself. Client secrets
  or private keys MUST come from Kubernetes Secrets or an external secret
  store (DB-GEN-05).
- **IF-SEC-06** The identity in the token is the authenticated caller in
  IF-SIG-05: the tier 1 service MUST check that a document's verification
  method belongs to the client that sent it.
- **IF-SEC-07** A satellite (database.md section 3.2) MUST be able to
  authenticate callers while it is cut off from the central installation.
  How the OIDC provider is made available to satellites is open (Q8).

### 8.2 Authorisation (OPA)

- **IF-SEC-10** Every access decision MUST be made by Open Policy Agent
  (<https://www.openpolicyagent.org/>). Services MUST ask OPA before they read
  or write data, and MUST NOT hard-code access rules.
- **IF-SEC-11** The input to a decision MUST include at least the caller's
  identity and claims from the token, the action, the data type or resource,
  and the purpose of the call (DB-T1-68).
- **IF-SEC-12** Policies MUST deny by default. Access is allowed only where a
  policy allows it, role-based and least-privilege (DB-DP-32).
- **IF-SEC-13** Policies MUST be written in Rego, versioned in git, reviewed
  like code, and tested with `opa test` in CI.
- **IF-SEC-14** Policies MUST be distributed to OPA as signed bundles. OPA
  MUST run next to the service that asks it (as a sidecar or embedded), so
  decisions do not depend on a network call to a central service. A satellite
  MUST keep using its last loaded bundle while it is disconnected.
- **IF-SEC-15** OPA decision logs MUST be kept as part of the access log for
  personal data (DB-DP-31), protected and retained in the same way.
- **IF-SEC-16** Policies MUST be able to decide access down to single
  properties, so that personal data can be hidden from callers that may see
  the rest of a document or graph node (DB-DP-03).

## 9. Knowledge graph (GraphQL)

Applications query the knowledge graph in tier 3 (database.md section 5)
through a GraphQL API. The graph is derived data, so this interface is for
reading only.

- **IF-KG-01** Applications MUST query the knowledge graph through the GraphQL
  API (<https://spec.graphql.org/>). They MUST NOT connect to Neo4j directly.
- **IF-KG-02** The API MUST be read-only. The graph is changed only by
  ingest (DB-T3-04), never through this API.
- **IF-KG-03** The GraphQL schema SHOULD be generated from the LinkML schema
  (DB-DM-02), so that type and field names match the rest of fk-brunnen.
- **IF-KG-04** The GraphQL schema MUST be versioned. Fields MUST be marked
  `@deprecated` before they are removed, and removal MUST follow a published
  deprecation period.
- **IF-KG-05** Results MUST include the entity IRI and version IRI of every
  node they return, so that the caller can fetch the signed document from
  tier 1 or tier 2 when it needs proof (DB-T3-11).
- **IF-KG-06** The API MUST support queries as recorded at a given time and
  as valid at a given time (DB-T3-13). Without a time argument, a query MUST
  return the current state.
- **IF-KG-07** The API MUST authenticate callers with OIDC (section 8.1) and
  ask OPA for every query (section 8.2). Fields that hold personal data MUST
  be filtered by policy (IF-SEC-16), and access MUST be logged (DB-DP-31).
- **IF-KG-08** The API MUST limit query depth, complexity and result size, so
  that one query cannot overload the graph. Limits MUST be configurable.
- **IF-KG-09** The API MUST expose health checks, metrics and tracing in the
  same way as the other services (DB-GEN-06).

## 10. Open questions

- **Q1** Must older applications be able to read documents written in a newer
  schema version (downcasting), or must all applications upgrade within a set
  time? How long does tier 1 accept writes in an older schema version
  (IF-MK-20)?
- **Q2** When a schema version is retired, are its stored documents ever
  migrated for good? If so, they would have to be written as new versions and
  signed again, since signed versions cannot change (DB-T1-49). If not, every
  mimerklient release must carry upcasts from versions that may be decades
  old (IF-MK-31).
- **Q3** Which Java releases must mimerklient support besides the current LTS?
  Upstream rimfrost-mimerklient targets Java 21, and applications outside
  rimfrost may not be on Java 25.
- **Q4** Where do the generator and the LinkML-Map specifications live? Do we
  offer the generator to the LinkML project as a Java target for LinkML-Map?
- **Q5** Does rimfrost sign only as itself, or also on behalf of the case
  officer who made a decision? This is part of database.md Q13.
- **Q6** Which other interfaces outside the inner loop need their own
  section here, for example sharing with other organisations? Reading
  archived data through tier 1 is covered by section 3.4; direct reads of
  tier 2 by other services are not.
- **Q7** Which OIDC provider do we use? Is there an existing one at
  Försäkringskassan that we must use?
- **Q8** How do satellites authenticate callers while disconnected
  (IF-SEC-07): a local OIDC provider, cached signing keys, or something else?
- **Q9** When an application acts on behalf of a person, how is the person's
  identity passed on, for example with OAuth 2.0 token exchange (RFC 8693)?
  This is related to Q5.
- **Q10** How is the GraphQL API built? Backend services must be Java on
  Quarkus (TS-BE-01, TS-BE-03), while the Neo4j GraphQL Library is
  JavaScript.
