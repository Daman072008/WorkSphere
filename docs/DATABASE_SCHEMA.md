# WorkSphere — Database Schema Reference

This document describes the complete PostgreSQL database schema used by WorkSphere, derived directly from the Flyway migrations:

- **V1:** [`backend/src/main/resources/db/migration/V1__init_schema.sql`](../backend/src/main/resources/db/migration/V1__init_schema.sql)
- **V2:** [`backend/src/main/resources/db/migration/V2__help_support_schema.sql`](../backend/src/main/resources/db/migration/V2__help_support_schema.sql)

In production (`prod` profile), Flyway manages schema creation and Hibernate runs with `spring.jpa.hibernate.ddl-auto=validate`. In automated tests (`test` profile), H2 runs in PostgreSQL compatibility mode with `ddl-auto=create-drop`.

---

## Table Overview

| # | Table | Migration | Purpose | JPA Entity |
|---|---|---|---|---|
| 1 | `roles` | V1 | System roles (`ADMIN`, `MANAGER`, `EMPLOYEE`) | `Role` |
| 2 | `users` | V1 | Registered accounts, profile fields, avatar/photo | `User` |
| 3 | `teams` | V1 | Organizational teams and assigned manager | `Team` |
| 4 | `team_members` | V1 | Many-to-many join between `teams` and `users` | Mapped via `Team.members` |
| 5 | `projects` | V1 | Projects, status, progress, timeline, lead/team | `Project` |
| 6 | `project_members` | V1 | Many-to-many join between `projects` and `users` | Mapped via `Project.members` |
| 7 | `tasks` | V1 | Kanban tasks, priority, status, due date, assignee | `Task` |
| 8 | `performance_reviews` | V1 | Manager reviews and employee self-assessments | `PerformanceReview` |
| 9 | `help_requests` | V2 | Employee Help & Support tickets | `HelpRequest` |
| 10 | `help_sessions` | V2 | Primary helper assignment per help request (1:1) | `HelpSession` |
| 11 | `help_messages` | V2 | Persisted chat messages per help request | `HelpMessage` |
| 12 | `help_attachments` | V2 | File metadata and base64 `data_url` payloads | `HelpAttachment` |
| 13 | `help_ratings` | V2 | Post-resolution helper ratings & reviews (1:1 w/ session) | `HelpRating` |

---

## V1 — Core Tables

### 1. `roles`
Stores the three fixed application roles seeded by `V1__init_schema.sql`: `ADMIN`, `MANAGER`, `EMPLOYEE`.

| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `BIGSERIAL` | `PRIMARY KEY` | Role ID |
| `name` | `VARCHAR(20)` | `NOT NULL`, `UNIQUE` | Role enum name |

### 2. `users`
Stores authenticated user accounts. Password hashes use BCrypt and are never exposed by API DTOs.

| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `BIGSERIAL` | `PRIMARY KEY` | User ID |
| `name` | `VARCHAR(120)` | `NOT NULL` | Full display name |
| `email` | `VARCHAR(180)` | `NOT NULL`, `UNIQUE` | Normalized lowercase email |
| `password_hash` | `VARCHAR(255)` | `NOT NULL` | BCrypt hash |
| `role_id` | `BIGINT` | `NOT NULL`, `FK -> roles(id)` | Assigned system role |
| `job_title` | `VARCHAR(120)` | `NOT NULL`, `DEFAULT 'Member'` | Job title |
| `phone` | `VARCHAR(40)` | `NULL` | Optional phone number (private by default) |
| `bio` | `TEXT` | `NULL` | Optional profile bio |
| `avatar_color` | `VARCHAR(20)` | `NOT NULL`, `DEFAULT '#0d9488'` | Fallback avatar color hex |
| `photo` | `TEXT` | `NULL` | Optional compressed base64 JPEG data URL |
| `active` | `BOOLEAN` | `NOT NULL`, `DEFAULT TRUE` | Soft active/deactivated account flag |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL`, `DEFAULT NOW()` | Creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | `NOT NULL`, `DEFAULT NOW()` | Last update timestamp |

### 3. `teams`
| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `BIGSERIAL` | `PRIMARY KEY` | Team ID |
| `name` | `VARCHAR(120)` | `NOT NULL` | Team name |
| `description` | `TEXT` | `NULL` | Optional team description |
| `manager_id` | `BIGINT` | `NULL`, `FK -> users(id) ON DELETE SET NULL` | Assigned manager |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL`, `DEFAULT NOW()` | Creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | `NOT NULL`, `DEFAULT NOW()` | Last update timestamp |

### 4. `team_members`
Join table preventing duplicate team membership via composite primary key.

| Column | Type | Constraints |
|---|---|---|
| `team_id` | `BIGINT` | `PRIMARY KEY`, `NOT NULL`, `FK -> teams(id) ON DELETE CASCADE` |
| `user_id` | `BIGINT` | `PRIMARY KEY`, `NOT NULL`, `FK -> users(id) ON DELETE CASCADE` |

### 5. `projects`
| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `BIGSERIAL` | `PRIMARY KEY` | Project ID |
| `name` | `VARCHAR(150)` | `NOT NULL` | Project name |
| `description` | `TEXT` | `NOT NULL` | Project scope/description |
| `status` | `VARCHAR(20)` | `NOT NULL`, `DEFAULT 'ACTIVE'`, `CHECK` | `ACTIVE`, `IN_REVIEW`, `ON_HOLD`, `COMPLETED` |
| `progress` | `INTEGER` | `NOT NULL`, `DEFAULT 0`, `CHECK (0..100)` | Completion percentage |
| `start_date` | `DATE` | `NOT NULL` | Start date |
| `deadline` | `DATE` | `NOT NULL` | Deadline date |
| `manager_id` | `BIGINT` | `NULL`, `FK -> users(id) ON DELETE SET NULL` | Project lead/manager |
| `team_id` | `BIGINT` | `NULL`, `FK -> teams(id) ON DELETE SET NULL` | Optional linked team |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL`, `DEFAULT NOW()` | Creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | `NOT NULL`, `DEFAULT NOW()` | Last update timestamp |

### 6. `project_members`
Join table preventing duplicate project membership via composite primary key.

| Column | Type | Constraints |
|---|---|---|
| `project_id` | `BIGINT` | `PRIMARY KEY`, `NOT NULL`, `FK -> projects(id) ON DELETE CASCADE` |
| `user_id` | `BIGINT` | `PRIMARY KEY`, `NOT NULL`, `FK -> users(id) ON DELETE CASCADE` |

### 7. `tasks`
| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `BIGSERIAL` | `PRIMARY KEY` | Task ID |
| `title` | `VARCHAR(180)` | `NOT NULL` | Task title |
| `description` | `TEXT` | `NOT NULL` | Task description |
| `priority` | `VARCHAR(20)` | `NOT NULL`, `DEFAULT 'MEDIUM'`, `CHECK` | `HIGH`, `MEDIUM`, `LOW` |
| `status` | `VARCHAR(20)` | `NOT NULL`, `DEFAULT 'TO_DO'`, `CHECK` | `TO_DO`, `IN_PROGRESS`, `DONE` |
| `due_date` | `DATE` | `NOT NULL` | Due date |
| `assignee_id` | `BIGINT` | `NULL`, `FK -> users(id) ON DELETE SET NULL` | Assigned user |
| `project_id` | `BIGINT` | `NULL`, `FK -> projects(id) ON DELETE SET NULL` | Optional project (`NULL` = General) |
| `created_by_id` | `BIGINT` | `NULL`, `FK -> users(id) ON DELETE SET NULL` | Task creator |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL`, `DEFAULT NOW()` | Creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | `NOT NULL`, `DEFAULT NOW()` | Last update timestamp |

### 8. `performance_reviews`
| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `BIGSERIAL` | `PRIMARY KEY` | Review ID |
| `employee_id` | `BIGINT` | `NOT NULL`, `FK -> users(id) ON DELETE CASCADE` | Employee being reviewed |
| `reviewer_id` | `BIGINT` | `NOT NULL`, `FK -> users(id) ON DELETE CASCADE` | Reviewer (manager/admin or self) |
| `review_type` | `VARCHAR(25)` | `NOT NULL`, `CHECK` | `MANAGER_REVIEW`, `SELF_ASSESSMENT` |
| `task_completion_rating` | `INTEGER` | `NOT NULL`, `CHECK (1..5)` | Rating criterion 1 |
| `work_quality_rating` | `INTEGER` | `NOT NULL`, `CHECK (1..5)` | Rating criterion 2 |
| `communication_rating` | `INTEGER` | `NOT NULL`, `CHECK (1..5)` | Rating criterion 3 |
| `teamwork_rating` | `INTEGER` | `NOT NULL`, `CHECK (1..5)` | Rating criterion 4 |
| `deadline_management_rating` | `INTEGER` | `NOT NULL`, `CHECK (1..5)` | Rating criterion 5 |
| `overall_rating` | `NUMERIC(3, 2)` | `NOT NULL`, `CHECK (1..5)` | Average of the 5 ratings |
| `category` | `VARCHAR(50)` | `NOT NULL`, `DEFAULT 'Overall'` | Review category |
| `feedback` | `TEXT` | `NOT NULL` | Written review text |
| `review_date` | `DATE` | `NOT NULL`, `DEFAULT CURRENT_DATE` | Review date |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL`, `DEFAULT NOW()` | Creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | `NOT NULL`, `DEFAULT NOW()` | Last update timestamp |

---

## V2 — Employee Help & Support Center Tables

### 9. `help_requests`
| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `BIGSERIAL` | `PRIMARY KEY` | Help request ID |
| `title` | `VARCHAR(180)` | `NOT NULL` | Problem title |
| `project_id` | `BIGINT` | `NULL`, `FK -> projects(id) ON DELETE SET NULL` | Optional related project |
| `requester_id` | `BIGINT` | `NOT NULL`, `FK -> users(id) ON DELETE CASCADE` | Original requester |
| `category` | `VARCHAR(30)` | `NOT NULL`, `CHECK` | `TECHNICAL_ISSUE`, `CODING_HELP`, `PROJECT_RELATED_ISSUE`, `DATABASE_ISSUE`, `FRONTEND_ISSUE`, `BACKEND_ISSUE`, `OTHER` |
| `description` | `TEXT` | `NOT NULL` | Detailed problem description |
| `priority` | `VARCHAR(20)` | `NOT NULL`, `DEFAULT 'MEDIUM'`, `CHECK` | `LOW`, `MEDIUM`, `HIGH` |
| `status` | `VARCHAR(20)` | `NOT NULL`, `DEFAULT 'OPEN'`, `CHECK` | `OPEN`, `IN_PROGRESS`, `RESOLVED`, `CLOSED` |
| `preferred_contact` | `VARCHAR(15)` | `NOT NULL`, `DEFAULT 'CHAT'`, `CHECK` | `CHAT`, `PHONE` |
| `share_phone` | `BOOLEAN` | `NOT NULL`, `DEFAULT FALSE` | Explicit phone-sharing opt-in |
| `resolution_suggested` | `BOOLEAN` | `NOT NULL`, `DEFAULT FALSE` | Set when helper suggests resolution |
| `resolution_note` | `TEXT` | `NULL` | Optional resolution note |
| `resolved_at` | `TIMESTAMPTZ` | `NULL` | Timestamp set when requester resolves |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL`, `DEFAULT NOW()` | Creation timestamp |
| `updated_at` | `TIMESTAMPTZ` | `NOT NULL`, `DEFAULT NOW()` | Last update timestamp |

### 10. `help_sessions`
Stores the single primary helper assigned to a help request (`request_id UNIQUE`).

| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `BIGSERIAL` | `PRIMARY KEY` | Session ID |
| `request_id` | `BIGINT` | `NOT NULL`, `UNIQUE`, `FK -> help_requests(id) ON DELETE CASCADE` | Linked help request |
| `helper_id` | `BIGINT` | `NOT NULL`, `FK -> users(id) ON DELETE CASCADE` | Assigned helper |
| `status` | `VARCHAR(20)` | `NOT NULL`, `DEFAULT 'ACTIVE'`, `CHECK` | `ACTIVE`, `COMPLETED` |
| `accepted_at` | `TIMESTAMPTZ` | `NOT NULL`, `DEFAULT NOW()` | Acceptance timestamp |
| `completed_at` | `TIMESTAMPTZ` | `NULL` | Completion timestamp |

### 11. `help_messages`
Stores private chat conversation history for each help request.

| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `BIGSERIAL` | `PRIMARY KEY` | Message ID |
| `request_id` | `BIGINT` | `NOT NULL`, `FK -> help_requests(id) ON DELETE CASCADE` | Help request conversation |
| `sender_id` | `BIGINT` | `NOT NULL`, `FK -> users(id) ON DELETE CASCADE` | Message sender |
| `body` | `TEXT` | `NOT NULL` | Message text |
| `read_by_requester` | `BOOLEAN` | `NOT NULL`, `DEFAULT FALSE` | Read state for requester |
| `read_by_helper` | `BOOLEAN` | `NOT NULL`, `DEFAULT FALSE` | Read state for assigned helper |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL`, `DEFAULT NOW()` | Sent timestamp |

### 12. `help_attachments`
Stores attachment metadata and validated base64 data URLs (PNG/JPEG/WEBP/GIF/PDF/TXT, max 2 MB per file at service layer).

| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `BIGSERIAL` | `PRIMARY KEY` | Attachment ID |
| `request_id` | `BIGINT` | `NOT NULL`, `FK -> help_requests(id) ON DELETE CASCADE` | Owning help request |
| `message_id` | `BIGINT` | `NULL`, `FK -> help_messages(id) ON DELETE CASCADE` | `NULL` for request attachment; set for chat attachment |
| `uploaded_by_id` | `BIGINT` | `NOT NULL`, `FK -> users(id) ON DELETE CASCADE` | Uploader |
| `file_name` | `VARCHAR(255)` | `NOT NULL` | Original file name |
| `content_type` | `VARCHAR(100)` | `NOT NULL` | Validated MIME type |
| `file_size` | `BIGINT` | `NOT NULL` | File size in bytes |
| `data_url` | `TEXT` | `NOT NULL` | Base64 data URL payload |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL`, `DEFAULT NOW()` | Upload timestamp |

### 13. `help_ratings`
Stores post-resolution ratings given by the original requester to the helper. Strictly one rating per session (`session_id UNIQUE`).

| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `BIGSERIAL` | `PRIMARY KEY` | Rating ID |
| `session_id` | `BIGINT` | `NOT NULL`, `UNIQUE`, `FK -> help_sessions(id) ON DELETE CASCADE` | Rated help session |
| `request_id` | `BIGINT` | `NOT NULL`, `FK -> help_requests(id) ON DELETE CASCADE` | Related help request |
| `requester_id` | `BIGINT` | `NOT NULL`, `FK -> users(id) ON DELETE CASCADE` | Original requester (reviewer) |
| `helper_id` | `BIGINT` | `NOT NULL`, `FK -> users(id) ON DELETE CASCADE` | Helper being rated |
| `overall_rating` | `INTEGER` | `NOT NULL`, `CHECK (1..5)` | Overall experience score |
| `communication_rating` | `INTEGER` | `NOT NULL`, `CHECK (1..5)` | Communication score |
| `problem_solving_rating` | `INTEGER` | `NOT NULL`, `CHECK (1..5)` | Problem-solving score |
| `review` | `TEXT` | `NOT NULL` | Written review (empty string when omitted) |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL`, `DEFAULT NOW()` | Submission timestamp |

---

## Indexes

### V1 Indexes
- `idx_users_role` on `users(role_id)`
- `idx_projects_manager` on `projects(manager_id)`
- `idx_projects_status` on `projects(status)`
- `idx_tasks_status` on `tasks(status)`
- `idx_tasks_assignee` on `tasks(assignee_id)`
- `idx_tasks_project` on `tasks(project_id)`
- `idx_reviews_employee` on `performance_reviews(employee_id)`
- `idx_reviews_reviewer` on `performance_reviews(reviewer_id)`

### V2 Indexes
- `idx_help_requests_status` on `help_requests(status)`
- `idx_help_requests_category` on `help_requests(category)`
- `idx_help_requests_priority` on `help_requests(priority)`
- `idx_help_requests_requester` on `help_requests(requester_id)`
- `idx_help_requests_project` on `help_requests(project_id)`
- `idx_help_requests_created` on `help_requests(created_at DESC)`
- `idx_help_sessions_helper` on `help_sessions(helper_id)`
- `idx_help_messages_request` on `help_messages(request_id, id)`
- `idx_help_attachments_request` on `help_attachments(request_id)`
- `idx_help_attachments_message` on `help_attachments(message_id)`
- `idx_help_ratings_helper` on `help_ratings(helper_id)`
