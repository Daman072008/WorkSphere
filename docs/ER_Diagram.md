# WorkSphere — Entity-Relationship (ER) Diagram

This ER diagram reflects the **actual PostgreSQL database schema** managed by Flyway migrations in this repository:

- [`backend/src/main/resources/db/migration/V1__init_schema.sql`](../backend/src/main/resources/db/migration/V1__init_schema.sql) (Core schema: 8 tables)
- [`backend/src/main/resources/db/migration/V2__help_support_schema.sql`](../backend/src/main/resources/db/migration/V2__help_support_schema.sql) (Employee Help & Support Center: 5 tables)

All 13 tables, columns, primary keys (`PK`), foreign keys (`FK`), unique constraints (`UK`), and cardinalities match the SQL migrations and JPA entities in `backend/src/main/java/com/worksphere/entity/`.

## Mermaid ER Diagram

```mermaid
erDiagram
    roles {
        BIGSERIAL id PK
        VARCHAR_20 name UK "NOT NULL (ADMIN, MANAGER, EMPLOYEE)"
    }

    users {
        BIGSERIAL id PK
        VARCHAR_120 name "NOT NULL"
        VARCHAR_180 email UK "NOT NULL"
        VARCHAR_255 password_hash "NOT NULL"
        BIGINT role_id FK "NOT NULL -> roles.id"
        VARCHAR_120 job_title "NOT NULL DEFAULT 'Member'"
        VARCHAR_40 phone "NULL"
        TEXT bio "NULL"
        VARCHAR_20 avatar_color "NOT NULL DEFAULT '#0d9488'"
        TEXT photo "NULL"
        BOOLEAN active "NOT NULL DEFAULT TRUE"
        TIMESTAMPTZ created_at "NOT NULL DEFAULT NOW()"
        TIMESTAMPTZ updated_at "NOT NULL DEFAULT NOW()"
    }

    teams {
        BIGSERIAL id PK
        VARCHAR_120 name "NOT NULL"
        TEXT description "NULL"
        BIGINT manager_id FK "NULL -> users.id (ON DELETE SET NULL)"
        TIMESTAMPTZ created_at "NOT NULL DEFAULT NOW()"
        TIMESTAMPTZ updated_at "NOT NULL DEFAULT NOW()"
    }

    team_members {
        BIGINT team_id PK,FK "NOT NULL -> teams.id (ON DELETE CASCADE)"
        BIGINT user_id PK,FK "NOT NULL -> users.id (ON DELETE CASCADE)"
    }

    projects {
        BIGSERIAL id PK
        VARCHAR_150 name "NOT NULL"
        TEXT description "NOT NULL"
        VARCHAR_20 status "NOT NULL DEFAULT 'ACTIVE'"
        INTEGER progress "NOT NULL DEFAULT 0 (0..100)"
        DATE start_date "NOT NULL"
        DATE deadline "NOT NULL"
        BIGINT manager_id FK "NULL -> users.id (ON DELETE SET NULL)"
        BIGINT team_id FK "NULL -> teams.id (ON DELETE SET NULL)"
        TIMESTAMPTZ created_at "NOT NULL DEFAULT NOW()"
        TIMESTAMPTZ updated_at "NOT NULL DEFAULT NOW()"
    }

    project_members {
        BIGINT project_id PK,FK "NOT NULL -> projects.id (ON DELETE CASCADE)"
        BIGINT user_id PK,FK "NOT NULL -> users.id (ON DELETE CASCADE)"
    }

    tasks {
        BIGSERIAL id PK
        VARCHAR_180 title "NOT NULL"
        TEXT description "NOT NULL"
        VARCHAR_20 priority "NOT NULL DEFAULT 'MEDIUM'"
        VARCHAR_20 status "NOT NULL DEFAULT 'TO_DO'"
        DATE due_date "NOT NULL"
        BIGINT assignee_id FK "NULL -> users.id (ON DELETE SET NULL)"
        BIGINT project_id FK "NULL -> projects.id (ON DELETE SET NULL)"
        BIGINT created_by_id FK "NULL -> users.id (ON DELETE SET NULL)"
        TIMESTAMPTZ created_at "NOT NULL DEFAULT NOW()"
        TIMESTAMPTZ updated_at "NOT NULL DEFAULT NOW()"
    }

    performance_reviews {
        BIGSERIAL id PK
        BIGINT employee_id FK "NOT NULL -> users.id (ON DELETE CASCADE)"
        BIGINT reviewer_id FK "NOT NULL -> users.id (ON DELETE CASCADE)"
        VARCHAR_25 review_type "NOT NULL (MANAGER_REVIEW, SELF_ASSESSMENT)"
        INTEGER task_completion_rating "NOT NULL (1..5)"
        INTEGER work_quality_rating "NOT NULL (1..5)"
        INTEGER communication_rating "NOT NULL (1..5)"
        INTEGER teamwork_rating "NOT NULL (1..5)"
        INTEGER deadline_management_rating "NOT NULL (1..5)"
        NUMERIC_3_2 overall_rating "NOT NULL (1..5)"
        VARCHAR_50 category "NOT NULL DEFAULT 'Overall'"
        TEXT feedback "NOT NULL"
        DATE review_date "NOT NULL DEFAULT CURRENT_DATE"
        TIMESTAMPTZ created_at "NOT NULL DEFAULT NOW()"
        TIMESTAMPTZ updated_at "NOT NULL DEFAULT NOW()"
    }

    help_requests {
        BIGSERIAL id PK
        VARCHAR_180 title "NOT NULL"
        BIGINT project_id FK "NULL -> projects.id (ON DELETE SET NULL)"
        BIGINT requester_id FK "NOT NULL -> users.id (ON DELETE CASCADE)"
        VARCHAR_30 category "NOT NULL"
        TEXT description "NOT NULL"
        VARCHAR_20 priority "NOT NULL DEFAULT 'MEDIUM'"
        VARCHAR_20 status "NOT NULL DEFAULT 'OPEN'"
        VARCHAR_15 preferred_contact "NOT NULL DEFAULT 'CHAT'"
        BOOLEAN share_phone "NOT NULL DEFAULT FALSE"
        BOOLEAN resolution_suggested "NOT NULL DEFAULT FALSE"
        TEXT resolution_note "NULL"
        TIMESTAMPTZ resolved_at "NULL"
        TIMESTAMPTZ created_at "NOT NULL DEFAULT NOW()"
        TIMESTAMPTZ updated_at "NOT NULL DEFAULT NOW()"
    }

    help_sessions {
        BIGSERIAL id PK
        BIGINT request_id FK,UK "NOT NULL -> help_requests.id (ON DELETE CASCADE)"
        BIGINT helper_id FK "NOT NULL -> users.id (ON DELETE CASCADE)"
        VARCHAR_20 status "NOT NULL DEFAULT 'ACTIVE'"
        TIMESTAMPTZ accepted_at "NOT NULL DEFAULT NOW()"
        TIMESTAMPTZ completed_at "NULL"
    }

    help_messages {
        BIGSERIAL id PK
        BIGINT request_id FK "NOT NULL -> help_requests.id (ON DELETE CASCADE)"
        BIGINT sender_id FK "NOT NULL -> users.id (ON DELETE CASCADE)"
        TEXT body "NOT NULL"
        BOOLEAN read_by_requester "NOT NULL DEFAULT FALSE"
        BOOLEAN read_by_helper "NOT NULL DEFAULT FALSE"
        TIMESTAMPTZ created_at "NOT NULL DEFAULT NOW()"
    }

    help_attachments {
        BIGSERIAL id PK
        BIGINT request_id FK "NOT NULL -> help_requests.id (ON DELETE CASCADE)"
        BIGINT message_id FK "NULL -> help_messages.id (ON DELETE CASCADE)"
        BIGINT uploaded_by_id FK "NOT NULL -> users.id (ON DELETE CASCADE)"
        VARCHAR_255 file_name "NOT NULL"
        VARCHAR_100 content_type "NOT NULL"
        BIGINT file_size "NOT NULL"
        TEXT data_url "NOT NULL"
        TIMESTAMPTZ created_at "NOT NULL DEFAULT NOW()"
    }

    help_ratings {
        BIGSERIAL id PK
        BIGINT session_id FK,UK "NOT NULL -> help_sessions.id (ON DELETE CASCADE)"
        BIGINT request_id FK "NOT NULL -> help_requests.id (ON DELETE CASCADE)"
        BIGINT requester_id FK "NOT NULL -> users.id (ON DELETE CASCADE)"
        BIGINT helper_id FK "NOT NULL -> users.id (ON DELETE CASCADE)"
        INTEGER overall_rating "NOT NULL (1..5)"
        INTEGER communication_rating "NOT NULL (1..5)"
        INTEGER problem_solving_rating "NOT NULL (1..5)"
        TEXT review "NOT NULL"
        TIMESTAMPTZ created_at "NOT NULL DEFAULT NOW()"
    }

    %% Core Identity & Access
    roles ||--o{ users : "assigned_to (role_id)"

    %% Team Relationships
    users |o--o{ teams : "manages (manager_id)"
    teams ||--o{ team_members : "contains (team_id)"
    users ||--o{ team_members : "belongs_to (user_id)"

    %% Project Relationships
    users |o--o{ projects : "leads (manager_id)"
    teams |o--o{ projects : "owns (team_id)"
    projects ||--o{ project_members : "includes (project_id)"
    users ||--o{ project_members : "participates_in (user_id)"

    %% Task Relationships
    projects |o--o{ tasks : "groups (project_id)"
    users |o--o{ tasks : "assigned (assignee_id)"
    users |o--o{ tasks : "created (created_by_id)"

    %% Performance Review Relationships
    users ||--o{ performance_reviews : "reviewed_employee (employee_id)"
    users ||--o{ performance_reviews : "author_reviewer (reviewer_id)"

    %% Employee Help & Support Relationships
    projects |o--o{ help_requests : "related_project (project_id)"
    users ||--o{ help_requests : "requested_by (requester_id)"
    help_requests ||--o| help_sessions : "has_session (request_id UNIQUE)"
    users ||--o{ help_sessions : "helped_by (helper_id)"
    help_requests ||--o{ help_messages : "contains_messages (request_id)"
    users ||--o{ help_messages : "sent_by (sender_id)"
    help_requests ||--o{ help_attachments : "has_attachments (request_id)"
    help_messages |o--o{ help_attachments : "message_attachment (message_id)"
    users ||--o{ help_attachments : "uploaded_by (uploaded_by_id)"
    help_sessions ||--o| help_ratings : "rated_by (session_id UNIQUE)"
    help_requests ||--o{ help_ratings : "rating_for_request (request_id)"
    users ||--o{ help_ratings : "rating_author (requester_id)"
    users ||--o{ help_ratings : "rated_helper (helper_id)"
```

## Explanation of Relationships

- **Core Identity (`roles` → `users`):** Every user has exactly one role (`ADMIN`, `MANAGER`, or `EMPLOYEE`). Only these 3 roles are seeded in `V1__init_schema.sql`.
- **Teams (`teams`, `team_members`, `users`):** A team may have one optional manager (`manager_id`, `ON DELETE SET NULL`). Many-to-many team membership is stored in `team_members` with composite primary key `(team_id, user_id)` to prevent duplicate memberships.
- **Projects (`projects`, `project_members`, `teams`, `users`):** A project may be led by a manager (`manager_id`) and optionally linked to a team (`team_id`). Project membership is stored in `project_members` with composite primary key `(project_id, user_id)`.
- **Tasks (`tasks`, `projects`, `users`):** A task can optionally belong to a project (`project_id`, preserved as `NULL` / `"General"` if detached), be assigned to a user (`assignee_id`), and track its creator (`created_by_id`). All three foreign keys use `ON DELETE SET NULL` so task history survives entity deletion.
- **Performance Reviews (`performance_reviews`, `users`):** Tracks both `MANAGER_REVIEW` and `SELF_ASSESSMENT` records linking `employee_id` and `reviewer_id` to `users`, with 5 criterion ratings (`1..5`) and a calculated `overall_rating`.
- **Help & Support (`help_requests`, `help_sessions`, `help_messages`, `help_attachments`, `help_ratings`):**
  - Each `help_request` belongs to one `requester_id` and optionally links to a `project_id`.
  - Each `help_request` can have at most **one** primary `help_session` (`request_id UNIQUE`), assigning a single `helper_id`.
  - `help_messages` store persisted chat messages for a request with separate `read_by_requester` and `read_by_helper` flags.
  - `help_attachments` attach files to either a request (`message_id IS NULL`) or a specific chat message (`message_id IS NOT NULL`).
  - Each `help_session` can have at most **one** `help_rating` (`session_id UNIQUE`), linking requester, helper, and request, with independent 1–5 ratings for overall experience, communication, and problem solving.

## Notes on Mermaid Type Formatting

Because Mermaid ER diagram syntax does not allow parentheses inside attribute data types, PostgreSQL types such as `VARCHAR(120)` and `NUMERIC(3, 2)` are written as `VARCHAR_120` and `NUMERIC_3_2`. See [`docs/DATABASE_SCHEMA.md`](./DATABASE_SCHEMA.md) for exact SQL column definitions, `CHECK` constraints, and indexes.
