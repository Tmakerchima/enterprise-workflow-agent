# Enterprise Workflow Agent (EWA)

> **Enterprise AI Business Process Automation Platform** simulating a Chinese tax & accounting agency's (财税代理记账机构) monthly client financial document handover workflow.  
> Built with **Java 21 · Spring Boot 3.4 · Spring AI 1.0 · Deterministic Persistent State-Machine Engine · PostgreSQL 16 + Flyway · Vue 3 · TypeScript · Tailwind CSS**.

---

## 1. Overview & Key Capabilities

Chinese accounting and tax agencies must collect, inspect, classify, verify, and chase monthly financial materials (银行流水, 发票, 销售明细, 采购明细, 工资表, 业务合同) from dozens of SME clients before tax filing deadlines.

**Enterprise Workflow Agent** replaces fragile prompt-only agent loops with a production-grade, auditable, state-machine-driven AI workflow platform:

- **Deterministic 17-State Workflow Engine:** Explicit transition guards, committed per-step execution history (`workflow_step_executions`), bounded retries with backoff, timeouts, transactional idempotency keys (`idempotency_records`), and automatic **startup crash recovery** (`WorkflowRecoveryService`).
- **Real Document Ingestion & Parsing:** Genuine binary/text parsing via **Apache PDFBox 3.0.4** (PDF), **Apache POI 5.4.0** (DOCX/XLSX), **Apache Commons CSV 1.13.0** (CSV), and **Java ImageIO** (PNG/JPG/WEBP), with **SHA-256 duplicate detection**, **corruption interception**, **wrong billing-period detection**, and **low-confidence manual review routing**.
- **Spring AI + Transparent Demo Fallback:** Uses real **Spring AI `ChatClient`** structured output and `@Tool` definitions when `EWA_LLM_MODE=openai` and `EWA_LLM_API_KEY` is provided, and explicitly falls back to `DemoDeterministicLlmGateway` (`demo-deterministic-v1`) for zero-cost local/demo execution while logging real latency, token usage, and structured-output validation.
- **4 Unbypassable Human-in-the-Loop (HITL) Guardrails:** Enforced in the backend domain/tool layer (`ApprovalRequiredException`, HTTP 409):
  1. `SEND_CLIENT_NOTIFICATION` — Review/edit Chinese follow-up notice before simulated dispatch (`DemoNotificationAdapter`, `simulated=true`).
  2. `FINAL_COMPLETION` — Human attestation before notifying the assigned accountant and marking a task `COMPLETED`.
  3. `CUSTOMER_PROFILE_UPDATE` — Approval-gated client profile/checklist edits (`HTTP 202 Accepted` until approved).
  4. `TASK_STATUS_OVERRIDE` — Approval-gated manual state overrides.
- **10 Typed Enterprise Business Tools:** `getCustomerInfo`, `getRequiredDocuments`, `listUploadedDocuments`, `classifyDocument`, `validateDocument`, `generateMissingReport`, `createNotification`, `sendNotification`, `updateTaskStatus`, `notifyAccountant` — every call validated, permission-checked, and logged to `tool_call_logs`.
- **Enterprise Security & Observability:** Stateless JWT + BCrypt, RBAC (`ADMIN`, `OPERATOR`, `ACCOUNTANT`), organization-level multi-tenant isolation, token-bucket API rate limiting (HTTP 429), 4 telemetry log streams (Step, Tool, LLM, Audit), and an in-app **8-Scenario Agent Evaluation Suite**.
- **10-Page Enterprise SaaS UI:** Vue 3 + TypeScript + Tailwind CSS inspired by Linear, n8n, LangGraph Studio, and Temporal — featuring an interactive clickable Workflow State Graph & Step Inspector, split-view Approval Center, Document Center, and live Evaluation Console.

---

## 2. System Architecture

```mermaid
flowchart TB
    subgraph ClientLayer["Client Layer (Browser / Vercel CDN)"]
        UI["Vue 3 + TypeScript + Tailwind SPA (10 Pages)"]
        Router["Vue Router 4 + Pinia Store"]
        UI --> Router
    end

    subgraph EdgeLayer["Edge & Security Layer"]
        Nginx["Nginx / Vercel Edge Rewrites"]
        CORS["CORS Policy Filter"]
        RateLimit["Token-Bucket Rate Limiter (HTTP 429)"]
        JWT["Spring Security Stateless JWT + RBAC"]
        Tenant["Organization Tenant Isolation Context"]
        Nginx --> CORS --> RateLimit --> JWT --> Tenant
    end

    subgraph AppLayer["Spring Boot 3.4 Modular Backend (Java 21)"]
        API["REST API Controllers (/api/v1)"]
        CustSvc["Customer & Checklist Service"]
        DocSvc["Document Ingestion & Real Parsers"]
        ApprovalSvc["HITL Approval Service (4 Gates)"]
        EvalSvc["Agent Evaluation Suite (8 Scenarios)"]
        AuditSvc["Observability & Audit Service"]

        subgraph EngineLayer["Deterministic Stateful Workflow Engine"]
            SM["17-State Transition Validator"]
            Exec["Step Executor (Retry + Timeout + Idempotency)"]
            Recovery["WorkflowRecoveryService (Startup Crash Recovery)"]
            SM --> Exec
            Recovery --> Exec
        end

        subgraph ToolLayer["Typed Enterprise Agent Tool Registry (10 Tools)"]
            Tools["getCustomerInfo / getRequiredDocuments / listUploadedDocuments / classifyDocument / validateDocument / generateMissingReport / createNotification / sendNotification / updateTaskStatus / notifyAccountant"]
            PolicyGate["Permission + Approval Guardrail Gate"]
            Tools --> PolicyGate
        end

        subgraph AiLayer["AI & Adapter Layer"]
            LlmRouter["RoutingLlmGateway"]
            SpringAI["SpringAiLlmGateway (Spring AI ChatClient)"]
            DemoLLM["DemoDeterministicLlmGateway (demo-deterministic-v1)"]
            NotifAdapter["DemoNotificationAdapter (DEMO_PERSISTED, simulated=true)"]
            LlmRouter --> SpringAI
            LlmRouter --> DemoLLM
        end

        API --> CustSvc
        API --> DocSvc
        API --> ApprovalSvc
        API --> EvalSvc
        API --> SM
        Exec --> Tools
        ApprovalSvc --> SM
        Tools --> LlmRouter
        Tools --> NotifAdapter
        Exec --> AuditSvc
        PolicyGate --> AuditSvc
    end

    subgraph InfraLayer["Persistence & Storage Layer"]
        DB[("PostgreSQL 16 / Persistent H2 PostgreSQL-Mode + Flyway (14 Tables)")]
        FS[("File Storage (./storage/uploads or Volume)")]
        Parsers["Apache PDFBox / Apache POI / Commons CSV / ImageIO"]
    end

    UI -->|"HTTPS JSON + Multipart /api/v1"| Nginx
    Tenant --> API
    DocSvc --> Parsers
    DocSvc --> FS
    CustSvc --> DB
    DocSvc --> DB
    Exec --> DB
    ApprovalSvc --> DB
    AuditSvc --> DB
```

> Why a deterministic Spring state machine instead of Temporal / Camunda? See ADR-001 in [ARCHITECTURE.md](./ARCHITECTURE.md) for the full trade-off analysis (single-DB ACID transactions, Railway simplicity, zero external broker overhead, and full durability/idempotency/recovery guarantees).

---

## 3. Workflow State Machine

```mermaid
stateDiagram-v2
    [*] --> START : Task created

    START --> LOAD_CUSTOMER : Start execution
    LOAD_CUSTOMER --> LOAD_REQUIREMENTS : Customer active
    LOAD_REQUIREMENTS --> INSPECT_DOCUMENTS : Checklist loaded
    INSPECT_DOCUMENTS --> CLASSIFY_DOCUMENTS : Files parsed & hashed

    CLASSIFY_DOCUMENTS --> WAITING_MANUAL_DOCUMENT_REVIEW : Any doc confidence < threshold or UNKNOWN
    CLASSIFY_DOCUMENTS --> VALIDATE_COMPLETENESS : All non-corrupt docs classified

    WAITING_MANUAL_DOCUMENT_REVIEW --> VALIDATE_COMPLETENESS : Human confirms classifications & resumes

    VALIDATE_COMPLETENESS --> GENERATE_MISSING_LIST : Required docs missing or wrong period
    VALIDATE_COMPLETENESS --> HUMAN_APPROVAL : All required docs valid (FINAL_COMPLETION)

    GENERATE_MISSING_LIST --> GENERATE_NOTIFICATION : Missing report created
    GENERATE_NOTIFICATION --> HUMAN_APPROVAL : Client notice draft ready (SEND_CLIENT_NOTIFICATION)

    HUMAN_APPROVAL --> SEND_NOTIFICATION : Human APPROVED (SEND_CLIENT_NOTIFICATION)
    HUMAN_APPROVAL --> COMPLETED : Human APPROVED (FINAL_COMPLETION -> notifyAccountant + updateTaskStatus)
    HUMAN_APPROVAL --> APPROVAL_REJECTED : Human REJECTED

    SEND_NOTIFICATION --> WAIT_FOR_UPLOAD : DemoNotificationAdapter persisted notice
    WAIT_FOR_UPLOAD --> RECHECK : Client uploads supplemental docs & operator triggers recheck

    RECHECK --> INSPECT_DOCUMENTS : New cycle (cycle + 1)

    APPROVAL_REJECTED --> RECHECK : Operator revises / triggers re-evaluation
    APPROVAL_REJECTED --> CANCELLED : Admin cancels or approved TASK_STATUS_OVERRIDE

    LOAD_CUSTOMER --> FAILED : Retries exhausted / fatal error
    LOAD_REQUIREMENTS --> FAILED : Retries exhausted / fatal error
    INSPECT_DOCUMENTS --> FAILED : Retries exhausted / fatal error
    CLASSIFY_DOCUMENTS --> FAILED : Retries exhausted / fatal error
    VALIDATE_COMPLETENESS --> FAILED : Retries exhausted / fatal error
    GENERATE_MISSING_LIST --> FAILED : Retries exhausted / fatal error
    GENERATE_NOTIFICATION --> FAILED : Retries exhausted / fatal error
    SEND_NOTIFICATION --> FAILED : Retries exhausted / fatal error

    FAILED --> LOAD_CUSTOMER : Manual retry (failed step)
    FAILED --> CLASSIFY_DOCUMENTS : Manual retry (failed step)
    FAILED --> GENERATE_NOTIFICATION : Manual retry (failed step)
    FAILED --> RECHECK : Manual retry / full recheck

    COMPLETED --> [*]
    CANCELLED --> [*]
```

See [WORKFLOW_DESIGN.md](./WORKFLOW_DESIGN.md) for all 10 tool JSON schemas, transition guards, retry/idempotency rules, and startup crash recovery protocol, and [API_CONTRACT.md](./API_CONTRACT.md) for the complete `/api/v1` specification.

---

## 4. Quick Start (Local Development)

### Prerequisites
- **Java 21** (`java -version`) and **Maven 3.9+** (`mvn -version`)
- **Node.js 22+** (`node -v`, `npm -v`)
- Optional: **PostgreSQL 16** (for `postgres` profile) or **Docker Desktop** (for Docker Compose)

### Option A: Zero-Config Local Mode (Persistent File-Backed H2 in PostgreSQL Mode)

Default Spring profile `local` persists data to `./data/ewa-db` using PostgreSQL compatibility mode and runs the **exact same Flyway migration (`V1__init_schema.sql`)**, so tasks and approvals survive real JVM restarts out of the box.

**1. Start Backend (`http://localhost:8080`):**
```powershell
cd enterprise-workflow-agent\backend
mvn spring-boot:run
```
*(Or build and run the executable JAR: `mvn clean package` then `java -jar target\enterprise-workflow-agent-1.0.0.jar`. If port `8080` is occupied on your host, set `$env:PORT = "28080"` before launching.)*

Verify backend readiness:
```powershell
Invoke-RestMethod http://localhost:8080/api/v1/health
```

**2. Start Frontend (`http://localhost:5173`):**
```powershell
cd enterprise-workflow-agent\frontend
# On Windows hosts using nvm where Node v22.14.0 is not on default PATH:
$env:Path = "C:\Users\saber\AppData\Local\nvm\v22.14.0;" + $env:Path

npm install
npm run dev
```
*(If you started the backend on a non-default port such as `28080`, set `$env:VITE_PROXY_TARGET = "http://127.0.0.1:28080"` before `npm run dev`.)*

Open **`http://localhost:5173`** and click any Demo Account quick-fill button on `/login`:
- `admin` / `Admin@123` (`ADMIN` — 陈志明)
- `operator` / `Operator@123` (`OPERATOR` — 李思琪)
- `accountant` / `Accountant@123` (`ACCOUNTANT` — 王敏)

### Option B: Local Mode with PostgreSQL 16

Create database `ewa_db`, then launch backend with the `postgres` profile:
```powershell
cd enterprise-workflow-agent\backend
$env:SPRING_PROFILES_ACTIVE = "postgres"
$env:SPRING_DATASOURCE_URL = "jdbc:postgresql://localhost:5432/ewa_db"
$env:SPRING_DATASOURCE_USERNAME = "postgres"
$env:SPRING_DATASOURCE_PASSWORD = "<your-local-postgres-password>"
mvn spring-boot:run
```

### Option C: Full-Stack Docker Compose (PostgreSQL 16 + Backend + Nginx Frontend)

```bash
cd enterprise-workflow-agent
cp .env.example .env
# Edit .env with your local secrets / optional EWA_LLM_API_KEY
docker compose --env-file .env up --build -d
```
- Frontend (Nginx): `http://localhost:3000` (proxies `/api/` -> `backend:8080`)
- Backend API: `http://localhost:8080/api/v1/health`

*(See Section 7 for transparent notes regarding Docker host availability during build verification.)*

---

## 5. Verified Test & End-to-End Quality Report

All automated tests, static security scans, live API lifecycle checks, crash-recovery tests, and browser UI checks were independently verified:

| Verification Suite | Command / Method | Verified Result |
| :--- | :--- | :--- |
| **Backend Unit & Integration Tests** | `mvn clean test` (`enterprise-workflow-agent/backend`) | **13 / 13 JUnit 5 tests PASSED** (0 failures, 0 errors, 0 skipped) across 5 test classes (`DocumentParsersTest`, `AgentEvaluationSuiteIntegrationTest`, `WorkflowLifecycleAndGuardrailsIntegrationTest`, `SecurityTenantAndRateLimitIntegrationTest`, `WorkflowStateMachineAndApprovalOverrideTest`) |
| **Agent Evaluation Suite (8 Scenarios)** | JUnit + live `POST /api/v1/evaluation/run` & `/logs` UI | **8 / 8 scenarios PASSED** (`passRate=1.0`, `hitlGuardrailCompliant=true`, `duplicatePreventionCompliant=true`, `failureRecoveryCompliant=true`) |
| **Frontend Type-Check** | `npm run type-check` (`vue-tsc --noEmit`) | **PASS — 0 TypeScript errors** |
| **Frontend Unit & Component Tests** | `npm run test` (`vitest run`) | **14 / 14 Vitest tests PASSED** across 5 spec files (`WorkflowGraph.spec.ts`, `ApprovalsPage.spec.ts`, `client.spec.ts`, `auth.spec.ts`, `format.spec.ts`) |
| **Frontend Production Build** | `npm run build` (`vite build`) | **PASS — 1623 modules bundled cleanly** |
| **Live Full-Lifecycle E2E & Guardrails** | Live Spring Boot JAR + Vite proxy | Verified JWT auth, 401/403 RBAC, HTTP 429 rate limiting, `.exe` upload block (400), `OPERATOR` customer edit HITL gate (202), `CLIENT-E` full handover (`demo-run` -> `HUMAN_APPROVAL` -> bypass rejected `409` -> notice approved -> `WAIT_FOR_UPLOAD` -> multipart upload + SHA-256 duplicate block -> `/recheck` -> `FINAL_COMPLETION` approval -> `COMPLETED`), idempotency, and `CLIENT-C` manual classification auto-resume |
| **Real JVM Crash / Restart Recovery** | Interrupted `RUNNING` task injected into `./data/ewa-db` -> JAR restart | `WorkflowRecoveryService` recovered 1 interrupted task on startup, reconciled unfinished step, did **not** duplicate `LOAD_CUSTOMER`, progressed cleanly to `HUMAN_APPROVAL`, and logged `WORKFLOW_RECOVERY_TRIGGERED` audit event |
| **Live UI Browser Verification** | Headless Chrome @ `1440×960` across all 10 routes | **10 / 10 routes rendered real DB data** with **0 uncaught JS errors, 0 console errors, 0 failed API calls** |
| **Security & Secret Scan** | Full static scan across repo | **0 real API keys, tokens, or production credentials** committed |

---

## 6. Environment Variables Reference

| Variable | Default | Component | Description |
| :--- | :--- | :--- | :--- |
| `SPRING_PROFILES_ACTIVE` | `local` | Backend | `local` (file H2 PostgreSQL mode), `postgres` (Docker/local PG), `prod` (Railway PG), `test` (in-memory H2) |
| `PORT` | `8080` | Backend | HTTP listen port (automatically injected by Railway) |
| `SPRING_DATASOURCE_URL` | Profile-specific | Backend | JDBC URL (`jdbc:postgresql://host:port/db` required in `postgres`/`prod`) |
| `SPRING_DATASOURCE_USERNAME` | Profile-specific | Backend | Database username |
| `SPRING_DATASOURCE_PASSWORD` | Profile-specific | Backend | Database password |
| `EWA_JWT_SECRET` | Local dev default | Backend | HMAC-SHA256 JWT signing key (**must** override with random ≥32-char secret in production) |
| `EWA_JWT_EXPIRATION_MS` | `86400000` | Backend | Access token lifetime in milliseconds (24h) |
| `EWA_CORS_ORIGINS` | `https://workflow.tmakerchima.cn,http://localhost:5173,http://127.0.0.1:5173` | Backend | Comma-separated allowed CORS origins |
| `EWA_RATE_LIMIT_ENABLED` | `true` | Backend | Enable token-bucket API rate limiting |
| `EWA_RATE_LIMIT_PER_MINUTE` | `120` | Backend | Max API requests/min per user/IP before HTTP 429 |
| `EWA_LLM_MODE` | `demo` | Backend | `demo` (`DemoDeterministicLlmGateway`) or `openai` (Spring AI `ChatClient`) |
| `EWA_LLM_API_KEY` | *(empty)* | Backend | OpenAI-compatible API key (also falls back to `OPENAI_API_KEY`); if blank, transparently runs `demo` mode |
| `EWA_LLM_BASE_URL` | `https://api.openai.com` | Backend | OpenAI-compatible API base URL |
| `EWA_LLM_MODEL` | `gpt-4o-mini` | Backend | Chat model name for Spring AI |
| `EWA_LLM_TIMEOUT_MS` | `20000` | Backend | LLM call timeout (ms) |
| `EWA_LLM_MAX_RETRIES` | `3` | Backend | Max retries on transient/malformed LLM responses |
| `EWA_CONFIDENCE_THRESHOLD` | `0.75` | Backend | Classification confidence floor below which docs route to `WAITING_MANUAL_DOCUMENT_REVIEW` |
| `EWA_REQUIRE_APPROVAL_CUSTOMER_UPDATE` | `true` | Backend | Require `CUSTOMER_PROFILE_UPDATE` HITL approval on customer updates |
| `EWA_STEP_TIMEOUT_MS` | `15000` | Backend | Per-step execution timeout (ms) |
| `EWA_STEP_MAX_RETRIES` | `3` | Backend | Max step retries before transitioning to `FAILED` |
| `EWA_STEP_RETRY_BACKOFF_MS` | `150` | Backend | Base backoff delay between retries (ms) |
| `EWA_RECOVERY_ENABLED` | `true` | Backend | Enable automatic `WorkflowRecoveryService` on startup |
| `EWA_STORAGE_DIR` | `./storage/uploads` | Backend | Upload storage directory (mount Railway Volume here in prod) |
| `EWA_MAX_UPLOAD_SIZE` | `15MB` | Backend | Spring servlet multipart max file size |
| `EWA_MAX_FILE_SIZE_BYTES` | `15728640` | Backend | Application-level max upload size in bytes (15 MB) |
| `EWA_SEED_DEMO_DATA` | `true` | Backend | Run idempotent 5-client demo seeder on startup |
| `VITE_API_BASE_URL` | `/api/v1` | Frontend | Base URL for API calls (set to `https://<railway-domain>/api/v1` on Vercel) |
| `VITE_PROXY_TARGET` | `http://localhost:8080` | Frontend | Dev-only Vite proxy target for `/api` |
| `VITE_APP_TITLE` | `Enterprise Workflow Agent` | Frontend | Application title |

---

## 7. Known Limitations & Future Roadmap

We explicitly document current engineering boundaries and production expansion paths:

1. **Docker Daemon Not Present on Verification Host:** Docker CLI/daemon was unavailable on the local Windows build host, so `docker compose up --build` could not be executed locally. `docker-compose.yml`, `backend/Dockerfile`, `frontend/Dockerfile`, and `frontend/nginx.conf` were statically audited against Maven 3.9, Java 21, Node 22, Nginx 1.27, and Railway specifications.
2. **Demo Deterministic LLM Mode vs. Live OpenAI Key:** Without a user-supplied `EWA_LLM_API_KEY`, the backend transparently activates `DemoDeterministicLlmGateway` (`demo-deterministic-v1`). Setting `EWA_LLM_MODE=openai` + `EWA_LLM_API_KEY` activates live Spring AI `ChatClient` calls with zero code changes.
3. **Simulated External Notifications (`DemoNotificationAdapter`):** Client follow-up and accountant handover notifications are persisted to the `notifications` table with `adapterMode="DEMO_PERSISTED"`, `simulated=true`, and `status="SENT_SIMULATED"`. Real SMTP email, WeChat Work (企业微信), or DingTalk delivery can be plugged into `NotificationAdapter` without modifying workflow or HITL guardrails.
4. **Single-Service Architecture (No Redis / Microservices):** Rate limiting uses in-process token buckets and workflow execution runs inside the Spring Boot service without Redis or an external broker. For multi-replica horizontal scaling, add Redis-backed rate limiting and PostgreSQL `SELECT ... FOR UPDATE SKIP LOCKED` worker leases.
5. **Local Disk File Storage:** Uploaded files persist under `EWA_STORAGE_DIR` (`./storage/uploads`). Single-instance Railway deployments should attach a Railway Volume mounted at `/app/storage`; multi-instance deployments should swap `FileStorageService` to S3 / Cloudflare R2 / Alibaba OSS.
6. **OCR for Scanned Image Content:** Image uploads are validated with `ImageIO` (dimensions, format, corruption detection) and routed to manual classification review when filename/metadata confidence is low; full OCR (e.g., PaddleOCR / Vision LLM) is a clean future extension point.

---

## 8. Project Documentation Index

- [ARCHITECTURE.md](./ARCHITECTURE.md) — System architecture, stack rationale, ADR-001 (state machine vs Temporal/Camunda), security & observability design
- [WORKFLOW_DESIGN.md](./WORKFLOW_DESIGN.md) — 17-state machine, transition guards, 4 HITL gates, 10 tool JSON schemas, recovery & idempotency protocols
- [API_CONTRACT.md](./API_CONTRACT.md) — Complete `/api/v1` REST contract, enums, DTOs, error & pagination envelopes
- [DEPLOYMENT.md](./DEPLOYMENT.md) — Step-by-step Railway + PostgreSQL, Vercel, `workflow.tmakerchima.cn` DNS, and Docker Compose guide
- [DEMO_GUIDE.md](./DEMO_GUIDE.md) — End-to-end live walkthrough & technical showcase script
- [PROJECT_PLAN.md](./PROJECT_PLAN.md) & [TASKS.md](./TASKS.md) — Milestones M1–M6 and verified completion checklist
