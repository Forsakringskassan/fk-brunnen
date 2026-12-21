# Database Requirements

Status: Draft
Last updated: 2026-12-21

The key words MUST, SHOULD and MAY are used as in RFC 2119.

## 1. Overview

fk-brunnen stores data in three tiers, each backed by its own database:

| Tier | Technology | Role | Data characteristics |
|------|------------|------|----------------------|
| 1 | PostgreSQL | Operational store | Hot, transactional, low latency |
| 2 | RustFS (S3-compatible) | Long-term storage | Cold, large volume, low cost per GB |
| 3 | Neo4j | Knowledge graph | Relationships and derived knowledge |

Tier 1 is packaged as a standalone module so it can run as a **satellite**: an
installation in its own OpenShift cluster, apart from tiers 2 and 3, close to
the users who need fast operations or local distribution.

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

## 3. Tier 1: PostgreSQL (operational)

### 3.1 Packaging and deployment

- **DB-T1-01** Tier 1 MUST be its own installable module (its own Helm chart
  and/or operator bundle) with no install-time dependency on tier 2 or tier 3.
- **DB-T1-02** The module MUST install into an OpenShift cluster that has no
  tier 2 or tier 3 components.
- **DB-T1-03** The module MUST hold the Postgres instance, its schema
  migrations, and any service that syncs with tier 2.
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

### 3.4 Availability and recovery

- **DB-T1-30** Tier 1 MUST support a high-availability setup (primary plus at
  least one replica) with automatic failover.
- **DB-T1-31** Tier 1 MUST support point-in-time recovery. Backups SHOULD go to
  S3-compatible storage, either the satellite's own or tier 2.
- **DB-T1-32** RPO/RTO targets: TBD (see Q4).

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
- **DB-T2-07** Archived data MUST be stored in a documented, self-describing
  format (see Q3), so it can be read without tier 1.
- **DB-T2-08** Access MUST be controlled per bucket or prefix with
  least-privilege credentials, one set per satellite and one per service.
- **DB-T2-09** Data at rest MUST be encrypted.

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

## 6. Data flow (proposed)

```
[Satellite: Tier 1 Postgres] --outbox/sync--> [Tier 2 RustFS] --ingest--> [Tier 3 Neo4j]
        ^                                           |
        +------- reference data (optional) ---------+
```

## 7. Open questions

- **Q1** What data types live in each tier? An initial data inventory is needed.
- **Q2** Does data flow only from satellites to the center, or also back out?
  If writes go both ways, how are conflicts resolved?
- **Q3** Which archive format for tier 2 (Parquet, JSON Lines, Avro, raw files)?
- **Q4** What are the latency, throughput, RPO and RTO targets per tier?
- **Q5** Neo4j Community or Enterprise? Does tier 3 run in the same cluster as tier 2?
- **Q6** Does tier 3 ingest from tier 2 only, or also directly from tier 1?
- **Q7** Do satellites keep their own backups locally, or always ship them to tier 2?
- **Q8** Are there data residency or regulatory requirements (GDPR, retention
  laws) that limit where each tier can run?
