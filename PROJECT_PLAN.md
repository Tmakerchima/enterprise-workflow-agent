# Enterprise Workflow Agent — Project Plan

> **Domain:** Enterprise AI Business Process Automation Platform simulating a Chinese tax & accounting firm's (财税代理记账机构) monthly client financial document handover workflow.  
> **Architecture:** Java 21 + Spring Boot 3.4.1 + Spring AI 1.0.0 + Deterministic Persistent State-Machine Workflow Engine + PostgreSQL 16 (with persistent local H2 PostgreSQL-mode profile) + Vue 3 + TypeScript + Tailwind CSS.

---

## 1. Vision & Scope

Enterprise Workflow Agent (EWA) solves a high-frequency, high-risk operational workflow in Chinese tax & accounting agencies: collecting, inspecting, classifying, validating, and chasing monthly client financial documents (银行流水, 发票, 销售明细, 采购明细, 工资表, 合同) across dozens of SME clients before monthly tax filing.

Unlike toy chat-loop agents that hallucinate state or execute side effects uncontrollably, EWA enforces:
- **Deterministic Stateful Execution:** Every workflow run progresses through an explicit, persisted 17-state machine with validated transitions, per-step execution history, idempotency keys, retries, timeouts, and automatic startup crash recovery.
- **Controlled AI Intelligence:** Spring AI (`ChatClient`) handles unstructured document classification and Chinese client follow-up drafting with strict structured-output validation and an explicitly labeled `DemoDeterministicLlmGateway` (`demo-deterministic-v1`) fallback when no LLM API key is configured.
- **Strict Human-in-the-Loop (HITL) Guardrails:** High-impact actions (`SEND_CLIENT_NOTIFICATION`, `FINAL_COMPLETION`, `CUSTOMER_PROFILE_UPDATE`, `TASK_STATUS_OVERRIDE`) are enforced at the backend domain/tool layer and cannot be bypassed (`ApprovalRequiredException`, HTTP 409).
- **Full Enterprise Observability & Security:** JWT + RBAC (`ADMIN`, `OPERATOR`, `ACCOUNTANT`), organization-level tenant isolation, token-bucket API rate limiting (HTTP 429), upload validation, step/tool/LLM/audit logging, and an 8-scenario Agent Evaluation Suite.

---

## 2. Milestones (M1 – M6)

| Milestone | Name | Key Deliverables | Completion Criteria & Verified Results | Status |
| :--- | :--- | :--- | :--- | :--- |
| **M1** | Architecture, Workflow Design & API Contract | `PROJECT_PLAN.md`, `ARCHITECTURE.md`, `WORKFLOW_DESIGN.md`, `TASKS.md`, `API_CONTRACT.md`, Docker/Railway/Vercel/Env configs | Mermaid `flowchart TB` & `stateDiagram-v2` diagrams validated; unambiguous `/api/v1` contract; 10 tool schemas; 4 HITL gates; consistent DevOps manifests | **Completed** |
| **M2** | Backend Foundation, Security & Data Layer | Spring Boot 3.4.1, Flyway `V1__init_schema.sql` (14 tables), `local`/`postgres`/`prod`/`test` profiles, JWT + RBAC + tenant isolation, rate limiter, audit logs, Customer & Document CRUD + real file parsers (PDFBox 3.0.4, POI 5.4.0, Commons CSV 1.13.0, ImageIO) | Flyway migrates cleanly; `DocumentParsersTest` (4/4) & `SecurityTenantAndRateLimitIntegrationTest` (3/3) passed; SHA-256 duplicate, corruption & wrong-period detection verified | **Completed** |
| **M3** | Stateful Workflow Engine, 10 Tools, HITL & Spring AI | 17-state deterministic engine, `WorkflowStepExecution` persistence, `idempotency_records`, retries/timeouts, `WorkflowRecoveryService`, 10 typed `AgentTool`s, `SpringAiLlmGateway` + `DemoDeterministicLlmGateway`, `DemoNotificationAdapter`, 5-client Demo Data Seeder with 15 real physical files | `WorkflowLifecycleAndGuardrailsIntegrationTest` (3/3) & `WorkflowStateMachineAndApprovalOverrideTest` (2/2) passed; HITL non-bypass, idempotency, and real JVM restart recovery verified | **Completed** |
| **M4** | Agent Evaluation Suite & Backend Test Harness | `AgentEvaluationService` (`/api/v1/evaluation/scenarios`, `/api/v1/evaluation/run`), JUnit 5 suite (`mvn clean test`) | **13/13 JUnit 5 tests passed (0 failures, 0 skipped)**; **8/8 Agent Evaluation scenarios passed** (`passRate=1.0`) both in JUnit and live server HTTP/UI execution | **Completed** |
| **M5** | Enterprise Frontend SaaS (10 Pages) | Vue 3.5 + TypeScript 5.7 + Vite 6 + Tailwind CSS 3 + Pinia + Vue Router 4: Landing, Dashboard, Customers, Customer Detail, Document Center, Tasks, Workflow Execution Detail (interactive state graph + inspector), Approval Center, Logs & Evaluation Console, Settings; Vitest suite | All 10 pages wired 100% to real `/api/v1` endpoints; `vue-tsc --noEmit` (0 errors), **14/14 Vitest tests passed**, `vite build` (1623 modules) passed; 10/10 routes verified in headless Chrome @ 1440×960 with 0 console/API errors | **Completed** |
| **M6** | End-to-End Verification & Production Documentation | Static/security audit, live full-lifecycle E2E verification, real JVM crash-recovery test, `README.md`, `DEPLOYMENT.md`, `DEMO_GUIDE.md` | Zero secrets leaked; full `CLIENT-E` handover lifecycle, `CLIENT-C` manual review, real JVM restart recovery, and 8/8 live evaluation run verified; complete production docs delivered | **Completed** |

---

## 3. Verified Execution Summary

- **Backend Automated Suite (`mvn clean test`):** **13/13 JUnit 5 tests passed** (0 failures, 0 errors, 0 skipped) across `DocumentParsersTest` (4), `AgentEvaluationSuiteIntegrationTest` (1 covering all 8/8 scenarios), `WorkflowLifecycleAndGuardrailsIntegrationTest` (3), `SecurityTenantAndRateLimitIntegrationTest` (3), and `WorkflowStateMachineAndApprovalOverrideTest` (2).
- **Frontend Automated Suite (`Node v22.14.0`):** `npm run type-check` (0 errors), `npm run test` (**14/14 Vitest tests passed** across 5 spec files), `npm run build` (**1623 modules** bundled cleanly).
- **Live End-to-End Integration Verification:**
  - Verified `/api/v1/health`, JWT login, 401/403 RBAC enforcement, `CUSTOMER_PROFILE_UPDATE` HTTP 202 approval gating, and invalid `.exe` upload rejection (`400 INVALID_FILE_EXTENSION`).
  - Verified full `CLIENT-E` (`2026-12`) lifecycle: `demo-run` -> `HUMAN_APPROVAL` -> bypass attempts rejected (`409`) -> `SEND_CLIENT_NOTIFICATION` approved -> `DemoNotificationAdapter` persisted simulated notice (`simulated=true`) -> `WAIT_FOR_UPLOAD` -> multipart supplemental upload + duplicate SHA-256 detection -> `/recheck` (`cycleNumber=2`) -> `HUMAN_APPROVAL (FINAL_COMPLETION)` -> approved by `accountant` -> `notifyAccountant` executed once -> `COMPLETED` (duplicate approval blocked with `409`).
  - Verified `CLIENT-C` manual classification confirmation auto-resuming from `WAITING_MANUAL_DOCUMENT_REVIEW` to `HUMAN_APPROVAL`.
  - Verified **real JVM restart crash recovery** against persistent `./data/ewa-db`: injected interrupted mid-flight `RUNNING` task, restarted packaged JAR, confirmed `WorkflowRecoveryService` recovered the task without duplicating `LOAD_CUSTOMER` and recorded `WORKFLOW_RECOVERY_TRIGGERED` audit log.
  - Verified live `POST /api/v1/evaluation/run`: **8/8 scenarios passed** (`hitlGuardrailCompliant=true`, `duplicatePreventionCompliant=true`, `failureRecoveryCompliant=true`).
  - Verified all 10 live frontend routes in headless Chrome (`1440×960`) with **0 uncaught JS errors, 0 console errors, 0 failed API calls**.

---

## 4. Known Limitations & Engineering Transparency Tracker

| Area | Current Status / Limitation | Mitigation & Production Path |
| :--- | :--- | :--- |
| **Local Docker Runtime** | Docker CLI / daemon was not installed on the build/verification host, so `docker compose up --build` could not be executed locally. | `backend/Dockerfile`, `frontend/Dockerfile`, `frontend/nginx.conf`, and `docker-compose.yml` were statically audited against Maven/Vite/Nginx/Railway specifications and aligned 100% with `application.yml`. |
| **Database Profiles** | Production and Docker Compose use **PostgreSQL 16 + Flyway**. For zero-credential local execution and real JVM crash-recovery testing, the default `local` Spring profile uses persistent file-backed H2 (`./data/ewa-db`) in `MODE=PostgreSQL` executing the exact same Flyway `V1__init_schema.sql`. | Activate `SPRING_PROFILES_ACTIVE=postgres` or `prod` with `SPRING_DATASOURCE_URL=jdbc:postgresql://...` for PostgreSQL 16. |
| **LLM Execution Mode** | Live Spring AI OpenAI calls (`SpringAiLlmGateway`) require `EWA_LLM_MODE=openai` and `EWA_LLM_API_KEY`. When unset, the system transparently uses `DemoDeterministicLlmGateway` (`demo-deterministic-v1`). | Active mode and fallback status are explicitly exposed in `/api/v1/health`, `/api/v1/settings/runtime`, every `llm_call_logs` record, and the Settings/Logs UI. |
| **External Notification Delivery** | Outbound client notifications use `DemoNotificationAdapter` (`adapterMode="DEMO_PERSISTED"`, `simulated=true`, `status="SENT_SIMULATED"`) persisted in PostgreSQL/H2 rather than sending live SMTP emails or WeChat Work messages. | Clean adapter boundary (`NotificationAdapter`) allows plugging in SMTP/WeChat Work/DingTalk providers without touching workflow/HITL logic; UI explicitly badges notifications as simulated. |
| **Single-Service Architecture & Local Disk Uploads** | Deployed as a modular single backend service with in-process token-bucket rate limiting and local disk uploads (`EWA_STORAGE_DIR=./storage/uploads`) — no Redis or S3 dependency required for single-instance Railway deployment. | For multi-instance horizontal scaling, mount a Railway Volume or swap `FileStorageService` to S3/R2, replace in-memory rate-limit buckets with Redis, and add PostgreSQL `SKIP LOCKED` worker leases. |
| **Cloud Deployment Execution** | Target production deployment is Vercel (`https://workflow.tmakerchima.cn`) + Railway (Spring Boot + Railway PostgreSQL). Live cloud pushes require user-authenticated Railway/Vercel sessions. | `railway.toml`, `frontend/vercel.json`, `.env.example`, and `DEPLOYMENT.md` provide exact, verified production instructions without touching apex domain `tmakerchima.cn`. |
