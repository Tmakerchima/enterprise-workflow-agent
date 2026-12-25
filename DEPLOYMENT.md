# Enterprise Workflow Agent — Production Deployment Guide

This guide covers deploying **Enterprise Workflow Agent** to:
- **Backend + PostgreSQL 16:** [Railway](https://railway.app/) (using `railway.toml` + `backend/Dockerfile`)
- **Frontend SPA:** [Vercel](https://vercel.com/) bound to custom subdomain **`https://workflow.tmakerchima.cn`** (leaving apex `tmakerchima.cn` untouched)
- **Self-Hosted / Local Containers:** Docker Compose (`docker-compose.yml`)

---

## 1. Deploy Backend & PostgreSQL 16 on Railway

### Step 1.1: Create Project & Provision Railway PostgreSQL
1. Sign in to Railway (or authenticate locally via `railway login`).
2. Create a new Railway project (e.g., `enterprise-workflow-agent`).
3. Click **+ New -> Database -> Add PostgreSQL** (PostgreSQL 16). Railway automatically exposes `PGHOST`, `PGPORT`, `PGDATABASE`, `PGUSER`, `PGPASSWORD`, and `DATABASE_URL`.

### Step 1.2: Add Backend Service
1. Click **+ New -> GitHub Repo** (or deploy via Railway CLI from `enterprise-workflow-agent/`).
2. Set the service **Root Directory** to `enterprise-workflow-agent` (so Railway discovers `railway.toml` and builds `backend/Dockerfile` with build context `enterprise-workflow-agent/`).
3. `railway.toml` automatically configures:
   - `builder = "DOCKERFILE"`
   - `dockerfilePath = "backend/Dockerfile"`
   - `healthcheckPath = "/api/v1/health"` (`healthcheckTimeout = 120`)
   - `restartPolicyType = "ON_FAILURE"`

### Step 1.3: Attach Persistent Volume (Recommended for Uploaded Documents)
1. In the Railway Backend service -> **Volumes -> Add Volume**.
2. Mount path: `/app/storage` (matches `EWA_STORAGE_DIR=/app/storage/uploads`).
3. Ensure container user permissions or set `EWA_STORAGE_DIR=/app/storage/uploads` so uploaded documents and seeded demo files survive redeploys.

### Step 1.4: Configure Railway Backend Environment Variables

> **CRITICAL PostgreSQL JDBC URL Note:**  
> Railway's default `DATABASE_URL` starts with `postgresql://...`, whereas **Spring Boot JDBC requires `jdbc:postgresql://...`**. Always construct `SPRING_DATASOURCE_URL` explicitly using Railway's `PGHOST`, `PGPORT`, and `PGDATABASE` variables as shown below!

Set these variables in Railway Backend Service -> **Variables**:

```env
SPRING_PROFILES_ACTIVE=prod

# Construct valid JDBC URL from the Railway Postgres plugin (replace `Postgres` if your DB service has a different name)
SPRING_DATASOURCE_URL=jdbc:postgresql://${{Postgres.PGHOST}}:${{Postgres.PGPORT}}/${{Postgres.PGDATABASE}}
SPRING_DATASOURCE_USERNAME=${{Postgres.PGUSER}}
SPRING_DATASOURCE_PASSWORD=${{Postgres.PGPASSWORD}}

# Security — MUST generate a unique >= 32-char random secret (e.g., `openssl rand -base64 48`)
EWA_JWT_SECRET=<REPLACE_WITH_SECURE_RANDOM_256_BIT_SECRET>
EWA_JWT_EXPIRATION_MS=86400000
EWA_CORS_ORIGINS=https://workflow.tmakerchima.cn,http://localhost:5173
EWA_RATE_LIMIT_ENABLED=true
EWA_RATE_LIMIT_PER_MINUTE=120

# Storage & Upload Guardrails
EWA_STORAGE_DIR=/app/storage/uploads
EWA_MAX_UPLOAD_SIZE=15MB
EWA_MAX_FILE_SIZE_BYTES=15728640

# AI Mode: use `demo` (zero external cost) OR `openai` with a valid key
EWA_LLM_MODE=demo
# EWA_LLM_API_KEY=<optional-openai-api-key>
# EWA_LLM_BASE_URL=https://api.openai.com
# EWA_LLM_MODEL=gpt-4o-mini

# Demo Data Seeding (idempotent — safe to keep true for demo deployments)
EWA_SEED_DEMO_DATA=true
```

### Step 1.5: Generate Public Domain & Verify Backend
1. In Railway Backend Service -> **Settings -> Networking -> Generate Domain** (e.g., `ewa-backend-production.up.railway.app`).
2. Verify live health after deploy completes:
   ```bash
   curl https://<your-railway-backend-domain>.up.railway.app/api/v1/health
   ```
   Expected response (`200 OK`):
   ```json
   {
     "status": "UP",
     "service": "enterprise-workflow-agent",
     "database": "UP",
     "profile": "prod",
     "llmMode": "demo",
     "notificationAdapterMode": "DEMO_PERSISTED"
   }
   ```

---

## 2. Deploy Frontend on Vercel

### Step 2.1: Import Project
1. Sign in to Vercel (or run `vercel` CLI inside `enterprise-workflow-agent/frontend`).
2. Import the repository and set **Root Directory** to `enterprise-workflow-agent/frontend`.
3. Vercel automatically detects `frontend/vercel.json`:
   - Framework: `vite`
   - Build Command: `npm run build` (`vue-tsc --noEmit && vite build`)
   - Output Directory: `dist`
   - SPA History Rewrite: `/(.*) -> /index.html`
   - Security Headers: `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: strict-origin-when-cross-origin`

### Step 2.2: Configure Vercel Environment Variables
In Vercel Project -> **Settings -> Environment Variables** (Production & Preview):

| Variable | Value |
| :--- | :--- |
| `VITE_API_BASE_URL` | `https://<your-railway-backend-domain>.up.railway.app/api/v1` |
| `VITE_APP_TITLE` | `Enterprise Workflow Agent` |

Trigger a deployment and verify that login (`/login`) and `/dashboard` load live data from Railway.

---

## 3. Custom Domain & DNS Binding (`https://workflow.tmakerchima.cn`)

> **Isolation Rule:** Configure **ONLY** the `workflow` subdomain (`workflow.tmakerchima.cn`). **Do NOT modify or delete** the apex domain (`@` / `tmakerchima.cn`), `www.tmakerchima.cn`, MX records, or any existing website hosting records!

### Step 3.1: Add Subdomain in Vercel
1. Open your Vercel project -> **Settings -> Domains**.
2. Add **`workflow.tmakerchima.cn`** (do **not** add `tmakerchima.cn`).
3. Vercel will display the exact CNAME target (typically `cname.vercel-dns.com`, or a project-specific `*.vercel-dns-*.com` CNAME).

### Step 3.2: Add Single Subdomain DNS Record at Your DNS Provider
Add **only** this single record in your `tmakerchima.cn` DNS zone:

| Type | Host / Name | Value / Target | TTL |
| :--- | :--- | :--- | :--- |
| `CNAME` | `workflow` | `cname.vercel-dns.com` *(use exact value shown by Vercel)* | Auto / 600 |

### Step 3.3: Verify HTTPS & CORS
1. Wait for DNS propagation (usually 1–5 minutes); Vercel automatically provisions the Let's Encrypt TLS certificate for `https://workflow.tmakerchima.cn`.
2. Confirm Railway backend's `EWA_CORS_ORIGINS` includes `https://workflow.tmakerchima.cn` (exact scheme + host, no trailing slash).
3. Open `https://workflow.tmakerchima.cn`, verify HTTPS lock icon, sign in as `admin` / `Admin@123`, and verify zero CORS errors in browser DevTools.
4. Confirm `https://tmakerchima.cn` (your existing apex site) remains completely unaffected.

---

## 4. Self-Hosted / Local Docker Compose Deployment

> **Transparency Note:** Docker CLI / daemon was not installed on the local build verification host, so container images were statically audited rather than locally built. The manifests below are production-aligned for any Linux/macOS/Windows host with Docker Engine & Compose v2 installed.

1. Copy `.env.example` to `.env` inside `enterprise-workflow-agent/`:
   ```bash
   cd enterprise-workflow-agent
   cp .env.example .env
   ```
2. Update `POSTGRES_PASSWORD` and `EWA_JWT_SECRET` in `.env` (and optionally set `EWA_LLM_MODE=openai` + `EWA_LLM_API_KEY`).
3. Build and start PostgreSQL 16 + Spring Boot Backend + Nginx Frontend:
   ```bash
   docker compose --env-file .env up --build -d
   ```
4. Check container health:
   ```bash
   docker compose ps
   curl http://localhost:8080/api/v1/health
   ```
5. Open **`http://localhost:3000`** (`frontend/nginx.conf` serves the Vue SPA and proxies `/api/` to `http://backend:8080/api/` with `client_max_body_size 20M`).
6. Stop stack cleanly (add `-v` only if you want to wipe volumes):
   ```bash
   docker compose down
   ```

---

## 5. Production Security Checklist Before Go-Live

- [ ] Replace `EWA_JWT_SECRET` with a cryptographically random ≥256-bit value.
- [ ] Restrict `EWA_CORS_ORIGINS` strictly to `https://workflow.tmakerchima.cn` (remove `localhost` if not needed in prod).
- [ ] Verify Railway PostgreSQL automated backups are enabled.
- [ ] If using real OpenAI models, set `EWA_LLM_MODE=openai`, configure `EWA_LLM_API_KEY` only in Railway Variables (never in Git), and monitor token usage under `/logs -> LLM Observability`.
- [ ] If moving from demo to real clients, disable or rotate demo accounts (`EWA_SEED_DEMO_DATA=false` after creating real admin credentials) and integrate a live SMTP/WeChat Work `NotificationAdapter`.
