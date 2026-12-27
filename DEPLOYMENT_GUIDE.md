# WorkSphere — Deployment Guide

Complete setup, verification, and cloud deployment guide for **WorkSphere – Project & Task Management System**.

---

## 1. Project Overview

WorkSphere is a full-stack, role-based Project & Task Management platform with three roles (`ADMIN`, `MANAGER`, `EMPLOYEE`), interactive Kanban board, project progress tracking, team management, 5-star performance reviews & self-assessments, profile photo management (upload + webcam capture), and real PostgreSQL persistence.

```text
WorkSphere/
├── Frontend/                # HTML5, CSS3, Vanilla JS static frontend
│   ├── index.html           # Landing page + live /api/health status check
│   ├── login.html           # Login & Registration (JWT auth)
│   ├── dashboard.html       # Admin / Manager / Employee Dashboards, Kanban, Projects, Team, Performance, Settings
│   ├── css/                 # style.css, login.css, dashboard.css
│   ├── js/                  # config.js (env-aware API base), login.js, dashboard.js
│   └── assets/images/       # worksphere-logo.svg (favicon & header logo)
├── backend/                 # Java 21 + Spring Boot 3.4.5 REST API
│   ├── Dockerfile           # Multi-stage Java 21 build for Render
│   ├── pom.xml              # Maven dependencies
│   ├── mvnw / mvnw.cmd      # Maven Wrapper (3.9.16)
│   ├── .env.example         # Placeholder env vars
│   └── src/                 # Controllers, Services, Repositories, Entities, Security, Flyway, Tests
├── .gitignore               # Root Git protection (blocks .env, DB files, logs, target/)
├── .env.example             # Root placeholder env reference
└── DEPLOYMENT_GUIDE.md      # This guide
```

---

## 2. Technology Stack

- **Frontend:** HTML5, CSS3, Vanilla JavaScript (ES6+), Font Awesome 6, Google Fonts (`Inter`), SVG logo
- **Backend:** Java 21, Spring Boot 3.4.5, Spring Web, Spring Data JPA, Hibernate 6.6, Spring Security, Bean Validation, Maven Wrapper
- **Auth & Security:** Stateless JWT (`jjwt 0.12.6`, HS256), BCrypt password hashing, role-based access control (RBAC), CORS allowlist
- **Database & Migrations:** PostgreSQL 17 (Supabase Cloud) + Flyway (`V1__init_schema.sql`); H2 in-memory for automated tests; optional H2 file DB for offline `local` profile
- **Deployment:** Docker + Render (Web Service for backend, Static Site for frontend)

---

## 3. Frontend Setup (Local)

Serve `Frontend/` over HTTP so CORS and webcam features work properly:

```powershell
cd "Frontend"
python -m http.server 5500
```
*(Or use VS Code **Live Server** extension on port `5500`, or `npx serve Frontend -l 5500`.)*

Open:
- Landing: `http://localhost:5500/index.html`
- Login / Register: `http://localhost:5500/login.html`
- Dashboard: `http://localhost:5500/dashboard.html`

> On `localhost` / `127.0.0.1`, `Frontend/js/config.js` automatically targets `http://localhost:8080/api`.

---

## 4. Backend Setup (Local)

```powershell
cd "backend"
.\mvnw.cmd spring-boot:run
```

- **With `backend/.env` (`SPRING_PROFILES_ACTIVE=prod`):** Connects directly to your Supabase PostgreSQL database and runs Flyway migrations automatically.
- **Without `backend/.env` (`local` fallback):** Boots cleanly with a persistent local H2 file DB (`backend/data/worksphere`) and a temporary in-memory `SecureRandom` JWT key.

Run all automated tests (isolated in-memory H2, safe for production data):

```powershell
cd "backend"
.\mvnw.cmd test
```

---

## 5. PostgreSQL (Supabase) Configuration

1. Open [Supabase Dashboard](https://supabase.com/dashboard) → select or create a project.
2. Click **Connect** (top bar) → select **Session pooler** (IPv4 compatible on Windows & cloud networks, supports Flyway).
3. Copy:
   - `DB_URL`: `jdbc:postgresql://<region-host>:5432/postgres?sslmode=require`
   - `DB_USERNAME`: `postgres.<project-ref>`
   - `DB_PASSWORD`: your database password
4. On backend startup in `prod` profile, Flyway executes `V1__init_schema.sql` and creates all 8 tables (`roles`, `users`, `teams`, `team_members`, `projects`, `project_members`, `tasks`, `performance_reviews`) and seeds only the 3 roles (`ADMIN`, `MANAGER`, `EMPLOYEE`).

---

## 6. Required Environment Variables

Configure these in `backend/.env` (locally) or in **Render → Environment Variables** (cloud):

| Variable | Required | Description |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | **Yes (prod)** | Set to `prod` for PostgreSQL + Flyway (Docker sets this automatically) |
| `PORT` | Auto | Port to bind (`8080` default; Render injects dynamically) |
| `DB_URL` | **Yes (prod)** | PostgreSQL JDBC URL with `?sslmode=require` |
| `DB_USERNAME` | **Yes (prod)** | Database username |
| `DB_PASSWORD` | **Yes (prod)** | Database password (never commit!) |
| `DB_POOL_SIZE` | Optional | Hikari max pool size (default `5`, friendly to Supabase free tier) |
| `JWT_SECRET` | **Yes (prod)** | Random secret string, **at least 32 characters** |
| `JWT_EXPIRATION_MS` | Optional | Token lifetime in ms (`86400000` = 24 hours) |
| `CORS_ALLOWED_ORIGINS` | **Yes (prod)** | Comma-separated exact frontend origin(s), e.g. `https://worksphere.onrender.com` |

---

## 7. Backend Deployment on Render (Docker)

1. Push your repository to GitHub (confirm `.gitignore` blocks `.env`, `backend/.env`, `backend/data/`, `backend/target/`).
2. In [Render](https://render.com) → **New → Web Service** → connect your GitHub repo.
3. Configure:
   - **Root Directory:** `backend`
   - **Environment / Runtime:** `Docker`
   - **Dockerfile Path:** `./Dockerfile`
   - **Health Check Path:** `/api/health`
4. Add all environment variables from Section 6 under **Environment**.
5. Click **Create Web Service**. Once deployed, note your HTTPS backend URL, e.g.:
   ```text
   https://worksphere-backend.onrender.com
   ```
6. Verify `https://worksphere-backend.onrender.com/api/health` returns `{"status":"UP","service":"WorkSphere Backend"}`.

---

## 8. Database Hosting Options

- **Supabase Cloud PostgreSQL (Already Configured):** Free tier, built-in Table Editor, Session Pooler works cleanly with Render.
- **Render PostgreSQL (Alternative):** Create a PostgreSQL instance in Render, copy its **Internal Database URL** converted to JDBC format (`jdbc:postgresql://host:5432/dbname?sslmode=require`), username, and password into `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`.

---

## 9. Frontend Deployment (Static Site Hosting)

Before deploying to Render Static Site, Netlify, or Vercel:

1. Update the `<meta name="worksphere-api-url">` tag in all three HTML files (`Frontend/index.html`, `Frontend/login.html`, `Frontend/dashboard.html`) to point to your deployed Render backend URL:
   ```html
   <meta name="worksphere-api-url" content="https://worksphere-backend.onrender.com/api" />
   ```
2. On **Render → New → Static Site** (or Netlify/Vercel):
   - **Root Directory:** `Frontend`
   - **Build Command:** *(leave blank — pure static HTML/CSS/JS)*
   - **Publish Directory:** `.`
3. Copy the live frontend URL (e.g. `https://worksphere-app.onrender.com`) and add it to **`CORS_ALLOWED_ORIGINS`** on your Render backend service (exact origin, **no trailing slash**).

---

## 10. API Testing Instructions (Postman)

1. **Health Check:** `GET <BASE_URL>/api/health` → `200 OK`
2. **Register First User (`ADMIN` bootstrap):** `POST <BASE_URL>/api/auth/register`
   ```json
   { "name": "Your Name", "email": "admin@example.com", "password": "StrongPassword1!", "role": "ADMIN", "jobTitle": "Admin" }
   ```
   Copy `token` from the response.
3. **Authorize Postman:** Set **Authorization → Bearer Token** → paste `token`.
4. **Core CRUD:**
   - Projects: `POST /api/projects`, `GET /api/projects`, `GET /api/projects/{id}`, `PUT /api/projects/{id}`, `DELETE /api/projects/{id}` (`204`)
   - Tasks: `POST /api/tasks`, `GET /api/tasks`, `GET /api/tasks/{id}`, `PUT /api/tasks/{id}`, `DELETE /api/tasks/{id}` (`204`)
   - Teams: `POST /api/teams`, `GET /api/teams`, `GET /api/teams/{id}`, `PUT /api/teams/{id}`, `DELETE /api/teams/{id}`
   - Users: `GET /api/users`, `POST /api/users`, `PUT /api/users/{id}`, `DELETE /api/users/{id}`
   - Performance: `GET /api/performance`, `GET /api/performance/employee/{id}`, `POST /api/performance/review`, `POST /api/performance/self-assessment`
   - Dashboards: `GET /api/dashboard/admin`, `GET /api/dashboard/manager`, `GET /api/dashboard/employee`

Valid Enums:
- Project `status`: `ACTIVE`, `IN_REVIEW`, `ON_HOLD`, `COMPLETED`
- Task `status`: `TO_DO`, `IN_PROGRESS`, `DONE` | `priority`: `HIGH`, `MEDIUM`, `LOW`
- Dates: `YYYY-MM-DD`

---

## 11. Troubleshooting Common Deployment Errors

| Symptom | Cause | Fix |
|---|---|---|
| `401 Unauthorized` on API calls | Missing/expired/invalid JWT or server restarted with random local key | Set a persistent `JWT_SECRET` (32+ chars) and re-login |
| `403 Forbidden` | Role restriction (e.g. Employee calling Admin endpoint or reviewing another user) | Expected RBAC enforcement; sign in with an authorized role |
| `CORS error` in browser console | Frontend URL missing or has trailing slash in `CORS_ALLOWED_ORIGINS` | Set exact origin (e.g. `https://app.onrender.com`) and redeploy backend |
| `Connection timed out` to Supabase | Direct connection host is IPv6-only on free tier | Switch `DB_URL` to Supabase **Session pooler** (`aws-0-<region>.pooler.supabase.com:5432`) |
| `400 Invalid request body or enum/date format` | Wrong enum casing or non-ISO date | Use UPPERCASE enums and `YYYY-MM-DD` dates |
| `Port 8080 already in use` locally | Old Java process running | Stop the old terminal (`Ctrl + C`) or kill the PID using port `8080` |
| Render free tier slow first request | Service sleeps after inactivity | First request wakes container in ~30–50 seconds; subsequent calls are fast |
