# Database Requirements

Status: Draft
Last updated: 2026-12-21

The key words MUST, SHOULD and MAY are used as in RFC 2119.

## 1. Overview

fk-brunnen stores data in three tiers, each backed by its own database:

| Tier | Technology | Role | Data characteristics |
|------|------------|------|----------------------|
| 1 | PostgreSQL | Operational store | Hot, transactional, low latency |
| 2 | RustFS (S3-compatible) | Long-term storage | Cold, large volume, low cost per GB, append-only |
| 3 | Neo4j | Knowledge graph | Relationships and derived knowledge |

Tier 1 is packaged as a standalone module so it can run as a **satellite**: an
installation in its own OpenShift cluster, apart from tiers 2 and 3, close to
the users who need fast operations or local distribution.

In every tier, data is stored as JSON-LD (see section 2.1). The shared
semantic model makes legal distinctions and polysemy (one word, several
meanings) explicit, and lets us share linked data with other organisations.

## 2. General requirements

- **DB-GEN-01** Each tier MUST be deployable, upgradable and scalable on its own.
- **DB-GEN-02** Tiers MUST talk to each other only through defined interfaces
  (APIs, S3 protocol, events). No tier may read another tier's storage directly.
- **DB-GEN-03** All components MUST run on OpenShift under the `restricted-v2`
  SCC: non-root, arbitrary UID, no privileged containers.
- **DB-GEN-04** All traffic within and between tiers MUST use TLS.
- **DB-GEN-05** Credentials MUST come from Kubernetes Secrets (or an external
  secret store) and MUST NOT appear in images, charts or source control.
- **DB-GEN-06** Each tier MUST expose health/readiness probes and Prometheus metrics.

### 2.1 Linked data (JSON-LD)

- **DB-LD-01** All domain data in every tier MUST be represented as JSON-LD
  1.1 documents, so each entity and property has a defined meaning.
- **DB-LD-02** Every entity MUST have a stable, globally unique IRI (`@id`)
  that stays the same as the entity moves between tiers and satellites.
- **DB-LD-03** Each document MUST declare its `@context`. Contexts MUST be
  versioned and published from a controlled location, and documents MUST
  reference a fixed context version.
- **DB-LD-04** Terms that have more than one meaning (for example a word used
  differently in two laws) MUST map to separate IRIs, so the meanings never
  merge.
- **DB-LD-05** Established vocabularies SHOULD be reused where they fit (see
  Q9). Own terms MUST be defined in a vocabulary that we own and version.
- **DB-LD-06** Documents MUST be valid JSON-LD that a standard processor can
  expand without errors. Writes that fail this check MUST be rejected.
- **DB-LD-07** Data shared with other organisations MUST be offered as JSON-LD,
  using the same IRIs and contexts as internal data.

### 2.2 Data protection (GDPR)

All tiers process personal data and MUST comply with the General Data
Protection Regulation, (EU) 2016/679 (*dataskyddsförordningen*), and the Swedish
supplementary act, *lagen (2018:218) med kompletterande bestämmelser till EU:s
dataskyddsförordning* (*dataskyddslagen*). The requirements below cover
satellites, backups and test environments as well as the central installation.

**Classification and purpose**

- **DB-DP-01** Every property that can hold personal data MUST be marked as
  such in our vocabulary (DB-LD-05), along with its category: ordinary,
  special category (GDPR art. 9), criminal-offence data (art. 10) or
  personal identity number (*personnummer*, dataskyddslagen 3 kap. 10 §).
- **DB-DP-02** Each data type that holds personal data MUST record its purpose
  and legal basis (art. 6), and its retention period. This information MUST be
  available for the record of processing activities (art. 30).
- **DB-DP-03** Only personal data needed for the stated purpose MAY be stored
  (data minimisation, art. 5.1 c). New personal-data properties MUST be
  reviewed against this before they are added to the schema.
- **DB-DP-04** Personal identity numbers and special-category data SHOULD be
  stored pseudonymised or in separate, more tightly controlled tables or
  buckets, so that most services never see them.

**Data subjects' rights**

- **DB-DP-10** It MUST be possible to find all personal data about one data
  subject across every tier and satellite, so that access requests (art. 15)
  and portability requests (art. 20) can be answered. Each tier MUST index
  personal data by a data-subject identifier for this.
- **DB-DP-11** Rectification (art. 16) MUST reach every tier where the data is
  stored, including data already archived in tier 2 and derived in tier 3.
- **DB-DP-12** Erasure (art. 17) and restriction (art. 18) MUST be possible in
  every tier. A delete or restriction MUST be propagated through the same sync
  path as other changes (DB-T1-11), and MUST reach satellites that were offline
  when it was issued.
- **DB-DP-13** Rebuilding the knowledge graph (DB-T3-02) or restoring a backup
  MUST NOT bring back data that has been erased. Erasures MUST be recorded in
  a way that lets them be re-applied after a restore or rebuild.
- **DB-DP-14** Object lock (WORM, DB-T2-03) MUST NOT be applied to personal
  data unless a legal obligation requires it to be kept unchanged for the whole
  lock period.

**Storage limitation**

- **DB-DP-20** Personal data MUST be deleted or anonymised in every tier, and
  in backups, when its retention period ends (art. 5.1 e). Deletion MUST run
  automatically (for example through tier 2 lifecycle rules, DB-T2-05).
- **DB-DP-21** Backups MUST have a defined maximum age, so personal data
  deleted from live systems is gone from backups within a known time.
- **DB-DP-22** Archiving to tier 2 (DB-T1-20) MUST NOT extend a retention
  period; the archived copy keeps the retention period of the source data.

**Security**

- **DB-DP-30** Data at rest MUST be encrypted in all three tiers (art. 32).
  Tier 2 is already covered by DB-T2-09.
- **DB-DP-31** Read and write access to personal data MUST be logged with
  who, what, when and why. Logs MUST be protected from tampering and kept long
  enough to investigate a personal data breach (art. 33).
- **DB-DP-32** Access to personal data MUST be role-based and least-privilege.
  Database administrators SHOULD NOT be able to read personal data in
  production without a logged, time-limited grant.
- **DB-DP-33** Test and development environments MUST NOT use production
  personal data unless it is anonymised or pseudonymised first.

**Location and sharing**

- **DB-DP-40** All tiers, satellites, backups and replicas MUST run within the
  EU/EEA. Personal data MUST NOT be transferred to a third country unless the
  requirements in GDPR chapter V are met.
- **DB-DP-41** Personal data MUST be shared with other organisations
  (DB-LD-07) only where there is a legal basis, and only the properties needed
  for that purpose.
- **DB-DP-42** Any external provider that hosts or operates a tier is a
  processor and MUST be covered by a data processing agreement (art. 28).

**Governance**

- **DB-DP-50** A data protection impact assessment (art. 35) MUST be done
  before production, and redone when the data model or data flows change in a
  way that affects personal data.
- **DB-DP-51** The schema, vocabulary and data flows MUST be designed with
  data protection by design and by default (art. 25), and changes that touch
  personal data MUST be reviewed with the data protection officer's
  organisation.

### 2.3 Temporal provenance

Every JSON-LD document carries the time and origin information needed to keep
a full history of the data in the knowledge graph (section 5). Provenance is
expressed with *PROV-O: The PROV Ontology* (W3C Recommendation, 2013-04-30,
<https://www.w3.org/TR/prov-o/>).

Two timelines are kept apart:

- **Record time**: when a version was written to fk-brunnen.
- **Valid time**: when the facts a version states hold in the world, for
  example the date a decision takes effect.

**Versions**

- **DB-TP-01** Every JSON-LD document stored in any tier MUST be a version of
  an entity and MUST carry temporal provenance as described in this section.
  A write without it MUST be rejected, in the same way as invalid JSON-LD
  (DB-LD-06).
- **DB-TP-02** Each version MUST have its own IRI as `@id`, and MUST point to
  the stable entity IRI (DB-LD-02) with `dcterms:isVersionOf`.
- **DB-TP-03** Every version after the first MUST point to the version it
  replaces with `prov:wasRevisionOf`. This is the reference that DB-T1-49
  requires.
- **DB-TP-04** If two versions revise the same version, for example when they
  were written on different satellites while disconnected, both MUST be kept.
  A later version that resolves the conflict MUST point to both (see Q2).

**Record time**

- **DB-TP-10** Each version MUST state its record time with
  `prov:generatedAtTime`: the time mimerklient signed it (interfaces.md
  IF-SIG-08), as an `xsd:dateTime` in UTC with at least millisecond precision.
  It MUST be set before signing, so the proof covers it (DB-T1-40). Tier 1
  MUST also store the time it accepted the version.
- **DB-TP-11** A version MUST NOT state when its own record time ends, because
  it is signed and can't be changed (DB-T1-49). Its record time ends when a
  later version replaces it, and tiers derive this from the version chain.
- **DB-TP-12** Each version MUST name the activity that produced it with
  `prov:wasGeneratedBy`, and who is responsible for it (person, organisation or
  system) with `prov:wasAttributedTo`. The satellite it came from (DB-T1-12)
  MUST be part of this provenance.
- **DB-TP-13** All tiers and satellites MUST keep their clocks synchronised
  (for example with NTP). Even so, the order of versions MUST be taken from the
  version chain (DB-TP-03), not from timestamps, since clocks on different
  satellites can drift.

**Valid time**

- **DB-TP-20** Each data type MUST state in its documentation whether its facts
  have a period of validity. If they do, every version MUST state when that
  period starts and MAY state when it ends, using terms fixed in our vocabulary
  (see Q17). No end means valid until further notice.
- **DB-TP-21** Valid time MAY lie in the past or the future, for example for a
  decision that applies retroactively or takes effect later. A wrong valid time
  MUST be corrected with a new version, never by changing an old one.

**Ending and erasure**

- **DB-TP-30** When an entity ends, for example when a decision is withdrawn,
  this MUST be recorded as a new version that marks the entity as ended with
  `prov:invalidatedAtTime`. Earlier versions MUST be kept.
- **DB-TP-31** History does not override data protection. Erasure (DB-DP-12)
  and the end of a retention period (DB-DP-20) MUST remove or anonymise every
  version that holds the data, in every tier, including history in the
  knowledge graph.

### 2.4 Data model

The domain data model is currently defined as Java classes (POJOs) in
<https://github.com/Forsakringskassan/rimfrost-datamodels>. That repository is
the source of truth for the model until it has been re-defined in LinkML
(<https://linkml.io/>).

- **DB-DM-01** The data model MUST be re-defined as a LinkML schema. The
  POJOs in rimfrost-datamodels are the starting point for this work.
- **DB-DM-02** Once the LinkML schema exists, it MUST be the single source of
  truth for the model. The JSON-LD contexts (DB-LD-03), our vocabulary
  (DB-LD-05) and the Java classes SHOULD be generated from it rather than
  maintained by hand.
- **DB-DM-03** The personal-data markings (DB-DP-01), purpose and retention
  information (DB-DP-02) and valid-time information (DB-TP-20) SHOULD be
  recorded in the LinkML schema, so they are kept together with the model.
- **DB-DM-04** Until the migration is done, the POJOs and the LinkML schema
  MUST NOT drift apart. When and how the switch happens is open (Q18).

## 3. Tier 1: PostgreSQL (operational)

### 3.1 Packaging and deployment

- **DB-T1-01** Tier 1 MUST be its own installable module (its own Helm chart
  and/or operator bundle) with no install-time dependency on tier 2 or tier 3.
- **DB-T1-02** The module MUST install into an OpenShift cluster that has no
  tier 2 or tier 3 components.
- **DB-T1-03** The module MUST hold the Postgres instance, its schema
  migrations, the tier 1 service API (section 3.7), and any service that syncs
  with tier 2.
- **DB-T1-04** The module SHOULD use a Kubernetes Postgres operator (for
  example CloudNativePG or Crunchy PGO) for HA, failover and backups.
- **DB-T1-05** The module MUST be versioned separately, and its compatibility
  with tier 2 versions MUST be documented.

### 3.2 Satellite operation

- **DB-T1-10** A satellite MUST keep serving reads and writes when it cannot
  reach tier 2 or tier 3.
- **DB-T1-11** Data bound for tier 2 MUST be queued durably in tier 1 (for
  example an outbox table) and sent when the connection returns. Nothing may be
  lost while disconnected.
- **DB-T1-12** Several satellites MUST be able to report to one tier 2
  installation. Every record MUST carry the ID of the satellite it came from.
- **DB-T1-13** Sync to tier 2 MUST be idempotent, so a retry never creates a
  duplicate.
- **DB-T1-14** Satellites SHOULD be able to receive reference or distributed
  data from the central installation (see open question Q2).
- **DB-T1-15** A satellite MUST be configurable to run standalone, with tier 2
  sync turned off.

### 3.3 Performance and data

- **DB-T1-20** Tier 1 is for hot, operational data. Data past its retention
  period MUST be archived to tier 2 and MAY then be removed from tier 1.
- **DB-T1-21** Retention periods MUST be configurable per data type.
- **DB-T1-22** Schema changes MUST be applied with versioned, forward-only
  migrations that run automatically when the module is upgraded.
- **DB-T1-23** Latency and throughput targets: TBD (see Q4).

### 3.4 JSON-LD storage

- **DB-T1-24** Tier 1 MUST use a database that can store and query JSON-LD
  documents. To start with, this is PostgreSQL with the documents in `jsonb`
  columns.
- **DB-T1-25** The `@id`, entity IRI (DB-TP-02), `@type`, record time
  (DB-TP-10) and context version of each document MUST be stored in indexed
  columns, so lookups don't need to search the JSON. Other
  frequently queried paths SHOULD get GIN or expression indexes.
- **DB-T1-26** JSON-LD processing (validation, expansion, compaction) MUST be
  done in the application layer with a standard JSON-LD processor, unless a
  database extension is adopted under DB-T1-27.
- **DB-T1-27** A PostgreSQL extension with native JSON-LD/RDF support MAY
  replace plain `jsonb` if it is mature, actively maintained, widely used and
  supported on our Postgres operator. As of 2026-12 the candidates (pg_ripple,
  pgRDF) are still at version 0.x and do not yet qualify (see Q10).

### 3.5 Availability and recovery

- **DB-T1-30** Tier 1 MUST support a high-availability setup (primary plus at
  least one replica) with automatic failover.
- **DB-T1-31** Tier 1 MUST support point-in-time recovery. Backups SHOULD go to
  S3-compatible storage, either the satellite's own or tier 2.
- **DB-T1-32** RPO/RTO targets: TBD (see Q4).

### 3.6 Signing (Data Integrity)

Documents are signed by the application that writes them, through
mimerklient, before they reach tier 1 (interfaces.md section 6). This lets
their content and origin be proven later, for example for payments. Signatures follow *Verifiable
Credential Data Integrity 1.0* (W3C Recommendation, 2025-05-15,
<https://www.w3.org/TR/vc-data-integrity/>), with a cryptosuite from one of
the W3C Recommendations that build on it (*Data Integrity EdDSA
Cryptosuites v1.0* or *Data Integrity ECDSA Cryptosuites v1.0*).

**Signing on write**

- **DB-T1-40** Every JSON-LD document MUST carry a Data Integrity `proof`
  when it is written to tier 1, signed by the writing application through
  mimerklient. The tier 1 service MUST verify the proof in the same
  transaction that stores the document and queues it for tier 2 (DB-T1-11). A
  document MUST NOT be stored or queued without a valid proof.
- **DB-T1-41** Each proof MUST have `type` set to `DataIntegrityProof` and
  MUST include `cryptosuite`, `created`, `verificationMethod`, `proofPurpose`
  and `proofValue`. Proofs for actions that a party agrees to,
  such as a payment order, SHOULD also set `domain` and `challenge` to stop
  the proof being replayed elsewhere.
- **DB-T1-42** The cryptosuite MUST be one that canonicalizes with RDF Dataset
  Canonicalization (RDFC-1.0, W3C Recommendation 2024, formerly URDNA2015),
  such as `eddsa-rdfc-2022` or `ecdsa-rdfc-2019`, so the proof covers the
  meaning of the document and not its JSON formatting. Suites that
  canonicalize only the JSON (`*-jcs-*`) MUST NOT be used.
- **DB-T1-43** The cryptosuite (proof `cryptosuite`) MUST be fixed per context
  version and documented. Which suite to use is open (Q13).
- **DB-T1-44** Canonicalization MUST load JSON-LD contexts only from a local,
  pinned copy (DB-LD-03). Fetching contexts over the network while signing or
  verifying MUST be disabled, because a changed context changes what a
  signature means.

**Signers and keys**

- **DB-T1-45** Each proof MUST say who signed it. A document can carry
  more than one proof (a proof set), for example one from the party who
  made the decision and one seal from the satellite that stored it. Where
  the order of signing matters, a proof MUST point to the proof it follows
  with `previousProof` (a proof chain). Which
  documents need which signers is open (Q14).
- **DB-T1-46** Private signing keys MUST be kept in an HSM or an external key
  management service, and MUST NOT be readable by the database or by
  application pods; applications sign by asking that service to sign
  (interfaces.md IF-SIG-03). Each application and each satellite MUST have
  its own keys.
- **DB-T1-47** Keys MUST be rotatable without re-signing stored documents.
  Retired and revoked keys, with the dates they were valid, MUST stay
  resolvable for as long as any document signed with them is kept, so old
  proofs can still be verified.

**Verification and changes**

- **DB-T1-48** Proofs MUST be verified before a document is used as the basis
  for a binding action (for example executing a payment), and when it is
  received by tier 2 or another organisation. A document that fails
  verification MUST be rejected and the failure logged.
- **DB-T1-49** A signed document MUST NOT be changed in place. A change,
  including rectification (DB-DP-11), MUST be stored as a new signed version
  that refers to the version it replaces.
- **DB-T1-50** The proof's `created` time is stated by the signer. Documents
  whose time of signing must be provable to a third party SHOULD also get a
  trusted timestamp (for example RFC 3161) (see Q15).
- **DB-T1-51** The legal effect of the signatures MUST be assessed before
  production, including whether they need to count as advanced or qualified
  electronic signatures under eIDAS, (EU) No 910/2014 as amended by
  (EU) 2024/1183, and what PSD2 requires for payments (see Q16).

### 3.7 Client API (mimerklient)

Services read and write tier 1 through a Java client library based on
<https://github.com/Forsakringskassan/rimfrost-mimerklient>. Today that library
is a typed REST client for Försäkringskassan's Mimer API (Java 21, MIT
licence). We fork it and point it at a tier 1 service that runs on top of
PostgreSQL. PostgreSQL stays the store, so the requirements in sections
3.1–3.6 still apply. The client's role in the inner loop, including lazy
migration and signing, is described in interfaces.md.

As of 2026-12 (version 2.1.0), the upstream library has no configuration for
authentication or TLS, no retry or idempotency handling, and no reads of
history. Its documentation examples use plain `http://`. The requirements
below cover these gaps.

**API and compatibility**

- **DB-T1-60** Services MUST read and write tier 1 only through the tier 1
  service API, and SHOULD use the forked client library to do so. Only the
  tier 1 service MAY connect to PostgreSQL directly (DB-GEN-02).
- **DB-T1-61** The tier 1 service SHOULD stay compatible with the Mimer API V2
  operations that the upstream client uses (store a delivery, fetch a delivery,
  list deliveries), so existing consumers can move to tier 1 by changing only
  their configuration. Where full compatibility is not possible, the
  differences MUST be documented.
- **DB-T1-62** The client library MUST be versioned with semantic versioning,
  and released separately from the tier 1 module. A compatibility matrix
  between client versions and tier 1 service versions MUST be kept up to date
  (DB-T1-05).

**What the fork adds**

- **DB-T1-63** The client MUST use TLS for every connection (DB-GEN-04), and
  MUST refuse plain `http://` endpoints outside local development.
- **DB-T1-64** The client MUST authenticate to the tier 1 service, using
  credentials from Kubernetes Secrets or an external secret store
  (DB-GEN-05). The tier 1 service MUST use the caller's identity to enforce
  role-based access (DB-DP-32).
- **DB-T1-65** Every write MUST carry an idempotency key, so the client can
  retry safely after a timeout without storing a duplicate (DB-T1-13). Retries
  MUST be configurable and MUST use backoff.
- **DB-T1-66** The client MUST send and receive JSON-LD documents (DB-LD-01),
  with their signatures (DB-T1-40) and temporal provenance (DB-TP-01). The
  client MUST sign documents before sending them, without being able to read
  the signing keys (DB-T1-46, interfaces.md section 6). The tier 1 service
  MUST validate, verify and store them.
- **DB-T1-67** The client MUST support reading an entity's current version,
  a given version by its IRI, and the version history (DB-TP-02, DB-TP-03).
- **DB-T1-68** Every request MUST carry who is calling and why, so that the
  tier 1 service can log access to personal data (DB-DP-31). The upstream
  metadata fields (sender, correlation ID and similar) SHOULD be reused for
  this where they fit.
- **DB-T1-69** The client MUST expose metrics (request count, latency, errors,
  retries) and propagate trace context, so that calls can be followed across
  services (DB-GEN-06).
- **DB-T1-70** The client MUST have tests for serialisation and error handling,
  and integration tests against a running tier 1 service.

### 3.8 Rehydration from tier 2

Versions archived to tier 2 MAY be removed from tier 1 (DB-T1-20). When an
application later needs one of them, for example because a closed case is
reopened, the tier 1 service fetches it from tier 2 and stores it in tier 1
again. This is **rehydration**. A rehydrated version is the same signed
document, in the schema version it was written in. Moving it to the reading
application's schema version is done by mimerklient on read, like any other
stored document (interfaces.md section 3.4).

- **DB-T1-80** When the tier 1 service is asked for a version or an entity
  that it no longer holds, it MUST look it up in tier 2 and, if found,
  rehydrate it and answer the request. Applications MUST NOT need a separate
  call or a different API to read archived data. The tier 1 service MAY also
  offer an explicit call to rehydrate entities ahead of use (for example a
  whole case), so that later reads are fast.
- **DB-T1-81** Only the tier 1 service MAY read tier 2 for rehydration
  (DB-GEN-02). It MUST use a credential that can only read (DB-T2-08), limited
  to the prefixes the installation or satellite may read.
- **DB-T1-82** A rehydrated version MUST be stored exactly as it is held in
  tier 2, with its proofs (DB-T2-11) and in its original schema version. The
  tier 1 service MUST NOT upcast, re-sign or otherwise change it (DB-T1-49,
  interfaces.md IF-MIG-01).
- **DB-T1-83** The tier 1 service MUST verify the proofs of a version before it
  stores it as rehydrated (DB-T1-48), using the keys archived in tier 2 if they
  are no longer resolvable elsewhere (DB-T2-11). A version that fails
  verification MUST NOT be stored or returned, and the failure MUST be logged.
- **DB-T1-84** Rehydrating an entity MUST bring back its latest versions too
  (every head of the version chain, including conflicting versions,
  DB-TP-04), not only the version asked for. Otherwise tier 1 could not tell
  whether a write is based on the current version (interfaces.md IF-IL-04).
- **DB-T1-85** Rehydrated versions MUST be marked as such, with the time they
  were rehydrated, kept apart from their record time (DB-TP-10). They MUST NOT
  be queued for tier 2 again (DB-T1-11), since tier 2 already holds them.
  A new version written on top of a rehydrated one is an ordinary write and is
  queued as usual.
- **DB-T1-86** Rehydration MUST NOT extend a retention period (DB-DP-22).
  Rehydrated versions MUST be removed from tier 1 again after a configurable
  time without use, and in any case when the retention period of the data
  ends. Rehydration MUST NOT bring back data that has been erased or whose
  processing is restricted (DB-DP-12, DB-DP-13).
- **DB-T1-87** Reads that rehydrate MUST go through the same access control and
  access logging as any other read (DB-DP-31, DB-DP-32). Access to the
  version is decided before it is fetched from tier 2.
- **DB-T1-88** If tier 2 cannot be reached (DB-T1-10) or sync is turned off
  (DB-T1-15), a read of a version that is only in tier 2 MUST fail with an
  error that says the data is archived and not available right now, distinct
  from "not found".

## 4. Tier 2: RustFS (long-term storage)

- **DB-T2-01** Tier 2 MUST expose an S3-compatible API. Clients MUST use only
  standard S3 operations, so RustFS could be swapped for another S3 backend.
- **DB-T2-02** Tier 2 MUST be tuned for low cost per GB rather than low latency.
- **DB-T2-03** Tier 2 MUST support object versioning, and SHOULD support
  object lock (WORM) for data that must be kept immutable.
- **DB-T2-04** Tier 2 MUST protect data with erasure coding or replication so
  that it survives losing a disk or a node.
- **DB-T2-05** Tier 2 MUST support lifecycle rules for retention and deletion.
- **DB-T2-06** Objects MUST carry metadata for satellite ID, data type,
  creation time and schema version.
- **DB-T2-07** Archived data MUST be stored as JSON-LD (DB-LD-01), so it
  describes itself and can be read without tier 1. Whether objects hold single
  documents or batches (for example newline-delimited JSON-LD) is open (Q3).
- **DB-T2-10** The JSON-LD contexts that archived data references MUST also be
  archived in tier 2, so old data can still be interpreted after a context
  changes or its published location goes away.
- **DB-T2-11** Tier 2 MUST store signed documents with their proofs exactly as
  received (DB-T1-40), and MUST also archive the public keys and verification
  methods needed to verify them (DB-T1-47).
- **DB-T2-08** Access MUST be controlled per bucket or prefix with
  least-privilege credentials, one set per satellite and one per service.
- **DB-T2-09** Data at rest MUST be encrypted.

**Append-only log**

Tier 2 is an append-only log. It keeps every version of every entity exactly
as it was written, so every state a process has been in can be read back.

- **DB-T2-12** Tier 2 MUST be append-only. Each version (DB-TP-02) MUST be
  written as a new object, or as a new entry in a new batch object (Q3). Once
  written, an object MUST NOT be overwritten, changed or replaced. A change of
  state MUST be stored as a new version, never by updating an existing object.
- **DB-T2-13** An object key MUST be written once and never reused. A write to
  a key that already exists MUST NOT replace the object: if the content is the
  same, the write is a no-op (DB-T1-13); if it differs, it MUST be rejected and
  logged. Clients SHOULD enforce this with conditional writes
  (`If-None-Match: *`) where the backend supports them.
- **DB-T2-14** Every version that reaches tier 2 MUST be kept, including
  replaced versions, conflicting versions (DB-TP-04) and versions that end an
  entity (DB-TP-30). It MUST be possible to read the full, ordered history of
  any entity from tier 2 alone, without tier 1 or tier 3.
- **DB-T2-15** Satellite and service credentials (DB-T2-08) MUST allow only
  reading and writing new objects. They MUST NOT be able to delete objects or
  object versions, or change versioning, lifecycle or lock settings. With
  versioning on (DB-T2-03), an overwrite that gets past DB-T2-13 still leaves
  the earlier version in place.
- **DB-T2-16** Append-only does not override data protection (DB-TP-31). An
  object MAY be removed or anonymised only when its retention period ends
  (DB-DP-20, through lifecycle rules, DB-T2-05) or to carry out erasure or
  restriction (DB-DP-12). Removals MUST be done by a separate role used only
  for this, and each removal MUST be logged with what, when, why and on what
  legal basis, without keeping the removed data (Q11).
- **DB-T2-17** It MUST be possible to find a version in tier 2 by its version
  IRI, and the versions of an entity by its entity IRI, without scanning the
  whole store, so that tier 1 can rehydrate them (DB-T1-80). How object keys
  or an index are laid out for this depends on Q3.

## 5. Tier 3: Neo4j (knowledge graph)

- **DB-T3-01** Tier 3 holds a knowledge graph built from tier 1 and/or tier 2
  data.
- **DB-T3-02** The graph MUST be treated as derived data: it MUST be possible
  to rebuild it from tiers 1 and 2.
- **DB-T3-03** Every graph node and relationship MUST trace back to its source
  record or object (source tier, ID, version).
- **DB-T3-04** Graph updates MUST be incremental and idempotent.
- **DB-T3-05** The graph model (labels, relationship types, constraints,
  indexes) MUST be versioned and applied through migrations.
- **DB-T3-06** Neo4j edition and licensing (Community vs Enterprise) MUST be
  decided before production, since it affects clustering, backups and RBAC
  (see Q5).
- **DB-T3-07** JSON-LD MUST be ingested into Neo4j with the Neosemantics (n10s)
  plugin.
- **DB-T3-08** The n10s configuration (graph config, namespace prefixes,
  mappings) MUST be versioned together with the graph model (DB-T3-05).
- **DB-T3-09** Imported resources MUST keep their IRIs, so a graph node can be
  matched to its source document in tiers 1 and 2 (DB-T3-03) and exported again
  as linked data.
- **DB-T3-10** The chosen Neo4j version MUST be one that n10s supports, and
  n10s compatibility MUST be checked before every Neo4j upgrade.
- **DB-T3-11** The graph is not a source of signed data. Anything that needs
  proof of content or origin MUST be checked against the signed document in
  tier 1 or tier 2 (DB-T3-03).

**History (temporal provenance)**

- **DB-T3-12** The graph MUST keep the full history of every entity. Each
  version (DB-TP-02) MUST be stored as its own node, keyed by its version IRI,
  linked to its entity with `dcterms:isVersionOf` and to the version it
  replaces with `prov:wasRevisionOf`. Ingesting a new version MUST NOT
  overwrite or delete earlier versions.
- **DB-T3-13** The graph MUST answer queries both as recorded at a given time
  (record time, DB-TP-10) and as valid at a given time (valid time, DB-TP-20).
  The current state of an entity SHOULD be marked or indexed so that everyday
  queries don't have to walk the history.
- **DB-T3-14** Rebuilding the graph (DB-T3-02) MUST bring back the full
  history. Tier 1 MAY remove replaced versions only once they are archived in
  tier 2 (DB-T1-20), so every version stays available as a rebuild source.
- **DB-T3-15** The graph MAY record when it ingested a version, but MUST keep
  this apart from the version's record time.

## 6. Data flow (proposed)

```
[Services] --mimerklient (sign, REST)--> [Tier 1 service]
                                          |
[Satellite: Tier 1 Postgres] --outbox/sync--> [Tier 2 RustFS] --n10s ingest--> [Tier 3 Neo4j]
        ^                                           |
        +--- rehydration, reference data (opt.) ----+
```

All arrows carry JSON-LD documents. Documents are signed by mimerklient
before they are written to tier 1 (section 3.6) and keep their proofs on the
way to tier 2, and on the way back when they are rehydrated (section 3.8).

## 7. Open questions

- **Q1** What data types live in each tier? An initial data inventory is needed.
- **Q2** Does data flow only from satellites to the center, or also back out?
  If writes go both ways, how are conflicts resolved?
- **Q3** How should JSON-LD be packaged in tier 2: one document per object, or
  batched files (for example newline-delimited JSON-LD), with or without
  compression?
- **Q4** What are the latency, throughput, RPO and RTO targets per tier?
- **Q5** Neo4j Community or Enterprise? Does tier 3 run in the same cluster as tier 2?
- **Q6** Does tier 3 ingest from tier 2 only, or also directly from tier 1?
- **Q7** Do satellites keep their own backups locally, or always ship them to tier 2?
- **Q8** Which vocabularies do we reuse (for example schema.org, ELI for
  legislation, the EU Core Vocabularies), and where do we publish our own
  vocabulary and contexts?
- **Q9** When and how do we check again whether a native JSON-LD/RDF extension
  for PostgreSQL (pg_ripple, pgRDF or a later one) is mature enough to adopt?
- **Q10** Which data types hold personal data, and what are their legal bases
  and retention periods? This is part of the data inventory (Q1).
- **Q11** How are erasures recorded so they can be re-applied after a restore
  or graph rebuild (DB-DP-13) without keeping the erased data itself?
- **Q12** Which cryptosuite do we use: `eddsa-rdfc-2022` (Ed25519) or
  `ecdsa-rdfc-2019` with P-256, which more HSMs and qualified certificates
  support?
- **Q13** Who signs what: the person or organisation behind an action, the
  satellite as a system seal, or both? How are their keys and identities
  (verification methods) issued and published?
- **Q14** Which documents need a trusted timestamp, and from which provider?
- **Q15** Which documents must be legally binding, and does that require
  advanced or qualified electronic signatures (eIDAS) or strong customer
  authentication (PSD2) rather than a plain Data Integrity proof?
- **Q17** Which terms do we use for valid time (DB-TP-20): schema.org
  `validFrom`/`validThrough`, an OWL-Time interval, or terms of our own? Which
  data types have valid time? This is part of the data inventory (Q1).
- **Q18** When is the data model in rimfrost-datamodels re-defined in LinkML
  (DB-DM-01)? Do the Java classes then get generated from the LinkML schema,
  and does the LinkML schema live in rimfrost-datamodels or in a repository of
  its own?
- **Q19** Where does the fork of rimfrost-mimerklient live, and what is it
  called? Do we keep it in step with upstream and offer changes back, or let it
  diverge? Does the client keep using the models from rimfrost-datamodels, or
  the classes generated from the LinkML schema (DB-DM-02)?
