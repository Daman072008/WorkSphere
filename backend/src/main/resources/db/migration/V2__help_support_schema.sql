-- ==============================================================================
-- WorkSphere Employee Help & Support Center — Flyway Migration V2
-- Adds help_requests, help_sessions, help_messages, help_attachments, help_ratings
-- with proper foreign keys and indexes referencing existing users & projects.
-- ==============================================================================

CREATE TABLE IF NOT EXISTS help_requests (
    id                      BIGSERIAL PRIMARY KEY,
    title                   VARCHAR(180) NOT NULL,
    project_id              BIGINT REFERENCES projects(id) ON DELETE SET NULL,
    requester_id            BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    category                VARCHAR(30) NOT NULL
                            CHECK (category IN (
                                'TECHNICAL_ISSUE',
                                'CODING_HELP',
                                'PROJECT_RELATED_ISSUE',
                                'DATABASE_ISSUE',
                                'FRONTEND_ISSUE',
                                'BACKEND_ISSUE',
                                'OTHER'
                            )),
    description             TEXT NOT NULL,
    priority                VARCHAR(20) NOT NULL DEFAULT 'MEDIUM'
                            CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH')),
    status                  VARCHAR(20) NOT NULL DEFAULT 'OPEN'
                            CHECK (status IN ('OPEN', 'IN_PROGRESS', 'RESOLVED', 'CLOSED')),
    preferred_contact       VARCHAR(15) NOT NULL DEFAULT 'CHAT'
                            CHECK (preferred_contact IN ('CHAT', 'PHONE')),
    share_phone             BOOLEAN NOT NULL DEFAULT FALSE,
    resolution_suggested    BOOLEAN NOT NULL DEFAULT FALSE,
    resolution_note         TEXT,
    resolved_at             TIMESTAMPTZ,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS help_sessions (
    id              BIGSERIAL PRIMARY KEY,
    request_id      BIGINT NOT NULL UNIQUE REFERENCES help_requests(id) ON DELETE CASCADE,
    helper_id       BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    status          VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
                    CHECK (status IN ('ACTIVE', 'COMPLETED')),
    accepted_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    completed_at    TIMESTAMPTZ
);

CREATE TABLE IF NOT EXISTS help_messages (
    id                  BIGSERIAL PRIMARY KEY,
    request_id          BIGINT NOT NULL REFERENCES help_requests(id) ON DELETE CASCADE,
    sender_id           BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    body                TEXT NOT NULL,
    read_by_requester   BOOLEAN NOT NULL DEFAULT FALSE,
    read_by_helper      BOOLEAN NOT NULL DEFAULT FALSE,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS help_attachments (
    id              BIGSERIAL PRIMARY KEY,
    request_id      BIGINT NOT NULL REFERENCES help_requests(id) ON DELETE CASCADE,
    message_id      BIGINT REFERENCES help_messages(id) ON DELETE CASCADE,
    uploaded_by_id  BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    file_name       VARCHAR(255) NOT NULL,
    content_type    VARCHAR(100) NOT NULL,
    file_size       BIGINT NOT NULL,
    data_url        TEXT NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS help_ratings (
    id                      BIGSERIAL PRIMARY KEY,
    session_id              BIGINT NOT NULL UNIQUE REFERENCES help_sessions(id) ON DELETE CASCADE,
    request_id              BIGINT NOT NULL REFERENCES help_requests(id) ON DELETE CASCADE,
    requester_id            BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    helper_id               BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    overall_rating          INTEGER NOT NULL CHECK (overall_rating BETWEEN 1 AND 5),
    communication_rating    INTEGER NOT NULL CHECK (communication_rating BETWEEN 1 AND 5),
    problem_solving_rating  INTEGER NOT NULL CHECK (problem_solving_rating BETWEEN 1 AND 5),
    review                  TEXT NOT NULL,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Indexes for fast filtering, pagination, unread checks, and rating lookups
CREATE INDEX IF NOT EXISTS idx_help_requests_status ON help_requests(status);
CREATE INDEX IF NOT EXISTS idx_help_requests_category ON help_requests(category);
CREATE INDEX IF NOT EXISTS idx_help_requests_priority ON help_requests(priority);
CREATE INDEX IF NOT EXISTS idx_help_requests_requester ON help_requests(requester_id);
CREATE INDEX IF NOT EXISTS idx_help_requests_project ON help_requests(project_id);
CREATE INDEX IF NOT EXISTS idx_help_requests_created ON help_requests(created_at DESC);
CREATE INDEX IF NOT EXISTS idx_help_sessions_helper ON help_sessions(helper_id);
CREATE INDEX IF NOT EXISTS idx_help_messages_request ON help_messages(request_id, id);
CREATE INDEX IF NOT EXISTS idx_help_attachments_request ON help_attachments(request_id);
CREATE INDEX IF NOT EXISTS idx_help_attachments_message ON help_attachments(message_id);
CREATE INDEX IF NOT EXISTS idx_help_ratings_helper ON help_ratings(helper_id);
