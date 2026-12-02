-- Banking Operations Copilot schema (synthetic data only)
CREATE EXTENSION IF NOT EXISTS vector;

-- ===== identity =====
CREATE TABLE users (
    id            BIGSERIAL PRIMARY KEY,
    username      VARCHAR(50)  NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    full_name     VARCHAR(120) NOT NULL,
    branch        VARCHAR(80)  NOT NULL,
    role          VARCHAR(20)  NOT NULL CHECK (role IN ('EMPLOYEE', 'SUPERVISOR')),
    enabled       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- ===== knowledge =====
CREATE TABLE documents (
    id              BIGSERIAL PRIMARY KEY,
    title           VARCHAR(255) NOT NULL,
    source_filename VARCHAR(255) NOT NULL,
    format          VARCHAR(20)  NOT NULL,
    content_hash    VARCHAR(64)  NOT NULL UNIQUE,
    doc_version     VARCHAR(40)  NOT NULL,
    page_count      INT          NOT NULL,
    chunk_count     INT          NOT NULL,
    ingested_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE document_chunks (
    id           BIGSERIAL PRIMARY KEY,
    document_id  BIGINT       NOT NULL REFERENCES documents (id) ON DELETE CASCADE,
    chunk_index  INT          NOT NULL,
    page_number  INT,
    section      VARCHAR(255),
    content      TEXT         NOT NULL,
    content_tsv  TSVECTOR GENERATED ALWAYS AS (to_tsvector('english', coalesce(section, '') || ' ' || content)) STORED,
    embedding    vector(768)  NOT NULL,
    suspicious   BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (document_id, chunk_index)
);
CREATE INDEX idx_chunks_tsv ON document_chunks USING GIN (content_tsv);
CREATE INDEX idx_chunks_embedding ON document_chunks USING hnsw (embedding vector_cosine_ops);

CREATE TABLE ingestion_runs (
    id           BIGSERIAL PRIMARY KEY,
    run_id       VARCHAR(64)  NOT NULL,
    filename     VARCHAR(255) NOT NULL,
    document_id  BIGINT REFERENCES documents (id) ON DELETE SET NULL,
    status       VARCHAR(20)  NOT NULL,
    stages       TEXT         NOT NULL,
    message      TEXT,
    started_at   TIMESTAMPTZ  NOT NULL,
    finished_at  TIMESTAMPTZ
);

-- ===== service requests & approval =====
CREATE TABLE service_requests (
    id                BIGSERIAL PRIMARY KEY,
    reference         VARCHAR(20)  UNIQUE,
    category          VARCHAR(40)  NOT NULL,
    title             VARCHAR(200) NOT NULL,
    details           TEXT         NOT NULL,
    requester_id      BIGINT       NOT NULL REFERENCES users (id),
    status            VARCHAR(30)  NOT NULL,
    copilot_run_id    VARCHAR(64),
    created_at        TIMESTAMPTZ  NOT NULL,
    updated_at        TIMESTAMPTZ  NOT NULL,
    submitted_at      TIMESTAMPTZ,
    decided_by_id     BIGINT REFERENCES users (id),
    decision          VARCHAR(30),
    decision_reason   TEXT,
    decided_at        TIMESTAMPTZ,
    executed_at       TIMESTAMPTZ,
    execution_outcome TEXT,
    version           BIGINT       NOT NULL DEFAULT 0
);
CREATE INDEX idx_requests_status ON service_requests (status);
CREATE INDEX idx_requests_requester ON service_requests (requester_id);

CREATE TABLE request_history (
    id          BIGSERIAL PRIMARY KEY,
    request_id  BIGINT      NOT NULL REFERENCES service_requests (id) ON DELETE CASCADE,
    actor_id    BIGINT      NOT NULL REFERENCES users (id),
    action      VARCHAR(40) NOT NULL,
    from_status VARCHAR(30),
    to_status   VARCHAR(30),
    changes     TEXT,
    comment     TEXT,
    created_at  TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_history_request ON request_history (request_id);

-- One execution per request, enforced by the database as a last line of defence.
CREATE TABLE execution_records (
    id               BIGSERIAL PRIMARY KEY,
    request_id       BIGINT       NOT NULL UNIQUE REFERENCES service_requests (id),
    executed_by_id   BIGINT       NOT NULL REFERENCES users (id),
    simulated_ref    VARCHAR(40)  NOT NULL,
    outcome          TEXT         NOT NULL,
    executed_at      TIMESTAMPTZ  NOT NULL
);

-- ===== audit & observability =====
CREATE TABLE audit_events (
    id          BIGSERIAL PRIMARY KEY,
    run_id      VARCHAR(64),
    actor       VARCHAR(50)  NOT NULL,
    action      VARCHAR(60)  NOT NULL,
    entity_type VARCHAR(40),
    entity_id   VARCHAR(40),
    details     TEXT,
    created_at  TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_audit_entity ON audit_events (entity_type, entity_id);
CREATE INDEX idx_audit_run ON audit_events (run_id);

CREATE TABLE ai_usage (
    id                 BIGSERIAL PRIMARY KEY,
    run_id             VARCHAR(64)   NOT NULL,
    username           VARCHAR(50),
    component          VARCHAR(60)   NOT NULL,
    model              VARCHAR(80)   NOT NULL,
    prompt_tokens      INT           NOT NULL,
    completion_tokens  INT           NOT NULL,
    total_tokens       INT           NOT NULL,
    estimated_cost_usd NUMERIC(12, 6) NOT NULL,
    latency_ms         BIGINT        NOT NULL,
    success            BOOLEAN       NOT NULL,
    created_at         TIMESTAMPTZ   NOT NULL
);
CREATE INDEX idx_ai_usage_run ON ai_usage (run_id);

CREATE TABLE copilot_interactions (
    id                 BIGSERIAL PRIMARY KEY,
    run_id             VARCHAR(64)   NOT NULL UNIQUE,
    username           VARCHAR(50)   NOT NULL,
    question           TEXT          NOT NULL,
    answer             TEXT,
    refused            BOOLEAN       NOT NULL,
    refusal_reason     TEXT,
    mode               VARCHAR(20)   NOT NULL,
    citations          TEXT,
    total_tokens       INT           NOT NULL,
    estimated_cost_usd NUMERIC(12, 6) NOT NULL,
    latency_ms         BIGINT        NOT NULL,
    created_at         TIMESTAMPTZ   NOT NULL
);
CREATE INDEX idx_interactions_user ON copilot_interactions (username);
