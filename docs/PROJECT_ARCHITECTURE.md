# WorkSphere — Project Architecture

WorkSphere is a full-stack, role-based **Project, Task, Team, Performance, and Employee Help & Support Management System** built with a static HTML/CSS/JS frontend, a Java 21 / Spring Boot 3.4.5 REST API backend, and PostgreSQL (Supabase Cloud) with Flyway migrations.

---

## High-Level System Architecture

```mermaid
flowchart LR
    Browser["Browser Client<br/>(HTML5 / CSS3 / Vanilla JS)"]
    Frontend["Static Frontend Hosting<br/>(Frontend/)"]
    Backend["Spring Boot 3.4.5 API<br/>(backend/, Java 21, Docker)"]
    SSE["HelpChatBroker<br/>(In-Memory SSE Pub/Sub)"]
    DB[("PostgreSQL 17<br/>(Supabase + Flyway V1/V2)")]

    Browser -->|Loads static assets| Frontend
    Browser -->|REST JSON + Bearer JWT| Backend
    Browser -.->|SSE live chat stream| SSE
    Backend -->|Spring Data JPA / Hibernate| DB
    Backend -->|Publishes messages & status| SSE
```

---

## Repository Structure

```text
WorkSphere/
├── .env.example                 # Root placeholder environment reference
├── .gitignore                   # Blocks .env, backend/.env, backend/data/, target/, error.txt
├── DEPLOYMENT_GUIDE.md          # Deployment & environment setup guide
├── docs/                        # Architecture & database documentation
│   ├── ER_Diagram.md
│   ├── DATABASE_SCHEMA.md
│   └── PROJECT_ARCHITECTURE.md
├── Frontend/                    # Static frontend (no build step required)
│   ├── index.html               # Landing page + live /api/health status
│   ├── login.html               # Login & Registration
│   ├── dashboard.html           # Main workspace shell + modals
│   ├── assets/images/           # worksphere-logo.svg (plus unused worksphere-logo.jpg)
│   ├── css/
│   │   ├── style.css            # Shared design tokens, buttons, modals, landing styles
│   │   ├── login.css            # Auth page styles
│   │   └── dashboard.css        # Sidebar, topbar, KPIs, Kanban, Teams, Help Center & chat
│   └── js/
│       ├── config.js            # Environment-aware API base URL, JWT storage, fetch helper
│       ├── login.js             # Auth UI logic (/api/auth/login, /api/auth/register)
│       ├── dashboard.js         # Role dashboards, Kanban, Projects, Teams, Performance, Settings
│       └── help.js              # Lazy-loaded Employee Help & Support module + SSE chat
└── backend/                     # Maven / Spring Boot 3.4.5 REST API
    ├── Dockerfile               # Multi-stage Java 21 production build
    ├── pom.xml                  # Dependencies (Web, JPA, Security, Validation, Flyway, jjwt, PG, H2)
    ├── mvnw / mvnw.cmd          # Maven Wrapper
    ├── start-local.ps1          # Local PowerShell launcher (.env -> prod, else local H2)
    └── src/
        ├── main/java/com/worksphere/
        │   ├── WorkSphereApplication.java
        │   ├── config/AppConfig.java
        │   ├── controller/      # 8 REST controllers
        │   ├── dto/             # ApiDtos.java, HelpDtos.java (Java records)
        │   ├── entity/          # Enums.java + 11 JPA entities
        │   ├── exception/       # ApiExceptionHandler.java
        │   ├── mapper/          # EntityMapper.java
        │   ├── repository/      # 11 Spring Data JPA repositories
        │   ├── security/        # SecurityConfig, JwtService, JwtAuthFilter
        │   └── service/         # 9 services (incl. HelpSupportService & HelpChatBroker)
        ├── main/resources/
        │   ├── application.properties
        │   ├── application-local.properties
        │   ├── application-prod.properties
        │   └── db/migration/
        │       ├── V1__init_schema.sql
        │       └── V2__help_support_schema.sql
        └── test/java/com/worksphere/
            ├── WorkSphereApiTests.java      # 13 core API & RBAC tests
            └── HelpSupportApiTests.java     # 5 Help & Support workflow tests
```

---

## Backend Layered Architecture

1. **Security Layer (`security/`, `config/`):**
   - Stateless JWT authentication (`jjwt 0.12.6`, HS256) with unique UUID `jti` claims and in-memory logout revocation (`JwtService`).
   - `JwtAuthFilter` parses `Authorization: Bearer <token>`, loads the active `User` entity, and populates Spring Security's `SecurityContextHolder`.
   - `SecurityConfig` permits `/api/health`, `POST /api/auth/login`, `POST /api/auth/register`, and `OPTIONS /**`; restricts `/api/dashboard/admin` to `ADMIN` and `/api/dashboard/manager` to `ADMIN`/`MANAGER`; requires authentication on all other endpoints.
   - `AppConfig` configures BCrypt password encoding and environment-driven CORS (`CORS_ALLOWED_ORIGINS`).
2. **Controller Layer (`controller/`):**
   - `AuthController` — `/api/auth/*` (register, login, logout, me, profile, change-password)
   - `DashboardController` — `/api/health`, `/api/dashboard/{admin,manager,employee}`
   - `UserController` — `/api/users`, `/api/users/assignable`, `/api/users/{id}`
   - `TeamController` — `/api/teams`, `/api/teams/{id}`
   - `ProjectController` — `/api/projects`, `/api/projects/{id}`
   - `TaskController` — `/api/tasks`, `/api/tasks/{id}`
   - `PerformanceController` — `/api/performance`, `/api/performance/employee/{id}`, `/api/performance/review`, `/api/performance/self-assessment`
   - `HelpSupportController` — `/api/help-requests/*`, `/api/help-sessions/*`, `/api/help-ratings`, `/api/users/{id}/ratings`
3. **Service Layer (`service/`):**
   - Enforces all business logic and role-based access checks server-side (`ADMIN`, `MANAGER`, `EMPLOYEE`).
   - Uses `@Transactional` boundaries, `id`-based entity equality on `User`, grouped `COUNT` and batched lookups to prevent N+1 queries.
   - `HelpChatBroker` manages in-memory `SseEmitter` channels per help request for real-time chat message and status pushes.
4. **DTO & Mapping Layer (`dto/`, `mapper/`):**
   - Java 21 `record` DTOs prevent exposing `passwordHash` or Hibernate proxy internals.
   - `AssignableUserDto` omits sensitive profile fields (`phone`, `bio`, `active`).
   - `HelpRequestDetailDto` hides `requesterPhone` unless `sharePhone == true` and the caller is the requester, assigned helper, or an `ADMIN`.
5. **Repository & Persistence Layer (`repository/`, `entity/`, `db/migration/`):**
   - 11 Spring Data JPA repositories backed by PostgreSQL 17 (`prod`) or H2 (`local` / `test`).
   - Flyway migrations `V1__init_schema.sql` (8 tables) and `V2__help_support_schema.sql` (5 tables) define the authoritative schema.
6. **Exception Handling (`exception/ApiExceptionHandler.java`):**
   - Returns structured JSON `ErrorResponse` payloads for `ApiException`, validation errors (`400`), malformed JSON (`400`), access denied (`403`), unsupported HTTP methods (`405`), data integrity conflicts (`409`), and unexpected errors (`500`, logged server-side).

---

## Frontend Architecture

- **Configuration (`js/config.js`):** Resolves `API_BASE` from `window.WORKSPHERE_API_URL`, `<meta name="worksphere-api-url">`, `http://localhost:8080/api` on localhost, or same-origin `/api`. Wraps `fetch()` with JWT Bearer header injection, 25s `AbortController` timeout, and normalized error handling.
- **Landing & Auth (`index.html`, `login.html`, `js/login.js`):** Checks `/api/health`, populates live metrics when already signed in, handles login/registration, and stores only the JWT token and normalized session summary in `localStorage`.
- **Workspace SPA Shell (`dashboard.html`, `js/dashboard.js`):**
  - Switches views client-side without page reloads: Dashboard, Kanban Board, Projects, Team, Performance, Employee Help & Support, Profile & Settings.
  - Parallelizes initial fetches, updates local state optimistically for instant Kanban/CRUD feedback, locks submit buttons against duplicate submissions, and refreshes server dashboard KPIs in the background.
- **Employee Help & Support (`js/help.js`):**
  - Lazy-loaded module: makes no API requests until the user opens the **Employee Help & Support** view.
  - Connects to the SSE stream (`/api/help-requests/{id}/messages/stream`) via streaming `fetch()` so the JWT stays in the `Authorization` header.
  - Implements paginated request browsing, attachment uploads/previews, privacy-safe phone display, resolution confirmation modal, independent 3-category star rating modal (`Open → In Progress → Resolved → Closed`), and profile rating cards.

---

## Runtime Profiles & Deployment

| Profile | Database | Flyway | JWT Secret |
|---|---|---|---|
| `prod` | PostgreSQL (`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`) | Enabled (`ddl-auto=validate`) | Required via `JWT_SECRET` (≥ 32 bytes) |
| `local` | Local H2 file DB (`./data/worksphere`) | Disabled (`ddl-auto=update`) | Optional (`SecureRandom` fallback) |
| `test` | In-memory H2 (`MODE=PostgreSQL`) | Disabled (`ddl-auto=create-drop`) | Configured in `application-test.properties` |

- **Backend container (`backend/Dockerfile`):** Multi-stage build using `maven:3.9.9-eclipse-temurin-21-alpine` → `eclipse-temurin:21-jre-alpine`, runs as non-root user `worksphere`, binds `0.0.0.0:${PORT:-8080}` with `spring.profiles.active=prod`.
- **Automated Tests:** Run with `./mvnw test` (or `.\mvnw.cmd test` on Windows) inside `backend/`.
  - `WorkSphereApiTests`: 13 integration tests covering auth, users, teams, projects, tasks, performance, dashboards, and RBAC.
  - `HelpSupportApiTests`: 5 integration tests covering request creation, attachments, phone privacy, session acceptance, private chat/unread counts, requester-only resolution, independent/optional ratings, and immutable public reviews.
