-- ==============================================================================
-- WorkSphere PostgreSQL Schema (Supabase Ready) — Flyway Migration V1
-- Only system roles (ADMIN, MANAGER, EMPLOYEE) are seeded; zero dummy user data.
-- ==============================================================================

CREATE TABLE IF NOT EXISTS roles (
    id          BIGSERIAL PRIMARY KEY,
    name        VARCHAR(20) NOT NULL UNIQUE
);

INSERT INTO roles (name) VALUES ('ADMIN'), ('MANAGER'), ('EMPLOYEE')
ON CONFLICT (name) DO NOTHING;

CREATE TABLE IF NOT EXISTS users (
    id              BIGSERIAL PRIMARY KEY,
    name            VARCHAR(120) NOT NULL,
    email           VARCHAR(180) NOT NULL UNIQUE,
    password_hash   VARCHAR(255) NOT NULL,
    role_id         BIGINT NOT NULL REFERENCES roles(id),
    job_title       VARCHAR(120) NOT NULL DEFAULT 'Member',
    phone           VARCHAR(40),
    bio             TEXT,
    avatar_color    VARCHAR(20) NOT NULL DEFAULT '#0d9488',
    photo           TEXT,
    active          BOOLEAN NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS teams (
    id              BIGSERIAL PRIMARY KEY,
    name            VARCHAR(120) NOT NULL,
    description     TEXT,
    manager_id      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS team_members (
    team_id         BIGINT NOT NULL REFERENCES teams(id) ON DELETE CASCADE,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    PRIMARY KEY (team_id, user_id)
);

CREATE TABLE IF NOT EXISTS projects (
    id              BIGSERIAL PRIMARY KEY,
    name            VARCHAR(150) NOT NULL,
    description     TEXT NOT NULL,
    status          VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
                    CHECK (status IN ('ACTIVE', 'IN_REVIEW', 'ON_HOLD', 'COMPLETED')),
    progress        INTEGER NOT NULL DEFAULT 0
                    CHECK (progress >= 0 AND progress <= 100),
    start_date      DATE NOT NULL,
    deadline        DATE NOT NULL,
    manager_id      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    team_id         BIGINT REFERENCES teams(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS project_members (
    project_id      BIGINT NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    PRIMARY KEY (project_id, user_id)
);

CREATE TABLE IF NOT EXISTS tasks (
    id              BIGSERIAL PRIMARY KEY,
    title           VARCHAR(180) NOT NULL,
    description     TEXT NOT NULL,
    priority        VARCHAR(20) NOT NULL DEFAULT 'MEDIUM'
                    CHECK (priority IN ('HIGH', 'MEDIUM', 'LOW')),
    status          VARCHAR(20) NOT NULL DEFAULT 'TO_DO'
                    CHECK (status IN ('TO_DO', 'IN_PROGRESS', 'DONE')),
    due_date        DATE NOT NULL,
    assignee_id     BIGINT REFERENCES users(id) ON DELETE SET NULL,
    project_id      BIGINT REFERENCES projects(id) ON DELETE SET NULL,
    created_by_id   BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS performance_reviews (
    id                          BIGSERIAL PRIMARY KEY,
    employee_id                 BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    reviewer_id                 BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    review_type                 VARCHAR(25) NOT NULL
                                CHECK (review_type IN ('MANAGER_REVIEW', 'SELF_ASSESSMENT')),
    task_completion_rating      INTEGER NOT NULL CHECK (task_completion_rating BETWEEN 1 AND 5),
    work_quality_rating         INTEGER NOT NULL CHECK (work_quality_rating BETWEEN 1 AND 5),
    communication_rating        INTEGER NOT NULL CHECK (communication_rating BETWEEN 1 AND 5),
    teamwork_rating             INTEGER NOT NULL CHECK (teamwork_rating BETWEEN 1 AND 5),
    deadline_management_rating  INTEGER NOT NULL CHECK (deadline_management_rating BETWEEN 1 AND 5),
    overall_rating              NUMERIC(3, 2) NOT NULL CHECK (overall_rating >= 1 AND overall_rating <= 5),
    category                    VARCHAR(50) NOT NULL DEFAULT 'Overall',
    feedback                    TEXT NOT NULL,
    review_date                 DATE NOT NULL DEFAULT CURRENT_DATE,
    created_at                  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at                  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Helpful Indexes
CREATE INDEX IF NOT EXISTS idx_users_role ON users(role_id);
CREATE INDEX IF NOT EXISTS idx_projects_manager ON projects(manager_id);
CREATE INDEX IF NOT EXISTS idx_projects_status ON projects(status);
CREATE INDEX IF NOT EXISTS idx_tasks_status ON tasks(status);
CREATE INDEX IF NOT EXISTS idx_tasks_assignee ON tasks(assignee_id);
CREATE INDEX IF NOT EXISTS idx_tasks_project ON tasks(project_id);
CREATE INDEX IF NOT EXISTS idx_reviews_employee ON performance_reviews(employee_id);
CREATE INDEX IF NOT EXISTS idx_reviews_reviewer ON performance_reviews(reviewer_id);
