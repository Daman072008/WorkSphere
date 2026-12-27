# WorkSphere Backend — Java Spring Boot 3 REST API

A clean, secure, cloud-deployable backend for **WorkSphere – Project & Task Management System** built with **Java 21, Spring Boot 3, PostgreSQL (Supabase), Flyway, Spring Security, JWT, BCrypt, Docker, and Render**.

---

## 1. Architecture & File Guide

```text
backend/
├── pom.xml                                  # Maven build, Spring Boot 3.4.5, Java 21, JWT, Flyway, PostgreSQL
├── Dockerfile                               # Multi-stage Java 21 build for Render cloud deployment
├── .env.example                             # Environment variable names (no real secrets)
├── README.md                                # Setup, API, Frontend integration, Postman & Render guide
└── src/
    ├── main/
    │   ├── java/com/worksphere/
    │   │   ├── WorkSphereApplication.java   # Spring Boot entry point
    │   │   ├── config/AppConfig.java        # BCrypt PasswordEncoder & env-driven CORS config
    │   │   ├── controller/                  # Thin REST controllers (/api/...)
    │   │   │   ├── AuthController.java
    │   │   │   ├── UserController.java
    │   │   │   ├── ProjectController.java
    │   │   │   ├── TeamController.java
    │   │   │   ├── TaskController.java
    │   │   │   ├── PerformanceController.java
    │   │   │   └── DashboardController.java # Dashboards + /api/health
    │   │   ├── service/                     # Business logic & role authorization checks
    │   │   ├── repository/                  # Spring Data JPA repositories
    │   │   ├── entity/                      # JPA entities & shared Enums
    │   │   ├── dto/ApiDtos.java             # Clean Java 21 record DTOs
    │   │   ├── mapper/EntityMapper.java     # Safe Entity -> DTO conversion (hides passwords)
    │   │   ├── security/                    # JwtService, JwtAuthFilter, SecurityConfig
    │   │   └── exception/ApiExceptionHandler.java
    │   └── resources/
    │       ├── application.properties       # Env-var driven Supabase, Flyway, JWT, CORS
    │       └── db/migration/
    │           └── V1__init_schema.sql      # Controlled PostgreSQL schema + 3 system roles
    └── test/
        ├── resources/application-test.properties
        └── java/com/worksphere/WorkSphereApiTests.java
```

> **Note:** No dummy users, fake projects, or dummy tasks are seeded. Flyway only seeds the 3 system roles (`ADMIN`, `MANAGER`, `EMPLOYEE`). The very first registered user may bootstrap an `ADMIN` account; subsequent `ADMIN` accounts can only be created by an existing `ADMIN`.

---

## 2. Environment Variables

Set these in your local environment or in **Render → Environment**:

| Variable | Required | Example / Notes |
|---|---|---|
| `PORT` | Optional | `8080` (Render injects this automatically) |
| `DB_URL` | **Yes** | `jdbc:postgresql://<supabase-host>:5432/postgres?sslmode=require` |
| `DB_USERNAME` | **Yes** | Your Supabase PostgreSQL user (e.g. `postgres.<project-ref>`) |
| `DB_PASSWORD` | **Yes** | Your Supabase database password |
| `DB_POOL_SIZE` | Optional | `5` (safe for Supabase free tier) |
| `JWT_SECRET` | **Yes** | Strong random string (**at least 32 characters**) |
| `JWT_EXPIRATION_MS` | Optional | `86400000` (24 hours) |
| `CORS_ALLOWED_ORIGINS` | **Yes** | Comma-separated frontend URLs, e.g. `http://localhost:5500,https://your-frontend.onrender.com` |

Never commit real passwords or JWT secrets to Git.

---

## 3. Supabase PostgreSQL Setup

1. Sign in to [Supabase](https://supabase.com) and create a new project.
2. Save the database password you choose.
3. Open **Project Settings → Database → Connection String (JDBC / Session Pooler)**.
4. Copy the host, port (`5432`), and username into:
   ```text
   DB_URL=jdbc:postgresql://<host>:5432/postgres?sslmode=require
   DB_USERNAME=<user>
   DB_PASSWORD=<password>
   ```
   *(If using port `6543` transaction pooler, append `&prepareThreshold=0` to `DB_URL`.)*
5. When Spring Boot starts, **Flyway automatically runs `V1__init_schema.sql`** and creates all tables (`roles`, `users`, `teams`, `team_members`, `projects`, `project_members`, `tasks`, `performance_reviews`) with PKs, FKs, unique email, checks, timestamps, and indexes.

---

## 4. Run Locally (with Maven)

In PowerShell (inside `backend/`):

```powershell
$env:DB_URL="jdbc:postgresql://<host>:5432/postgres?sslmode=require"
$env:DB_USERNAME="<user>"
$env:DB_PASSWORD="<password>"
$env:JWT_SECRET="<random-secret-32-chars-minimum>"
$env:CORS_ALLOWED_ORIGINS="http://localhost:5500,http://127.0.0.1:5500"

mvn spring-boot:run
```

Run automated tests (uses in-memory H2 in PostgreSQL mode — no cloud DB needed):

```powershell
mvn test
```

---

## 5. REST API Endpoints

### Auth (`/api/auth`)
- `POST /api/auth/register` — Public (first user may register as `ADMIN`)
- `POST /api/auth/login` — Public (returns Bearer JWT + user profile)
- `GET /api/auth/me` — Authenticated (returns current user)
- `PUT /api/auth/profile` — Authenticated (update name, email, jobTitle, phone, bio, avatarColor, photo)
- `PUT /api/auth/change-password` — Authenticated (BCrypt verified)
- `POST /api/auth/logout` — Authenticated (revokes token)

### Users (`/api/users`)
- `GET /api/users` — Admin: all | Manager: self + team | Employee: self
- `GET /api/users/{id}` — Scoped access
- `POST /api/users` — Admin only
- `PUT /api/users/{id}` — Admin (full incl. role/active) or self (profile fields)
- `DELETE /api/users/{id}` — Admin only (safely detaches references)

### Teams (`/api/teams`)
- `GET /api/teams`, `GET /api/teams/{id}`, `POST /api/teams`, `PUT /api/teams/{id}`, `DELETE /api/teams/{id}`

### Projects (`/api/projects`)
- `GET /api/projects`, `GET /api/projects/{id}`, `POST /api/projects`, `PUT /api/projects/{id}`, `DELETE /api/projects/{id}`
- Status enum: `ACTIVE`, `IN_REVIEW`, `ON_HOLD`, `COMPLETED`

### Tasks (`/api/tasks`)
- `GET /api/tasks` — Optional filters: `?status=TO_DO&employeeId=3&projectId=1`
- `GET /api/tasks/{id}`, `POST /api/tasks`, `PUT /api/tasks/{id}`, `DELETE /api/tasks/{id}`
- Status enum: `TO_DO`, `IN_PROGRESS`, `DONE` | Priority enum: `HIGH`, `MEDIUM`, `LOW`

### Performance (`/api/performance`)
- `GET /api/performance` — Role-scoped reviews
- `GET /api/performance/employee/{id}` — Employees cannot view another employee's reviews (`403`)
- `POST /api/performance/review` — Manager/Admin only (5 criteria + feedback -> auto `overallRating`)
- `POST /api/performance/self-assessment` — Authenticated user submits own self-assessment

### Dashboards & Health
- `GET /api/health` — Public health check (`{"status":"UP"}`)
- `GET /api/dashboard/admin` — Admin only
- `GET /api/dashboard/manager` — Admin / Manager
- `GET /api/dashboard/employee` — Authenticated user

---

## 6. Frontend Integration Examples (`fetch()`)

Set your API base URL once in `Frontend/js/`:

```js
const API_BASE = 'http://localhost:8080/api';

function authHeaders() {
  const token = localStorage.getItem('worksphere_token');
  return {
    'Content-Type': 'application/json',
    ...(token ? { Authorization: `Bearer ${token}` } : {})
  };
}
```

### Register
```js
const res = await fetch(`${API_BASE}/auth/register`, {
  method: 'POST',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({
    name,
    email,
    password,
    role: role.toUpperCase(), // ADMIN | MANAGER | EMPLOYEE
    jobTitle
  })
});
const data = await res.json();
localStorage.setItem('worksphere_token', data.token);
```

### Login
```js
const res = await fetch(`${API_BASE}/auth/login`, {
  method: 'POST',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ email, password })
});
const data = await res.json();
localStorage.setItem('worksphere_token', data.token);
```

### Fetch Dashboard Data
```js
const rolePath = user.role.toLowerCase(); // admin | manager | employee
const res = await fetch(`${API_BASE}/dashboard/${rolePath}`, { headers: authHeaders() });
const stats = await res.json();
```

### Fetch Projects
```js
const res = await fetch(`${API_BASE}/projects`, { headers: authHeaders() });
const projects = await res.json();
```

### Create Task
```js
const res = await fetch(`${API_BASE}/tasks`, {
  method: 'POST',
  headers: authHeaders(),
  body: JSON.stringify({
    title,
    description,
    priority: priority.toUpperCase(), // HIGH | MEDIUM | LOW
    status: 'TO_DO',                  // TO_DO | IN_PROGRESS | DONE
    dueDate,                          // YYYY-MM-DD
    assigneeId,
    projectId
  })
});
const createdTask = await res.json();
```

### Update Task Status (Kanban Move)
```js
await fetch(`${API_BASE}/tasks/${task.id}`, {
  method: 'PUT',
  headers: authHeaders(),
  body: JSON.stringify({
    title: task.title,
    description: task.description,
    priority: task.priority,
    status: 'IN_PROGRESS', // TO_DO | IN_PROGRESS | DONE
    dueDate: task.dueDate,
    assigneeId: task.assignee?.id ?? null,
    projectId: task.projectId ?? null
  })
});
```

### Submit Performance Review (Manager/Admin)
```js
await fetch(`${API_BASE}/performance/review`, {
  method: 'POST',
  headers: authHeaders(),
  body: JSON.stringify({
    employeeId,
    taskCompletionRating: 5,
    workQualityRating: 4,
    communicationRating: 5,
    teamworkRating: 4,
    deadlineManagementRating: 5,
    category: 'Overall',
    feedback: 'Strong delivery and clear communication.'
  })
});
```

> **Note:** Your existing `Frontend/` UI files are completely untouched. When you are ready to switch from `localStorage` to live PostgreSQL data, swap the helper calls in `login.js` and `dashboard.js` with the `fetch()` functions above.

---

## 7. Postman Testing Guide

1. **Register Admin:** `POST http://localhost:8080/api/auth/register`
   ```json
   {
     "name": "Your Name",
     "email": "admin@yourcompany.com",
     "password": "StrongPassword1!",
     "role": "ADMIN",
     "jobTitle": "Administrator"
   }
   ```
   Copy `token` from the response.
2. **Set Auth Header:** In Postman → **Authorization → Bearer Token** → paste the token.
3. **Create Task (`POST /api/tasks`):**
   ```json
   {
     "title": "Build Login API",
     "description": "Connect Spring Security with JWT",
     "priority": "HIGH",
     "status": "TO_DO",
     "dueDate": "2027-01-15"
   }
   ```
4. **Get Tasks (`GET /api/tasks`):**
   Send `GET http://localhost:8080/api/tasks` (optional query params: `?status=TO_DO`).

---

## 8. Deploy to Render (Docker)

1. Push your repository to GitHub (make sure `.env` is ignored via `.gitignore`).
2. In [Render](https://render.com), click **New → Web Service**.
3. Connect your GitHub repo and set:
   - **Root Directory:** `backend`
   - **Runtime:** `Docker`
   - **Dockerfile Path:** `./Dockerfile`
   - **Health Check Path:** `/api/health`
4. Add all required **Environment Variables**: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, `CORS_ALLOWED_ORIGINS`.
5. Click **Create Web Service**. Render injects `PORT`, builds the Docker image with Java 21, runs Flyway migrations on Supabase, and exposes your HTTPS API URL.
