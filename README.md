# WorkSphere

**A Full-Stack, Role-Based Project, Task, Team, Performance, and Employee Help & Support Management System**

[![Live Demo](https://img.shields.io/badge/Live%20Demo-Vercel-000000?style=for-the-badge&logo=vercel&logoColor=white)](https://worksphere-frontend-nu.vercel.app/)
[![Java](https://img.shields.io/badge/Java-21-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)](https://openjdk.org/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.4.5-6DB33F?style=for-the-badge&logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-Supabase-3ECF8E?style=for-the-badge&logo=supabase&logoColor=white)](https://supabase.com/)
[![Flyway](https://img.shields.io/badge/Flyway-Migrations-CC0200?style=for-the-badge&logo=flyway&logoColor=white)](https://flywaydb.org/)
[![JWT](https://img.shields.io/badge/Auth-JWT%20%2B%20BCrypt-000000?style=for-the-badge&logo=jsonwebtokens&logoColor=white)](https://jwt.io/)
[![Docker](https://img.shields.io/badge/Docker-Render-2496ED?style=for-the-badge&logo=docker&logoColor=white)](https://www.docker.com/)
[![Frontend](https://img.shields.io/badge/Frontend-HTML5%20%7C%20CSS3%20%7C%20JS-0D9488?style=for-the-badge&logo=javascript&logoColor=white)](https://worksphere-frontend-nu.vercel.app/)

---

## Table of Contents

1. [Project Overview](#1-project-overview)
2. [Project Objectives](#2-project-objectives)
3. [Live Website & Links](#3-live-website--links)
4. [Key Features](#4-key-features)
5. [Technologies Used](#5-technologies-used)
6. [Frontend Architecture](#6-frontend-architecture)
7. [Backend Architecture](#7-backend-architecture)
8. [Database Information](#8-database-information)
9. [Authentication & Security](#9-authentication--security)
10. [User Roles & Permissions](#10-user-roles--permissions)
11. [Project Folder Structure](#11-project-folder-structure)
12. [API Integration Overview](#12-api-integration-overview)
13. [Database Architecture & ER Diagram](#13-database-architecture--er-diagram)
14. [Installation & Setup Instructions](#14-installation--setup-instructions)
15. [Environment Variables](#15-environment-variables)
16. [Deployment Architecture](#16-deployment-architecture)
17. [Automated Testing](#17-automated-testing)
18. [Future Improvements](#18-future-improvements)
19. [Developer Information](#19-developer-information)

---

## 1. Project Overview

**WorkSphere** is a full-stack workforce and project management web application designed to centralize team collaboration, project execution, task tracking, performance evaluations, and peer-to-peer technical assistance in one role-aware workspace.

It pairs a lightweight, zero-build static frontend (**HTML5, CSS3, Vanilla JavaScript**) deployed on **Vercel** with a layered **Java 21 / Spring Boot 3.4.5 REST API** containerized with **Docker** on **Render**, backed by **PostgreSQL on Supabase** with versioned **Flyway** schema migrations.

---

## 2. Project Objectives

- Provide a unified, role-based workspace for **Admins**, **Managers**, and **Employees**.
- Enable end-to-end management of **teams, projects, and Kanban tasks** with server-side access control.
- Support structured **5-criteria performance reviews** by managers/admins alongside **employee self-assessments**.
- Offer an integrated **Employee Help & Support Center** with peer assistance, private real-time **Server-Sent Events (SSE)** chat, file attachments, privacy-safe phone sharing, and post-resolution ratings.
- Maintain production-grade security practices: stateless **JWT authentication**, **BCrypt** password hashing, strict **RBAC**, environment-driven **CORS**, and **Flyway-managed** PostgreSQL migrations.
- Keep deployment simple, reproducible, and cloud-friendly with separate hosting for frontend, backend, and database.

---

## 3. Live Website & Links

| Resource | URL |
|---|---|
| **Live Frontend (Vercel)** | https://worksphere-frontend-nu.vercel.app/ |
| **Backend API Base URL (Render)** | `https://worksphere-backend-26sc.onrender.com/api` |
| **Backend Health Check** | `https://worksphere-backend-26sc.onrender.com/api/health` |
| **GitHub Repository** | https://github.com/Daman072008/WorkSphere |

> **Note:** On free-tier Render hosting, the first API request after a period of inactivity may take ~30–50 seconds while the container wakes up. Subsequent requests respond normally.

### Additional Project Documentation

- [`docs/PROJECT_ARCHITECTURE.md`](./docs/PROJECT_ARCHITECTURE.md) — Detailed system and layered architecture notes
- [`docs/DATABASE_SCHEMA.md`](./docs/DATABASE_SCHEMA.md) — Complete PostgreSQL column definitions, constraints, and indexes
- [`docs/ER_Diagram.md`](./docs/ER_Diagram.md) — Full Mermaid ER diagram for all 13 tables
- [`DEPLOYMENT_GUIDE.md`](./DEPLOYMENT_GUIDE.md) — Step-by-step deployment & troubleshooting guide
- [`backend/README.md`](./backend/README.md) — Backend-specific reference notes

---

## 4. Key Features

### Role-Based Dashboards
- Tailored dashboard views and KPI summaries for **Admin**, **Manager**, and **Employee** roles.
- Dedicated backend endpoints (`/api/dashboard/admin`, `/api/dashboard/manager`, `/api/dashboard/employee`).
- Live backend health status check directly on the landing page (`GET /api/health`).

### Interactive Kanban Board & Task Management
- Track tasks across three workflow columns: `TO_DO`, `IN_PROGRESS`, and `DONE`.
- Assign priorities (`HIGH`, `MEDIUM`, `LOW`), due dates, assignees, and optional project links (`null` = General).
- Filter tasks by status, assignee (`assigneeId` / `employeeId`), and project (`projectId`).
- Optimistic UI updates with background server synchronization and duplicate-submit protection.

### Project Management
- Create, view, update, and delete projects with lifecycle statuses: `ACTIVE`, `IN_REVIEW`, `ON_HOLD`, `COMPLETED`.
- Track percentage progress (`0–100`), start date, deadline, project lead/manager, linked team, and project members.
- Grouped task-count queries avoid N+1 database round-trips.

### Team & User Management
- Organize members into teams with an assigned manager and composite-keyed many-to-many memberships (`team_members`).
- Admin user lifecycle management (create, update role/active flag, safely delete with reference detachment).
- Scoped `GET /api/users/assignable` endpoint exposing only non-sensitive assignable member fields (`AssignableUserDto`).

### Performance Reviews & Self-Assessments
- **Manager Reviews (`MANAGER_REVIEW`):** 5 rating criteria (1–5 scale) — Task Completion, Work Quality, Communication, Teamwork, Deadline Management — with automatically calculated `overall_rating`, category, feedback, and review date.
- **Self-Assessments (`SELF_ASSESSMENT`):** Authenticated employees can submit their own self-evaluations.
- Strict read isolation so employees can only view their own reviews (`403` for unauthorized access).

### Employee Help & Support Center
- Create help requests categorized under `TECHNICAL_ISSUE`, `CODING_HELP`, `PROJECT_RELATED_ISSUE`, `DATABASE_ISSUE`, `FRONTEND_ISSUE`, `BACKEND_ISSUE`, or `OTHER`, with priorities (`LOW`, `MEDIUM`, `HIGH`).
- Full ticket lifecycle: `OPEN` → `IN_PROGRESS` → `RESOLVED` → `CLOSED`, with event timeline tracking.
- **Single Primary Helper Assignment:** One active `help_session` per request (`request_id UNIQUE`); requesters cannot accept their own requests.
- **Real-Time Private Chat (SSE):** Persisted chat messages pushed live via in-memory `HelpChatBroker` (`SseEmitter`) using streaming `fetch()` so JWT tokens stay in the `Authorization` header. Tracks `read_by_requester` and `read_by_helper` unread counts.
- **Attachments:** Upload up to 5 files per batch (`PNG`, `JPEG`, `WEBP`, `GIF`, `PDF`, `TXT`, max **2 MB** per file) stored as validated base64 `data_url` payloads for requests or chat messages.
- **Privacy-Safe Phone Sharing:** Requesters explicitly opt in with `share_phone`; `requesterPhone` is hidden unless opted in and the caller is the requester, assigned helper, or an `ADMIN`.
- **Resolution & Ratings:** Helpers suggest resolution; requesters confirm resolution and can submit one optional 3-category rating (`overall_rating`, `communication_rating`, `problem_solving_rating`, 1–5) plus review per session (`session_id UNIQUE`).
- **Lazy-Loaded Module:** `Frontend/js/help.js` performs no API calls until the user navigates to the Help & Support view.

### Profile & Settings
- Update display name, email, job title, phone number, bio, fallback avatar color, and optional profile photo (upload or webcam capture stored as a compressed base64 JPEG data URL).
- Change password with current password verification via BCrypt.

---

## 5. Technologies Used

| Layer | Technology / Library | Purpose |
|---|---|---|
| **Frontend** | HTML5, CSS3, Vanilla JavaScript (ES6+) | Static SPA-style workspace (no build step) |
| **UI Icons & Fonts** | Font Awesome 6.5.2, Google Fonts (`Inter`) | Icons and typography |
| **Backend Runtime** | Java 21 (Eclipse Temurin) | Core server runtime |
| **Framework** | Spring Boot 3.4.5 | REST API, DI, auto-configuration |
| **Web & Validation** | Spring Web MVC, Jakarta Bean Validation | REST controllers, SSE streaming, DTO validation |
| **ORM & Persistence** | Spring Data JPA, Hibernate 6.6 | Entity mapping, repositories, transactions |
| **Security** | Spring Security, BCryptPasswordEncoder | Stateless auth filter chain & RBAC |
| **JWT** | `jjwt` 0.12.6 (`api`, `impl`, `jackson`) | HS256 token generation, parsing, verification |
| **Database (Prod)** | PostgreSQL (Supabase Cloud) | Production relational database |
| **Database (Local/Test)** | H2 Database (PostgreSQL compatibility mode) | Offline local dev & isolated automated tests |
| **Migrations** | Flyway (`flyway-core`, `flyway-database-postgresql`) | Versioned SQL schema migrations (`V1`, `V2`) |
| **Build Tool** | Apache Maven (`mvnw` / `mvnw.cmd`) | Dependency & build management |
| **Containerization** | Docker (multi-stage Alpine build) | Production container image |
| **Testing** | Spring Boot Test, Spring Security Test, MockMvc | Automated API & RBAC integration tests |
| **Hosting** | Vercel (Frontend), Render (Backend), Supabase (DB) | Cloud production deployment |

---

## 6. Frontend Architecture

The frontend lives in `Frontend/` and requires **no build step or bundler**.

```mermaid
flowchart TB
    Index["index.html<br/>Landing Page + /api/health"]
    Login["login.html + js/login.js<br/>Login & Registration"]
    Dashboard["dashboard.html + js/dashboard.js<br/>SPA Workspace Shell"]
    Help["js/help.js<br/>Lazy-Loaded Help Center + SSE"]
    Config["js/config.js<br/>API_BASE Resolution, JWT & fetch() Wrapper"]
    API["Spring Boot REST API<br/>(Bearer JWT + JSON / SSE)"]

    Index --> Config
    Login --> Config
    Dashboard --> Config
    Dashboard --> Help
    Help --> Config
    Config -->|"REST JSON + AbortController (25s)"| API
    Help -.->|"Streaming fetch() SSE"| API
```

- **Environment-Aware API Configuration (`Frontend/js/config.js`):** Resolves `API_BASE` in priority order:
  1. `window.WORKSPHERE_API_URL`
  2. `<meta name="worksphere-api-url" content="...">` (set to Render backend URL in production HTML files)
  3. `http://localhost:8080/api` when running on `localhost` / `127.0.0.1`
  4. Same-origin `${window.location.origin}/api` fallback
- **Centralized Request Helper (`window.WorkSphereAPI.request`):** Injects `Authorization: Bearer <token>`, enforces a 25-second `AbortController` timeout, handles `204 No Content`, and normalizes JSON errors.
- **Session Storage:** Stores only the JWT token (`worksphere_token`) and normalized session summary (`worksphere_session_v2`) in `localStorage`.
- **Workspace Views (`dashboard.html`):** Client-side navigation across **Dashboard**, **Kanban Board**, **Projects**, **Team**, **Performance**, **Employee Help & Support**, and **Profile & Settings**.

---

## 7. Backend Architecture

The backend (`backend/`) follows a clean, layered Spring Boot architecture:

| Package | Responsibility | Count / Key Classes |
|---|---|---|
| `com.worksphere` | Application entry point | `WorkSphereApplication` |
| `config/` | Shared beans: BCrypt & env-driven CORS | `AppConfig` |
| `security/` | Stateless filter chain, JWT service & filter | `SecurityConfig`, `JwtService`, `JwtAuthFilter` |
| `controller/` | Thin REST endpoints under `/api` | 8 controllers (`Auth`, `Dashboard`, `User`, `Team`, `Project`, `Task`, `Performance`, `HelpSupport`) |
| `service/` | Business logic, RBAC, transactions, SSE broker | 9 services (`Auth`, `Dashboard`, `User`, `Team`, `Project`, `Task`, `Performance`, `HelpSupport`, `HelpChatBroker`) |
| `repository/` | Spring Data JPA data access | 11 repository interfaces |
| `entity/` | JPA domain models & shared enums | `Enums` + 11 entities |
| `dto/` | Immutable Java 21 `record` request/response DTOs | `ApiDtos`, `HelpDtos` |
| `mapper/` | Safe entity-to-DTO conversion (omits `passwordHash`) | `EntityMapper` |
| `exception/` | Unified JSON error handler | `ApiExceptionHandler` |

### Key Backend Design Details
- **Open-Session-In-View Disabled:** `spring.jpa.open-in-view=false` with `default_batch_fetch_size=25` for predictable persistence behavior.
- **Safe Error Handling:** Unified `ErrorResponse` payloads for `400` validation/malformed JSON, `401` unauthorized, `403` forbidden, `404` not found, `405` method not allowed, `409` conflict, and `500` unexpected errors with `server.error.include-stacktrace=never`.
- **Response Compression:** Gzip compression enabled for JSON, HTML, CSS, and JS responses ≥ 1024 bytes.
- **Real-Time Broker (`HelpChatBroker`):** In-memory `ConcurrentHashMap<Long, CopyOnWriteArrayList<SseEmitter>>` with 30-minute emitter timeout publishing `connected`, `message`, and status events.
- **ISO-8601 Dates:** `spring.jackson.serialization.write-dates-as-timestamps=false`.

---

## 8. Database Information

WorkSphere uses **PostgreSQL** hosted on **Supabase** in production (`prod` profile), managed strictly by **Flyway migrations** with Hibernate set to `ddl-auto=validate`.

- **V1 (`V1__init_schema.sql`):** Creates 8 core tables (`roles`, `users`, `teams`, `team_members`, `projects`, `project_members`, `tasks`, `performance_reviews`) and seeds only the 3 fixed system roles (`ADMIN`, `MANAGER`, `EMPLOYEE`) — no dummy users, projects, or tasks.
- **V2 (`V2__help_support_schema.sql`):** Creates 5 Employee Help & Support tables (`help_requests`, `help_sessions`, `help_messages`, `help_attachments`, `help_ratings`).
- **Connection Pooling:** HikariCP tuned for Supabase free tier (`maximum-pool-size=5` via `DB_POOL_SIZE`, `minimum-idle=1`, `keepalive-time=60000`, `max-lifetime=300000`, `connection-test-query=SELECT 1`).

### Runtime Profiles

| Profile | Database | Flyway | Hibernate `ddl-auto` | JWT Secret |
|---|---|---|---|---|
| `prod` | PostgreSQL (Supabase via `DB_URL`) | Enabled | `validate` | **Required** (`JWT_SECRET`, ≥ 32 bytes) |
| `local` | Local H2 file DB (`./data/worksphere`) | Disabled | `update` | Optional (ephemeral `SecureRandom` fallback) |
| `test` | In-memory H2 (`MODE=PostgreSQL`) | Disabled | `create-drop` | Configured in `application-test.properties` |

---

## 9. Authentication & Security

- **Stateless JWT (HS256):** Generated via `jjwt 0.12.6` with unique UUID `jti`, `sub` (email), `uid` (user ID), `role`, `iat`, and `exp` claims. Default lifetime is **24 hours** (`86400000` ms, configurable via `JWT_EXPIRATION_MS`).
- **Logout Revocation:** `POST /api/auth/logout` revokes the token in an in-memory `ConcurrentHashMap.newKeySet()` inside `JwtService`.
- **Password Security:** Hashed with **BCrypt** (`BCryptPasswordEncoder`). `passwordHash` is never serialized in any API response DTO.
- **Admin Bootstrap Protection:** Only the **very first** registered user may self-register as `ADMIN`. Once an `ADMIN` exists, additional `ADMIN` accounts return `403 Forbidden` unless created by an existing `ADMIN`.
- **Active Account Enforcement:** `JwtAuthFilter` queries the database on each authenticated request and verifies `user.isActive()` before populating `SecurityContextHolder`.
- **Endpoint Security (`SecurityConfig`):**
  - **Public:** `OPTIONS /**`, `GET /api/health`, `POST /api/auth/register`, `POST /api/auth/login`
  - **`ROLE_ADMIN`:** `/api/dashboard/admin`
  - **`ROLE_ADMIN` / `ROLE_MANAGER`:** `/api/dashboard/manager`
  - **Authenticated:** `/api/dashboard/employee` and all remaining `/api/**` routes (with fine-grained ownership/role checks in the service layer)
- **CORS Allowlist:** Configured via `CORS_ALLOWED_ORIGINS` (comma-separated exact origins, `allowCredentials=true`, allowed methods `GET, POST, PUT, PATCH, DELETE, OPTIONS`, allowed headers `Authorization, Content-Type, Accept`).
- **CSRF Disabled:** Appropriate for stateless Bearer-token REST APIs.
- **Container Hardening:** Production Docker image runs as non-root user `worksphere` on `eclipse-temurin:21-jre-alpine`.
- **Secret Hygiene:** `.gitignore` blocks `.env`, `backend/.env`, `*.env.local`, local DB files (`backend/data/`, `*.mv.db`), logs, and build outputs.

> **Architectural Note:** Because JWT revocation (`revokedTokens`) and SSE channels (`HelpChatBroker`) are stored in-memory, they are suited for a single backend instance (as currently deployed on Render).

---

## 10. User Roles & Permissions

WorkSphere enforces three server-side roles seeded by Flyway: `ADMIN`, `MANAGER`, and `EMPLOYEE`.

| Capability | Admin | Manager | Employee |
|---|:---:|:---:|:---:|
| View Role Dashboard | Admin, Manager, Employee | Manager, Employee | Employee |
| View Users (`/api/users`) | All users | Self + team/project members | Self only |
| Create / Delete Users | Yes | No | No |
| Update User Role / Active Status | Yes | No | No (own profile only) |
| List Assignable Users (`/api/users/assignable`) | Yes | Yes | Yes (non-sensitive DTO) |
| View Teams (`/api/teams`) | All teams | Managed or joined teams | Joined teams |
| Create Teams | Yes | Yes | No |
| View Projects (`/api/projects`) | All projects | Managed or joined projects | Joined projects |
| Create Projects | Yes | Yes | No |
| Create Tasks (`/api/tasks`) | Assign to any user | Assign to visible team/project members | Assign to self |
| Update Tasks | Any task | Managed project / assigned / created | Assigned / created tasks |
| Delete Tasks | Any task | Managed project / created | Created tasks |
| View Performance Reviews | All reviews | Authored + visible team/project members | Own reviews only |
| Submit Manager Review (`MANAGER_REVIEW`) | Yes | Visible team/project members | No (`403`) |
| Submit Self-Assessment (`SELF_ASSESSMENT`) | Yes | Yes | Yes (own only) |
| Help & Support: Create / Browse Requests | Yes | Yes | Yes |
| Help & Support: Accept Request as Helper | Yes (not own) | Yes (not own) | Yes (not own) |
| Help & Support: Delete Active/Resolved Requests | Yes | No | Own `OPEN` requests only |
| Help & Support: Resolve / Rate Helper | Manual status override | Own requests only | Own requests only |
| Help & Support: View Shared Phone | If `share_phone=true` | If opted-in & authorized | If opted-in & authorized |

---

## 11. Project Folder Structure

```text
WorkSphere/
├── .env.example                        # Root placeholder environment variable template
├── .gitignore                          # Blocks secrets (.env), DB files, logs, target/
├── DEPLOYMENT_GUIDE.md                 # Cloud deployment & troubleshooting guide
├── README.md                           # Project documentation (this file)
├── docs/
│   ├── DATABASE_SCHEMA.md              # Detailed PostgreSQL schema reference
│   ├── ER_Diagram.md                   # Complete Mermaid ER diagram
│   └── PROJECT_ARCHITECTURE.md         # System & layered architecture documentation
├── Frontend/                           # Static HTML5 / CSS3 / JS frontend (Vercel)
│   ├── index.html                      # Landing page + live /api/health indicator
│   ├── login.html                      # Login & Registration page
│   ├── dashboard.html                  # Main SPA workspace shell & modals
│   ├── assets/
│   │   └── images/
│   │       ├── worksphere-logo.svg     # Active brand logo & favicon
│   │       └── worksphere-logo.jpg     # Image asset
│   ├── css/
│   │   ├── style.css                   # Shared tokens, buttons, modals, landing page
│   │   ├── login.css                   # Authentication page styles
│   │   └── dashboard.css               # Sidebar, KPIs, Kanban, Teams, Help & chat UI
│   └── js/
│       ├── config.js                   # API base resolver, JWT helpers, fetch wrapper
│       ├── login.js                    # Login & registration handlers
│       ├── dashboard.js                # Role dashboards, Kanban, Projects, Teams, Reviews
│       └── help.js                     # Lazy-loaded Help & Support Center + SSE chat
└── backend/                            # Java 21 / Spring Boot 3.4.5 API (Render)
    ├── .env.example                    # Backend placeholder environment template
    ├── Dockerfile                      # Multi-stage Java 21 build & non-root runtime
    ├── mvnw / mvnw.cmd                 # Maven Wrapper scripts
    ├── pom.xml                         # Maven dependencies & Spring Boot plugin
    ├── README.md                       # Backend quick-start guide
    ├── start-local.ps1                 # PowerShell local launcher (.env or H2 fallback)
    └── src/
        ├── main/
        │   ├── java/com/worksphere/
        │   │   ├── WorkSphereApplication.java
        │   │   ├── config/
        │   │   │   └── AppConfig.java
        │   │   ├── controller/         # 8 REST controllers
        │   │   ├── dto/                # ApiDtos.java, HelpDtos.java
        │   │   ├── entity/             # Enums.java + 11 JPA entities
        │   │   ├── exception/          # ApiExceptionHandler.java
        │   │   ├── mapper/             # EntityMapper.java
        │   │   ├── repository/         # 11 Spring Data JPA repositories
        │   │   ├── security/           # SecurityConfig, JwtService, JwtAuthFilter
        │   │   └── service/            # 9 services (incl. HelpChatBroker)
        │   └── resources/
        │       ├── application.properties
        │       ├── application-local.properties
        │       ├── application-prod.properties
        │       └── db/migration/
        │           ├── V1__init_schema.sql
        │           └── V2__help_support_schema.sql
        └── test/
            ├── java/com/worksphere/
            │   ├── WorkSphereApiTests.java      # 13 core API & RBAC tests
            │   └── HelpSupportApiTests.java     # 5 Help & Support workflow tests
            └── resources/
                └── application-test.properties
```

---

## 12. API Integration Overview

All endpoints are prefixed with `/api`. Protected routes expect `Authorization: Bearer <JWT>`.

### Health & Dashboards (`DashboardController`)
| Method | Endpoint | Access | Description |
|---|---|---|---|
| `GET` | `/api/health` | Public | Returns `{"status":"UP","service":"WorkSphere Backend"}` |
| `GET` | `/api/dashboard/admin` | `ADMIN` | Organization-wide Admin KPIs & dashboard data |
| `GET` | `/api/dashboard/manager` | `ADMIN`, `MANAGER` | Team/project Manager KPIs & dashboard data |
| `GET` | `/api/dashboard/employee` | Authenticated | Personal Employee KPIs & dashboard data |

### Authentication (`AuthController`)
| Method | Endpoint | Access | Description |
|---|---|---|---|
| `POST` | `/api/auth/register` | Public | Register user (first user may bootstrap `ADMIN`) |
| `POST` | `/api/auth/login` | Public | Authenticate and receive Bearer JWT + user DTO |
| `GET` | `/api/auth/me` | Authenticated | Fetch current authenticated user profile |
| `PUT` | `/api/auth/profile` | Authenticated | Update own profile fields & photo |
| `PUT` | `/api/auth/change-password` | Authenticated | Change password (BCrypt-verified) |
| `POST` | `/api/auth/logout` | Authenticated | Revoke current JWT token in memory |

### Users (`UserController`)
| Method | Endpoint | Access | Description |
|---|---|---|---|
| `GET` | `/api/users` | Role-scoped | List visible users |
| `GET` | `/api/users/assignable` | Authenticated | List assignable users (`AssignableUserDto`) |
| `GET` | `/api/users/{id}` | Role-scoped | Get single user details |
| `POST` | `/api/users` | `ADMIN` | Create user account |
| `PUT` | `/api/users/{id}` | `ADMIN` / Self | Update user (Admin: full; Self: profile fields) |
| `DELETE` | `/api/users/{id}` | `ADMIN` | Delete user and safely detach references |

### Teams (`TeamController`)
| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/teams` | List visible teams |
| `GET` | `/api/teams/{id}` | Get team details |
| `POST` | `/api/teams` | Create team (`ADMIN` / `MANAGER`) |
| `PUT` | `/api/teams/{id}` | Update team |
| `DELETE` | `/api/teams/{id}` | Delete team |

### Projects (`ProjectController`)
| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/projects` | List visible projects |
| `GET` | `/api/projects/{id}` | Get project details |
| `POST` | `/api/projects` | Create project (`ADMIN` / `MANAGER`) |
| `PUT` | `/api/projects/{id}` | Update project |
| `DELETE` | `/api/projects/{id}` | Delete project (`204 No Content`) |

### Tasks (`TaskController`)
| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/tasks` | List visible tasks (`?status=&assigneeId=&employeeId=&projectId=`) |
| `GET` | `/api/tasks/{id}` | Get single task |
| `POST` | `/api/tasks` | Create task |
| `PUT` | `/api/tasks/{id}` | Update task (status, priority, details, assignee, project) |
| `DELETE` | `/api/tasks/{id}` | Delete task (`204 No Content`) |

### Performance (`PerformanceController`)
| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/performance` | List role-scoped performance reviews |
| `GET` | `/api/performance/employee/{id}` | List reviews for a specific employee (RBAC enforced) |
| `POST` | `/api/performance/review` | Submit manager review (`ADMIN` / `MANAGER`) |
| `POST` | `/api/performance/self-assessment` | Submit own self-assessment |

### Employee Help & Support (`HelpSupportController`)
| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/help-requests/stats` | Help Center counters, unread count & rating average |
| `POST` | `/api/help-requests` | Create a help request (optional attachments) |
| `GET` | `/api/help-requests` | Paginated search & filter (`tab`, `search`, `category`, `priority`, `status`, `projectId`, `page`, `size`) |
| `GET` | `/api/help-requests/{id}` | Request detail, attachments, session, rating, timeline |
| `PUT` | `/api/help-requests/{id}` | Update request / confirm resolution / Admin status override |
| `DELETE` | `/api/help-requests/{id}` | Delete request (Admin: any; Requester: `OPEN` only) |
| `POST` | `/api/help-requests/{id}/accept` | Accept an `OPEN` request as the primary helper |
| `POST` | `/api/help-requests/{id}/suggest-resolution` | Helper suggests marking the request resolved |
| `GET` | `/api/help-sessions/my` | List caller's helper sessions |
| `PUT` | `/api/help-sessions/{id}/complete` | Complete an active help session |
| `GET` | `/api/help-requests/{id}/messages` | Fetch persisted private chat history |
| `POST` | `/api/help-requests/{id}/messages` | Send chat message (+ optional attachments) & publish SSE |
| `GET` | `/api/help-requests/{id}/messages/stream` | Subscribe to live SSE stream (`text/event-stream`) |
| `POST` | `/api/help-sessions/{id}/rating` | Submit post-resolution 3-category helper rating & review |
| `GET` | `/api/users/{id}/ratings` | Get helper rating summary and reviews for a user |
| `GET` | `/api/help-ratings` | List all help ratings |

---

## 13. Database Architecture & ER Diagram

WorkSphere's PostgreSQL schema contains **13 tables** across two Flyway migrations (`V1`: 8 core tables, `V2`: 5 Help & Support tables).

```mermaid
erDiagram
    roles ||--o{ users : "assigned_to"
    users |o--o{ teams : "manages"
    teams ||--o{ team_members : "contains"
    users ||--o{ team_members : "belongs_to"
    users |o--o{ projects : "leads"
    teams |o--o{ projects : "owns"
    projects ||--o{ project_members : "includes"
    users ||--o{ project_members : "participates_in"
    projects |o--o{ tasks : "groups"
    users |o--o{ tasks : "assigned"
    users |o--o{ tasks : "created"
    users ||--o{ performance_reviews : "reviewed_employee"
    users ||--o{ performance_reviews : "author_reviewer"
    projects |o--o{ help_requests : "related_project"
    users ||--o{ help_requests : "requested_by"
    help_requests ||--o| help_sessions : "has_session (UNIQUE)"
    users ||--o{ help_sessions : "helped_by"
    help_requests ||--o{ help_messages : "contains_messages"
    users ||--o{ help_messages : "sent_by"
    help_requests ||--o{ help_attachments : "has_attachments"
    help_messages |o--o{ help_attachments : "message_attachment"
    users ||--o{ help_attachments : "uploaded_by"
    help_sessions ||--o| help_ratings : "rated_by (UNIQUE)"
    help_requests ||--o{ help_ratings : "rating_for_request"
    users ||--o{ help_ratings : "rating_author"
    users ||--o{ help_ratings : "rated_helper"
```

| Migration | Tables | Highlights |
|---|---|---|
| **V1 — Core** | `roles`, `users`, `teams`, `team_members`, `projects`, `project_members`, `tasks`, `performance_reviews` | Composite PK join tables, `CHECK` constraints for enums/ratings/progress, `ON DELETE SET NULL` on task references to preserve history |
| **V2 — Help & Support** | `help_requests`, `help_sessions`, `help_messages`, `help_attachments`, `help_ratings` | `UNIQUE` constraints enforce 1 session per request and 1 rating per session; dedicated read flags for unread counts |

For full column types, constraints, and indexes, see [`docs/DATABASE_SCHEMA.md`](./docs/DATABASE_SCHEMA.md) and [`docs/ER_Diagram.md`](./docs/ER_Diagram.md).

---

## 14. Installation & Setup Instructions

### Prerequisites
- **Java 21 (JDK 21)**
- **Python 3** (or VS Code Live Server / any static HTTP server) for serving `Frontend/`
- **PostgreSQL / Supabase** *(optional for local dev — H2 file DB works out of the box)*
- **Git**

### 1. Clone the Repository

```bash
git clone https://github.com/Daman072008/WorkSphere.git
cd WorkSphere
```

### 2. Run the Backend Locally

**Option A — PowerShell Quick Launcher (Windows):**
```powershell
cd backend
.\start-local.ps1
```
- If `backend/.env` exists, it starts with the Supabase PostgreSQL profile.
- If `backend/.env` does not exist, it generates an ephemeral `JWT_SECRET` and runs on the local H2 file DB (`backend/data/worksphere`).

**Option B — Maven Wrapper (Local H2 Profile):**
```powershell
# Windows PowerShell
cd backend
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
```
```bash
# macOS / Linux
cd backend
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

**Option C — Production-like Local Run (Supabase PostgreSQL):**
1. Copy `backend/.env.example` to `backend/.env` and fill in your credentials (`SPRING_PROFILES_ACTIVE=prod`).
2. Start the backend:
   ```powershell
   cd backend
   .\mvnw.cmd spring-boot:run
   ```
3. Verify health check: `http://localhost:8080/api/health`

### 3. Run the Frontend Locally

Serve `Frontend/` over HTTP so CORS and webcam capture work properly:

```bash
cd Frontend
python -m http.server 5500
```

Open in your browser:
- Landing Page: `http://localhost:5500/index.html`
- Login / Register: `http://localhost:5500/login.html`
- Workspace Dashboard: `http://localhost:5500/dashboard.html`

> On `localhost` / `127.0.0.1`, `Frontend/js/config.js` targets `http://localhost:8080/api` automatically — **only** when no `<meta name="worksphere-api-url">` overrides it. Because the production HTML files currently contain the Render `<meta>` URL, testing locally against `http://localhost:8080/api` requires either setting `window.WORKSPHERE_API_URL` in DevTools/wrapper or temporarily overriding the meta tag locally without committing it.

---

## 15. Environment Variables

Configure these in `backend/.env` (local) or **Render → Environment Variables** (production). **Never commit real credentials or secrets.**

| Variable | Required in `prod` | Default | Description |
|---|:---:|---|---|
| `SPRING_PROFILES_ACTIVE` | Yes | `local` (Docker sets `prod`) | Active Spring profile (`prod` for PostgreSQL + Flyway, `local` for H2) |
| `PORT` | Auto | `8080` | HTTP port to bind (automatically injected by Render) |
| `DB_URL` | Yes | — | PostgreSQL JDBC URL (e.g. Supabase Session Pooler with `?sslmode=require`) |
| `DB_USERNAME` | Yes | — | PostgreSQL database username |
| `DB_PASSWORD` | Yes | — | PostgreSQL database password |
| `DB_POOL_SIZE` | No | `5` | HikariCP maximum connection pool size (tuned for Supabase free tier) |
| `JWT_SECRET` | Yes | *(random in `local` only)* | Secret signing key for HS256 JWTs (**minimum 32 bytes**) |
| `JWT_EXPIRATION_MS` | No | `86400000` | JWT token validity duration in milliseconds (default: 24 hours) |
| `CORS_ALLOWED_ORIGINS` | Yes | `http://localhost:5500,http://127.0.0.1:5500` | Comma-separated exact frontend origin URLs (no trailing slash) |

---

## 16. Deployment Architecture

WorkSphere uses a decoupled three-tier cloud deployment across **Vercel**, **Render**, and **Supabase**.

```mermaid
flowchart LR
    User["User Browser"]
    Vercel["Vercel<br/>(Static Frontend)<br/>worksphere-frontend-nu.vercel.app"]
    Render["Render Web Service<br/>(Docker / Java 21 / Spring Boot 3.4.5)<br/>worksphere-backend-26sc.onrender.com"]
    SSE["HelpChatBroker<br/>(In-Memory SSE Pub/Sub)"]
    Supabase[("Supabase<br/>PostgreSQL + Flyway V1/V2")]

    User -->|"HTTPS Static Assets"| Vercel
    User -->|"REST JSON + Bearer JWT"| Render
    User -.->|"SSE Stream (Help Chat)"| SSE
    Render -->|"HikariCP / SSL JDBC"| Supabase
    Render -->|"Publish Messages & Status"| SSE
```

| Component | Platform | Configuration |
|---|---|---|
| **Frontend** | **Vercel** | Static hosting serving `Frontend/` (no build command required). Points to Render via `<meta name="worksphere-api-url">`. |
| **Backend** | **Render** | Docker Web Service built from `backend/Dockerfile` (`maven:3.9.9-eclipse-temurin-21-alpine` → `eclipse-temurin:21-jre-alpine`, non-root user `worksphere`, `spring.profiles.active=prod`). Health check: `/api/health`. |
| **Database** | **Supabase** | Managed PostgreSQL connected via SSL JDBC Session Pooler. Schema versioned and validated via Flyway (`V1`, `V2`). |

---

## 17. Automated Testing

The backend includes **18 Spring Boot MockMvc integration tests** running against an isolated in-memory H2 database (`MODE=PostgreSQL`), so tests never touch production data.

```powershell
cd backend
.\mvnw.cmd test
```
*(Or `./mvnw test` on macOS / Linux.)*

| Test Suite | Test Count | Coverage |
|---|:---:|---|
| `WorkSphereApiTests.java` | 13 | Health check, auth/401, registration/admin bootstrap, users, teams, projects, tasks, performance reviews, dashboards, and RBAC |
| `HelpSupportApiTests.java` | 5 | Help request creation, attachments, phone privacy, helper session acceptance, private chat & unread counts, resolution confirmation, ratings, and reviews |

---

## 18. Future Improvements

The following enhancements are potential next steps and are **not** currently implemented:

- **Persistent/Distributed Token Revocation & SSE:** Move JWT revocation and Help Chat pub/sub to Redis to support horizontal scaling and preserve logout revocations across restarts.
- **External Object Storage for Attachments & Avatars:** Store uploaded help attachments and profile photos in Supabase Storage or S3-compatible object storage instead of base64 `data_url` columns in PostgreSQL.
- **Refresh Tokens & Rate Limiting:** Add short-lived access tokens with refresh token rotation and rate limiting on `/api/auth/*`.
- **Notifications & Email Alerts:** Trigger email or in-app notifications for task assignments, upcoming deadlines, performance reviews, and new help requests.
- **API Documentation (OpenAPI / Swagger):** Integrate `springdoc-openapi` to serve interactive Swagger UI documentation.
- **Frontend Unit & E2E Testing:** Add Playwright or Cypress end-to-end tests covering key user flows across all three roles.
- **CI/CD Pipelines:** Add GitHub Actions workflows to automatically run Maven tests and validate Docker builds on pull requests.

---

## 19. Developer Information

| Field | Details |
|---|---|
| **Developer** | Daman Bassi |
| **GitHub Repository** | [Daman072008/WorkSphere](https://github.com/Daman072008/WorkSphere) |
| **Live Application** | [worksphere-frontend-nu.vercel.app](https://worksphere-frontend-nu.vercel.app/) |
| **Email** | damantech2008@gmail.com |

---

<p align="center">
  Built with Java 21, Spring Boot 3.4.5, PostgreSQL (Supabase), Docker, Render, and Vercel.
</p>
