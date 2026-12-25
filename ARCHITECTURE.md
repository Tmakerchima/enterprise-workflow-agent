# Enterprise Workflow Agent — System Architecture

---

## 1. High-Level Architecture Diagram

```mermaid
flowchart TB
    subgraph ClientLayer["Client Layer (Browser / Vercel CDN)"]
        UI["Vue 3 + TypeScript + Tailwind SPA"]
        Router["Vue Router 4 + Pinia State"]
        UI --> Router
    end

    subgraph EdgeLayer["Edge & Security Layer"]
        Nginx["Nginx / Vercel Edge Rewrites"]
        CORS["CORS Policy Filter"]
        RateLimit["Token-Bucket Rate Limiter (429)"]
        JWT["Spring Security Stateless JWT + RBAC"]
        Tenant["Organization Tenant Isolation Context"]
        Nginx --> CORS --> RateLimit --> JWT --> Tenant
    end

    subgraph AppLayer["Spring Boot 3 Modular Backend (Java 21)"]
        API["REST API Controllers (/api/v1)"]
        CustSvc["Customer & Checklist Service"]
        DocSvc["Document Ingestion & Parser Service"]
        ApprovalSvc["Human-in-the-Loop Approval Service"]
        EvalSvc["Agent Evaluation Suite (8 Scenarios)"]
        AuditSvc["Audit & Observability Service"]

        subgraph EngineLayer["Deterministic Stateful Workflow Engine"]
            SM["State Machine Transition Validator (17 States)"]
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
            LlmRouter["LlmGateway Interface"]
            SpringAI["SpringAiLlmGateway (Spring AI ChatClient -> OpenAI)"]
            DemoLLM["DemoDeterministicLlmGateway (Explicit Fallback)"]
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
        DB[("PostgreSQL 16 / Persistent H2 PostgreSQL-Mode + Flyway")]
        FS[("File Storage (./storage/uploads or Volume)")]
        Parsers["Apache PDFBox / Apache POI / CSV / ImageIO"]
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

---

## 2. Technology Stack Decisions

| Layer | Technology | Rationale |
| :--- | :--- | :--- |
| **Backend Runtime** | Java 21 LTS + Spring Boot 3.4.x + Maven | Strong static typing, virtual-thread readiness, mature enterprise ecosystem, deterministic transactional consistency. |
| **AI Framework** | Spring AI (`ChatClient`, structured output & tool metadata) | Native Spring Boot integration for structured LLM responses (`classifyDocument`, `createNotification`) with clean fallback to `DemoDeterministicLlmGateway` when no API key is configured. |
| **Workflow Engine** | Custom Spring-managed Persistent State Machine | See Section 3 for detailed ADR justifying this over Temporal / Camunda. |
| **Persistence & Migrations** | Spring Data JPA + Flyway + PostgreSQL 16 (and file-backed H2 PostgreSQL mode in `local` profile) | Schema-versioned relational integrity for workflow states, step logs, idempotency keys, approvals, and audit trails. |
| **Document Parsing** | Apache PDFBox, Apache POI (DOCX/XLSX), OpenCSV / Java CSV reader, `javax.imageio.ImageIO` | Genuine binary/text parsing with structural corruption detection (zero mocked parsing). |
| **Security** | Spring Security 6 + Stateless JWT (`jjwt`) + BCrypt | Industry-standard stateless API authentication with RBAC (`ADMIN`, `OPERATOR`, `ACCOUNTANT`) and organization-level tenant isolation. |
| **Frontend** | Vue 3 (`<script setup lang="ts">`) + TypeScript + Vite + Tailwind CSS + Pinia + Vue Router 4 + `lucide-vue-next` | Rapid, strongly-typed reactive UI ideal for live workflow graph inspection, split-pane approval review, and real-time observability tables. |
| **Deployment** | Frontend on Vercel (`https://workflow.tmakerchima.cn`); Backend + PostgreSQL on Railway; Docker Compose for self-hosting | Low-cost, zero-ops cloud deployment with clean container portability. |

---

## 3. Architectural Decision Record (ADR-001): Deterministic Spring State Machine vs. Temporal / Camunda

### Context
Enterprise Workflow Agent requires durable multi-step workflow execution, long-running pauses waiting for human approvals or client document uploads, retries with backoff, strict idempotency, step-level auditability, and recovery after backend crashes/restarts — all deployable cleanly as a single backend service + PostgreSQL database on Railway.

### Decision
Build a **deterministic, database-backed Spring-managed state-machine workflow engine** inside the backend rather than introducing Temporal Server or Camunda Zeebe/Engine as external infrastructure.

### Justification
1. **Single-Database Transactional Integrity (ACID):** Workflow state transitions (`workflow_tasks`), step execution logs (`workflow_step_executions`), idempotency keys (`idempotency_records`), approval requests (`approval_requests`), and business domain writes (`notifications`, `customers`) commit inside the **same PostgreSQL transaction**. There is zero distributed dual-write problem between an external workflow cluster and the business database.
2. **Railway & Local Footprint:** Temporal requires multiple server roles, Elasticsearch/visibility stores, and worker processes; Camunda 8 requires Zeebe brokers and Operate. Running them on Railway increases cost, cold-start complexity, and operational failure modes disproportionately for an SME tax-firm document handover platform.
3. **Full Enterprise Reliability Guarantees Retained:**
   - **Durability:** Every state transition and step execution is flushed to relational storage before moving to the next state.
   - **Explicit Transition Graph:** Illegal state jumps are rejected by an immutable transition table (`WorkflowTransitionValidator`).
   - **Idempotency:** Every side-effecting step/tool writes a unique `idempotency_key` (`{taskId}:{stepName}:{cycle}`) checked inside a transaction before execution.
   - **Retry & Timeout:** Bounded retries with backoff protect against transient LLM/tool failures; malformed LLM JSON triggers schema-validated retries and safe failure.
   - **Human-in-the-Loop Pause/Resume:** Tasks suspend cleanly in `HUMAN_APPROVAL`, `WAITING_MANUAL_DOCUMENT_REVIEW`, or `WAIT_FOR_UPLOAD` without holding threads or memory.
   - **Crash Recovery:** `WorkflowRecoveryService` runs on `ApplicationReadyEvent`, detects any tasks stranded in `RUNNING` (or steps left in `RUNNING` due to abrupt JVM termination), reconciles step state, and resumes execution from the exact safe checkpoint without duplicating completed steps.
4. **Evolution Path:** Because workflow execution is decoupled behind `WorkflowEngineService` and typed `AgentTool<I, O>` abstractions, scaling to multi-instance horizontal workers later only requires PostgreSQL `SELECT ... FOR UPDATE SKIP LOCKED` lease locking or swapping the orchestrator adapter.

---

## 4. Database Profile Strategy & Crash Recovery Transparency

To guarantee zero-friction local execution while preserving 100% PostgreSQL production compatibility:

| Spring Profile | JDBC Datasource | Flyway Migrations | Use Case |
| :--- | :--- | :--- | :--- |
| `prod` / `postgres` | PostgreSQL 16 (`SPRING_DATASOURCE_URL`) | `db/migration/V1__init_schema.sql` | Railway production & Docker Compose |
| `local` (default) | Persistent file-backed H2 (`jdbc:h2:file:./data/ewa-db;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH`) | **Same** `V1__init_schema.sql` | Local dev & real JVM crash-recovery verification without requiring external DB credentials |
| `test` | In-memory H2 (`MODE=PostgreSQL`) | **Same** `V1__init_schema.sql` | Fast isolated JUnit 5 test suite |

Flyway SQL in `V1__init_schema.sql` uses strict ANSI/PostgreSQL-compatible DDL (avoiding vendor-only triggers/extensions that break H2 PostgreSQL mode) so schema integrity is verified continuously across all profiles.

---

## 5. Security, Tenant Isolation, Rate Limiting & File Safety

### 5.1 Authentication & RBAC
- Stateless JWT signed with HMAC-SHA256 (`EWA_JWT_SECRET`, minimum 256-bit key in production).
- Passwords hashed with BCrypt.
- Roles and permissions:
  - `ADMIN`: Full access across organization — manage users/settings/policies, approve all 4 approval types, force/cancel tasks, run evaluations, manage customers/documents.
  - `OPERATOR`: Create/run/resume/recheck tasks, upload documents, confirm document classifications, propose customer updates (routed through `CUSTOMER_PROFILE_UPDATE` HITL approval), approve `SEND_CLIENT_NOTIFICATION` (or submit for approval depending on policy).
  - `ACCOUNTANT`: Read customers/documents/tasks/logs, confirm document classifications, approve `FINAL_COMPLETION` & `SEND_CLIENT_NOTIFICATION`, receive accountant handover notifications.
- Public routes strictly limited to: `GET /api/v1/health`, `GET /actuator/health`, `POST /api/v1/auth/login`. Every other `/api/v1/**` route requires a valid `Authorization: Bearer <token>`.

### 5.2 Multi-Tenant Organization Isolation
- Every domain table (`users`, `customers`, `customer_document_requirements`, `documents`, `workflow_tasks`, `workflow_step_executions`, `approval_requests`, `notifications`, `tool_call_logs`, `llm_call_logs`, `audit_logs`, `system_policies`) carries a non-null `organization_id`.
- `TenantContext` extracts `organizationId` from the verified JWT principal on every request.
- All JPA queries and mutation checks explicitly scope by `organizationId`. Attempting to access a resource belonging to another organization returns `404 Not Found` (preventing cross-tenant enumeration).

### 5.3 API Rate Limiting
- Servlet filter (`RateLimitingFilter`) implements a configurable per-key (authenticated username or client IP) token-bucket rate limiter (`EWA_RATE_LIMIT_PER_MINUTE`, default `120` requests/min).
- Exceeding the bucket immediately returns `HTTP 429 Too Many Requests` with standard error envelope (`code: "RATE_LIMIT_EXCEEDED"`) and `Retry-After` header.

### 5.4 File Upload Validation & Storage Safety
- Max upload size enforced at both Spring multipart config and application validator (`EWA_MAX_UPLOAD_SIZE_MB=15`).
- Strict extension allowlist: `pdf`, `docx`, `xlsx`, `csv`, `png`, `jpg`, `jpeg`, `webp`.
- Filenames are sanitized and stored under UUID-prefixed paths inside `EWA_STORAGE_DIR` (preventing path traversal attacks like `../../`).
- SHA-256 hash computed on upload to detect exact duplicate files within `(organizationId, customerId, billingPeriod)`.

### 5.5 Observability & Auditability
Four dedicated persistent telemetry streams power the Logs & Reliability Console:
1. **`workflow_step_executions`**: Every state entry, attempt count, duration, sanitized input/output summaries, error messages, and idempotency keys.
2. **`tool_call_logs`**: Every invocation of the 10 business tools with validated JSON arguments, output summary, latency, status, caller context, and idempotency key.
3. **`llm_call_logs`**: Provider/mode (`openai` vs `demo`), model name, task/document link, prompt/completion/total tokens, latency ms, structured-output schema validation pass/fail, and retry count.
4. **`audit_logs`**: Immutable ledger of authentication events, customer profile edits, document uploads/confirmations, workflow triggers/recoveries, approval decisions, and policy changes.

---

## 6. Deployment Topology

- **Frontend (`https://workflow.tmakerchima.cn`)**: Deployed on Vercel from `enterprise-workflow-agent/frontend/` using `vercel.json` SPA rewrites and `VITE_API_BASE_URL` pointing to the Railway backend HTTPS origin.
- **Backend + PostgreSQL**: Deployed on Railway using `enterprise-workflow-agent/railway.toml` + `backend/Dockerfile` connected to a managed Railway PostgreSQL 16 plugin, with `/api/v1/health` health checks and CORS explicitly allowing `https://workflow.tmakerchima.cn`.
- **Self-Hosted / Local Container Stack**: `enterprise-workflow-agent/docker-compose.yml` provisions `postgres` (PostgreSQL 16), `backend` (Spring Boot `:8080`), and `frontend` (Nginx `:3000 -> :80` proxying `/api/` to `backend:8080`).
