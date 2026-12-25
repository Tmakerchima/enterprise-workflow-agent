# Enterprise Workflow Agent — Task Checklist

## M1: Architecture, Contracts & DevOps Manifests (`architect`) — COMPLETED
- [x] `PROJECT_PLAN.md` — Milestones M1–M6, scope, verification plan, verified execution summary, limitations tracker
- [x] `ARCHITECTURE.md` — Mermaid `flowchart TB` architecture diagram, stack choices, ADR-001 (deterministic Spring state machine vs Temporal/Camunda), security/tenant/rate-limit/observability design
- [x] `WORKFLOW_DESIGN.md` — Mermaid `stateDiagram-v2` (17 states), transition guards, 4 HITL gates, 10 typed Tool JSON schemas, retry/timeout/idempotency/crash-recovery protocols
- [x] `API_CONTRACT.md` — Exact `/api/v1` endpoints, enums, DTO JSON contracts, pagination & error envelopes, demo credentials
- [x] `TASKS.md` — Actionable milestone checklist
- [x] `.gitignore`, `.env.example`, `docker-compose.yml`, `railway.toml`, `backend/Dockerfile`, `frontend/Dockerfile`, `frontend/nginx.conf`, `frontend/vercel.json`

## M2: Backend Foundation, Security, Customers & Document Parsers (`backend`) — COMPLETED
- [x] Spring Boot 3.4.1 + Java 21 + Maven `pom.xml` with Spring AI 1.0.0, Spring Security, JPA, Flyway, PostgreSQL, H2, PDFBox 3.0.4, Apache POI 5.4.0, Commons CSV 1.13.0, JJWT 0.12.6
- [x] `application.yml` + `local` (persistent file-backed H2 PostgreSQL mode), `postgres`, `prod`, and `test` profiles
- [x] Flyway `V1__init_schema.sql` with all 14 PostgreSQL-compatible tables (`organizations`, `users`, `customers`, `customer_document_requirements`, `documents`, `workflow_tasks`, `workflow_step_executions`, `approval_requests`, `notifications`, `tool_call_logs`, `llm_call_logs`, `audit_logs`, `idempotency_records`, `system_policies`)
- [x] JWT Auth (`/api/v1/auth/login`, `/api/v1/auth/me`), RBAC (`ADMIN`, `OPERATOR`, `ACCOUNTANT`), organization tenant isolation across all repositories/services
- [x] Token-bucket API Rate Limiter (HTTP 429 `RATE_LIMIT_EXCEEDED`) & CORS config (`https://workflow.tmakerchima.cn`, `http://localhost:5173`, `EWA_CORS_ORIGINS`)
- [x] Customer CRUD + Monthly Required Document Checklist + `CUSTOMER_PROFILE_UPDATE` HITL approval gate (HTTP 202)
- [x] Document upload validation (`15MB` / `15728640` bytes, extension allowlist), disk storage (`./storage/uploads`), SHA-256 duplicate detection, versioning, preview & binary download endpoints
- [x] Real parsers: PDFBox (PDF + corruption detection), POI (DOCX/XLSX + corruption detection), Commons CSV reader, ImageIO (PNG/JPG/WEBP + corruption detection)
- [x] Manual classification confirmation (`POST /api/v1/documents/{id}/confirm-classification`) with optional task auto-resume

## M3: Stateful Workflow Engine, 10 Tools, HITL, Spring AI & Demo Seeder (`backend`) — COMPLETED
- [x] Deterministic 17-state `WorkflowStateMachine` with validated transition guards
- [x] Step Executor with committed `WorkflowStepExecution` persistence, bounded retry, timeout, and `idempotency_records` deduplication
- [x] `WorkflowRecoveryService` on `ApplicationReadyEvent` + `/run`, `/resume`, `/retry`, `/recheck`, `/request-status-override`, `/demo-run`
- [x] 10 typed `AgentTool<I, O>` implementations with `tool_call_logs` recording
- [x] `SpringAiLlmGateway` (Spring AI `ChatClient` structured output + `@Tool` definitions) + `DemoDeterministicLlmGateway` (`demo-deterministic-v1`) + `RoutingLlmGateway` + `llm_call_logs`
- [x] Strict HITL enforcement for all 4 approval types (`SEND_CLIENT_NOTIFICATION`, `FINAL_COMPLETION`, `CUSTOMER_PROFILE_UPDATE`, `TASK_STATUS_OVERRIDE`) throwing `ApprovalRequiredException` (HTTP 409) on bypass
- [x] `DemoNotificationAdapter` (`adapterMode="DEMO_PERSISTED"`, `simulated=true`, `status="SENT_SIMULATED"`)
- [x] Idempotent `DemoDataSeeder`: 华信财税服务有限公司 (`HUAXIN-TAX`), 3 demo users, 5 fictional clients (`CLIENT-A`–`CLIENT-E`), 15 real physical files on disk, 5 pre-seeded workflow tasks across key states
- [x] Dashboard stats, Logs endpoints (`steps`, `tools`, `llm`, `audit`), Settings (`runtime`, `policies`)

## M4: Agent Evaluation Suite & Backend Tests (`backend`) — COMPLETED
- [x] `AgentEvaluationService` (`GET /api/v1/evaluation/scenarios`, `POST /api/v1/evaluation/run`) executing all 8 scenarios in an isolated sandbox organization
- [x] JUnit 5 test suite: all 8 evaluation scenarios, HITL non-bypass, idempotency, crash/restart recovery, real parsers, RBAC/tenant isolation, rate limiting
- [x] Verified `mvn clean test` passes **13/13 JUnit 5 tests (0 failures, 0 errors, 0 skipped)** and packaged JAR boots cleanly with `/api/v1/health` 200 OK

## M5: Enterprise Frontend SaaS (`frontend`) — COMPLETED
- [x] Vite 6 + Vue 3.5 + TypeScript 5.7 + Tailwind CSS 3 + Pinia + Vue Router 4 + Lucide setup + real `/api/v1` API client (`VITE_API_BASE_URL`, dev proxy via `VITE_PROXY_TARGET`)
- [x] Auth login page (`/login`) with one-click Demo Account fill buttons & JWT route guards
- [x] Page 1: Landing Page (`/`)
- [x] Page 2: Dashboard (`/dashboard`) with real DB metrics + "一键运行 Demo 工作流" button
- [x] Page 3: Customer Management (`/customers`) with create/edit & HITL approval-gate UX
- [x] Page 4: Customer Detail (`/customers/:id`) with interactive required document checklist & task launcher
- [x] Page 5: Document Center (`/documents`) with multipart dropzone, preview drawer, AI confidence bar, anomaly warnings & manual classification form
- [x] Page 6: Workflow Task List (`/tasks`) with filters, create modal & action buttons
- [x] Page 7: Workflow Execution Detail (`/tasks/:id`) — Hero interactive state machine node graph (1440px responsive & historical-state verified), Step Inspector panel, context-aware HITL/manual-review/upload-recheck/retry actions & multi-cycle step history table
- [x] Page 8: Human Approval Center (`/approvals`) — split master-detail view, editable notice draft with Demo Adapter badge, Current vs Proposed JSON diff, Approve/Reject actions
- [x] Page 9: Execution Logs & Agent Reliability (`/logs`) — Step, Tool, LLM, Audit logs + 8-scenario Agent Evaluation runner
- [x] Page 10: Settings (`/settings`) — Runtime status, approval policy toggles, upload/rate-limit config, user/RBAC info
- [x] Verified `vue-tsc --noEmit` (0 errors), Vitest (**14/14 tests passed** across 5 files), and `vite build` (1623 modules, 0 errors)

## M6: Verification & Final Documentation (`verifier` & `architect`) — COMPLETED
- [x] Static & security audit (zero real secrets, valid Mermaid diagrams, consistent Docker/Railway/Vercel/Flyway manifests)
- [x] Full backend test suite (13/13 JUnit 5) & frontend build/tests (14/14 Vitest) independently verified by `verifier`
- [x] Live E2E walkthrough verified (auth/RBAC, `CLIENT-E` full lifecycle, HITL non-bypass & approval, upload + duplicate detection + recheck, `FINAL_COMPLETION` approval, idempotency, `CLIENT-C` manual review, real JVM restart crash recovery, live 8/8 evaluation run, 10/10 live Chrome routes with 0 console/API errors)
- [x] Final `README.md`, `DEPLOYMENT.md`, `DEMO_GUIDE.md` written with verified outputs & transparent limitations (`architect`)
- [x] Final `.env.example`, `docker-compose.yml`, `railway.toml`, `PROJECT_PLAN.md`, `TASKS.md` synced (`architect`)
