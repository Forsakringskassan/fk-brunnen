-- fk-bifrost, release R1 (docs/modules/fk-bifrost.md section 6).

-- A stored JSON-LD document version. Rows are never changed or removed
-- through the service (T1S-WR-03, DB-T1-49).
CREATE TABLE document_version (
    delivery_id        uuid        NOT NULL,
    version_iri        text        NOT NULL,
    entity_iri         text        NOT NULL,
    types              text[]      NOT NULL DEFAULT '{}',
    context_version    text        NOT NULL,
    revision_of        text[]      NOT NULL DEFAULT '{}',
    generated_at       timestamptz NOT NULL,
    accepted_at        timestamptz NOT NULL,
    correlation_key    text        NOT NULL,
    owner_client_id    text        NOT NULL,
    producent          text        NOT NULL,
    publicerare        text        NOT NULL,
    breadcrumb_id      text        NOT NULL,
    client_version     text,
    datamodels_version text,
    document           jsonb       NOT NULL,
    CONSTRAINT pk_document_version PRIMARY KEY (delivery_id),
    CONSTRAINT uq_document_version_version_iri UNIQUE (version_iri)
);

CREATE INDEX ix_document_version_entity_iri ON document_version (entity_iri);
CREATE INDEX ix_document_version_types ON document_version USING gin (types);
CREATE INDEX ix_document_version_context_version ON document_version (context_version);
CREATE INDEX ix_document_version_generated_at ON document_version (generated_at);
CREATE INDEX ix_document_version_correlation
    ON document_version (owner_client_id, correlation_key, accepted_at, delivery_id);

-- The current version of each entity (IF-IL-04).
CREATE TABLE entity_head (
    entity_iri  text NOT NULL,
    version_iri text NOT NULL,
    CONSTRAINT pk_entity_head PRIMARY KEY (entity_iri),
    CONSTRAINT fk_entity_head_version FOREIGN KEY (version_iri)
        REFERENCES document_version (version_iri)
);

-- Results of earlier writes, so retries are answered without a duplicate (DB-T1-65).
CREATE TABLE idempotency_record (
    owner_client_id text        NOT NULL,
    idempotency_key text        NOT NULL,
    request_hash    bytea       NOT NULL,
    delivery_id     uuid        NOT NULL,
    created_at      timestamptz NOT NULL,
    CONSTRAINT pk_idempotency_record PRIMARY KEY (owner_client_id, idempotency_key),
    CONSTRAINT fk_idempotency_record_delivery FOREIGN KEY (delivery_id)
        REFERENCES document_version (delivery_id)
);

CREATE INDEX ix_idempotency_record_created_at ON idempotency_record (created_at);

-- Access log for personal data (DB-DP-31). Basic in R1: tamper protection
-- and retention are needed before production (T1S-DM-01).
CREATE TABLE access_log (
    id            bigint GENERATED ALWAYS AS IDENTITY,
    at            timestamptz NOT NULL,
    client_id     text,
    avsandare     text,
    kortnr        text,
    breadcrumb_id text,
    action        text        NOT NULL,
    delivery_ids  uuid[]      NOT NULL DEFAULT '{}',
    outcome       text        NOT NULL,
    CONSTRAINT pk_access_log PRIMARY KEY (id),
    CONSTRAINT ck_access_log_action CHECK (action IN ('write', 'read', 'list')),
    CONSTRAINT ck_access_log_outcome CHECK (outcome IN ('allowed', 'refused', 'error'))
);

CREATE INDEX ix_access_log_at ON access_log (at);

-- Append-only tables (T1S-WR-03, T1S-DM-01). The triggers hold even for the
-- table owner. Deployments SHOULD in addition run the service as a database
-- user without UPDATE, DELETE or TRUNCATE rights on these tables.
CREATE FUNCTION reject_change() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    RAISE EXCEPTION 'table % is append-only', TG_TABLE_NAME
        USING ERRCODE = 'insufficient_privilege';
END;
$$;

CREATE TRIGGER document_version_append_only
    BEFORE UPDATE OR DELETE ON document_version
    FOR EACH ROW EXECUTE FUNCTION reject_change();
CREATE TRIGGER document_version_no_truncate
    BEFORE TRUNCATE ON document_version
    FOR EACH STATEMENT EXECUTE FUNCTION reject_change();

CREATE TRIGGER access_log_append_only
    BEFORE UPDATE OR DELETE ON access_log
    FOR EACH ROW EXECUTE FUNCTION reject_change();
CREATE TRIGGER access_log_no_truncate
    BEFORE TRUNCATE ON access_log
    FOR EACH STATEMENT EXECUTE FUNCTION reject_change();
