# Enterprise Workflow Agent — Live Product & Technical Demo Guide

This walkthrough demonstrates the complete capabilities of **Enterprise Workflow Agent** in ~10 minutes — ideal for product demos, technical interviews, and stakeholder reviews.

---

## 0. Demo Accounts & Pre-Seeded Dataset

On first boot, `DemoDataSeeder` idempotently creates organization **`华信财税服务有限公司`** (`HUAXIN-TAX`), **3 RBAC accounts**, **5 realistic fictional clients**, **15 real physical files** on disk (genuine PDF, XLSX, DOCX, CSV, PNG, and an intentionally corrupted PDF), and **5 pre-seeded tasks** covering every major workflow state.

### Demo Accounts (One-Click Fill Available on `/login`)

| Username | Password | Role | Display Name | Suggested Demo Role |
| :--- | :--- | :--- | :--- | :--- |
| `admin` | `Admin@123` | `ADMIN` | 陈志明（系统管理员） | Full walkthrough, settings/policies, evaluations, approvals |
| `operator` | `Operator@123` | `OPERATOR` | 李思琪（客户专员） | Upload docs, trigger rechecks, demonstrate HITL customer edit gating |
| `accountant` | `Accountant@123` | `ACCOUNTANT` | 王敏（主办会计） | Final completion approval & receiving accountant handover notices |

### The 5 Seeded Fictional Clients (`2026-12` Billing Period)

| Code | Client Name | Seeded Physical Files | Initial Task State | What It Showcases |
| :--- | :--- | :--- | :--- | :--- |
| `CLIENT-A` | 星辰精密制造有限公司 | `2026-12_invoice_summary.xlsx`, `2026-12_sales_record.csv` (missing Bank Statement & Payroll) | `HUMAN_APPROVAL` | Pre-populated Approval Center item (`SEND_CLIENT_NOTIFICATION`) ready immediately |
| `CLIENT-B` | 蓝海跨境电商科技有限公司 | 4 complete files: CMB PDF statement, VAT XLSX, sales CSV, payroll DOCX | `COMPLETED` | End-to-end completed task with full step history & accountant notification |
| `CLIENT-C` | 禾风餐饮连锁管理有限公司 | Corrupted PDF (`2026-12_bank_statement_corrupted.pdf`), unrecognizable mobile scan (`scan_img_0091.png`), invoice XLSX | `WAITING_MANUAL_DOCUMENT_REVIEW` | Real PDFBox corruption detection + low-confidence manual classification gate |
| `CLIENT-D` | 智联云软件技术有限公司 | Duplicate XLSX invoices (identical SHA-256), wrong-month `2026-11_bank_statement.pdf`, SaaS contract DOCX | `WAIT_FOR_UPLOAD` | SHA-256 deduplication + cross-period (`2026-11` vs `2026-12`) exclusion + simulated notice sent |
| `CLIENT-E` | 康泰医疗器械贸易有限公司 | `2026-12_bank_statement_boc.pdf`, `2026-12_medical_invoices.xlsx` (missing Sales & Purchase records) | `START` (ready for live run) | Target client for **One-Click Live Demo Run** (`POST /api/v1/tasks/demo-run`) |

---

## Act 1: Landing Page, Login & Live Dashboard (1 min)

1. Open `http://localhost:5173` (or `https://workflow.tmakerchima.cn`) to inspect the SaaS **Landing Page** (`/`) presenting the monthly tax handover problem, deterministic pipeline preview, and 4 architectural pillars.
2. Click **进入工作台 / 登录** -> on `/login`, click the **Admin (`admin` / `Admin@123`)** quick-fill button and sign in.
3. On **Dashboard (`/dashboard`)**, highlight that every metric card (`Total Tasks`, `Waiting Human`, `Pending Approvals`, `Completed`, `Avg Duration`) is aggregated live from the database (zero hardcoded frontend numbers).
4. Click the prominent **「一键运行 Demo 工作流」(Run Demo Workflow)** button.
   - This calls `POST /api/v1/tasks/demo-run` on `CLIENT-E` (`康泰医疗器械贸易有限公司`, `2026-12`), runs the deterministic engine step-by-step live, and automatically navigates you to `/tasks/:id`.

---

## Act 2: Hero Showcase — Interactive Workflow Execution Graph & Step Inspector (2 min)

On **Workflow Execution Detail (`/tasks/:id`)** for the newly created `CLIENT-E` task:

1. Point out the **17-state interactive visual workflow graph**:
   - `START -> LOAD_CUSTOMER -> LOAD_REQUIREMENTS -> INSPECT_DOCUMENTS -> CLASSIFY_DOCUMENTS -> VALIDATE_COMPLETENESS -> GENERATE_MISSING_LIST -> GENERATE_NOTIFICATION` are all **green (Succeeded)** with real millisecond durations.
   - Execution is **paused in pulsing amber at `HUMAN_APPROVAL`** — proving the AI agent **refused to send an unapproved external notice**!
2. Click individual nodes in the graph (`INSPECT_DOCUMENTS`, `CLASSIFY_DOCUMENTS`, `VALIDATE_COMPLETENESS`, `GENERATE_NOTIFICATION`) to update the **Step Inspector Panel**:
   - Inspect formatted `Input Summary` & `Output Summary` JSON, `attempt` count, `idempotencyKey`, exact timestamps, and linked **Tool Calls** (`classifyDocument`, `generateMissingReport`, `createNotification`) and **LLM Observability** entries (`demo-deterministic-v1` or live Spring AI model, tokens, latency, structured JSON validity).
3. Scroll to the **Missing Report** card showing `SALES_RECORD` and `PURCHASE_RECORD` accurately identified as missing while `BANK_STATEMENT` (PDFBox) and `INVOICE` (POI XLSX) passed validation.

---

## Act 3: Strict Human-in-the-Loop Approval Center & Demo Adapter Transparency (2 min)

1. Navigate to **Approval Center (`/approvals`)** (or use the inline approval banner on `/tasks/:id`).
2. Select the pending `SEND_CLIENT_NOTIFICATION` request for `CLIENT-E`:
   - Inspect the missing documents checklist and AI-drafted Chinese follow-up notice.
   - Point out the explicit **`Demo Adapter (DEMO_PERSISTED) — 仅持久化至系统，不会发送真实外部邮件`** badge.
   - Optionally edit a phrase in the notification body and enter a reviewer comment (e.g., `"核查无误，请提醒客户尽快补交销售及采购台账"`).
3. Click **确认批准并继续执行 (Approve)**:
   - Backend validates approval status, invokes `sendNotification` via `DemoNotificationAdapter` (`simulated=true`, `status=SENT_SIMULATED`) with an idempotency key, and transitions the task to **`WAIT_FOR_UPLOAD`**.
   - *(Optional technical proof: Attempting to re-approve the same request or bypass approval via API returns `409 Conflict` and never sends duplicate notifications.)*

---

## Act 4: Supplemental Upload, Duplicate Blocking, Recheck & Final Completion Gate (2 min)

1. Return to the `CLIENT-E` task detail page (now at **`WAIT_FOR_UPLOAD`**).
2. Click **补交文件并触发复核 (Upload Supplemental Doc & Recheck)** (or upload via **Document Center (`/documents`)**):
   - Upload a small CSV/TXT-renamed-to-CSV for `SALES_RECORD` (e.g. `2026-12_sales_record.csv` containing `2026-12 销售明细 营业收入 120000`) and one for `PURCHASE_RECORD` (e.g. `2026-12_purchase_record.csv` containing `2026-12 采购明细 供应商 85000`).
   - *(Bonus proof: Upload the exact same `2026-12_sales_record.csv` a second time — watch SHA-256 deduplication immediately flag the second copy as **`DUPLICATE`**!)*
3. Trigger **触发复核 (Recheck)**:
   - The workflow enters `RECHECK` (`cycleNumber` increments from `1` to `2`), loops back through `INSPECT_DOCUMENTS -> CLASSIFY_DOCUMENTS -> VALIDATE_COMPLETENESS`, confirms all 4 required document types are now valid, and **pauses again at `HUMAN_APPROVAL` (`FINAL_COMPLETION`)** — proving even final completion requires human sign-off!
4. Sign in as `accountant` (`Accountant@123`) — or approve as `admin` — and approve **`FINAL_COMPLETION`**:
   - Backend executes `notifyAccountant` (recording an `INTERNAL_ACCOUNTANT` handover notification) and `updateTaskStatus(COMPLETED)`.
   - All nodes in the graph render cleanly as **completed**, and the multi-cycle Step Execution History below preserves both Cycle 1 and Cycle 2 audit trails.

---

## Act 5: Real-World Document Anomalies & RBAC / HITL Customer Edit Gate (1.5 min)

1. **Corrupted PDF & Unrecognizable Scan (`CLIENT-C`):**
   - Open **Documents (`/documents`)** filtered by `CLIENT-C` (`禾风餐饮连锁管理有限公司`):
     - `2026-12_bank_statement_corrupted.pdf` shows **`CORRUPTED`** with the genuine Apache PDFBox parse error.
     - `scan_img_0091.png` shows **`MANUAL_REVIEW_REQUIRED`** with a low AI confidence bar.
   - Open `CLIENT-C`'s task (paused at `WAITING_MANUAL_DOCUMENT_REVIEW`), use **人工确认分类 (Manual Confirm Classification)** to classify `scan_img_0091.png` as `PURCHASE_RECORD` (`2026-12`), and watch the workflow automatically resume into `VALIDATE_COMPLETENESS` -> `HUMAN_APPROVAL`.
2. **Duplicate & Wrong-Month File (`CLIENT-D`):**
   - Filter Documents by `CLIENT-D` (`智联云软件技术有限公司`):
     - `2026-12_saas_invoice_copy.xlsx` is flagged **`DUPLICATE`** (identical SHA-256 hash).
     - `2026-11_bank_statement.pdf` is flagged **`WRONG_PERIOD`** (`detectedPeriod: 2026-11` vs task period `2026-12`), preventing false completeness!
3. **Approval-Gated Customer Profile Edit:**
   - Log in as `operator` (`Operator@123`), go to **Customers (`/customers`)**, edit any client's contact email/notes, and save.
   - Because `OPERATOR` edits are HITL-gated, the backend returns **`202 Accepted`**, leaves the customer record unchanged, and creates a **`CUSTOMER_PROFILE_UPDATE`** request in `/approvals` showing Current vs. Proposed JSON diff for `ADMIN` review!

---

## Act 6: Observability Console, Live 8/8 Agent Evaluation & Runtime Transparency (1.5 min)

1. Open **Logs & Reliability (`/logs`)**:
   - Browse real **Workflow Step Logs**, **Tool Call Logs** (with validated args, outputs, and idempotency keys), **LLM Observability** (provider, model, token counts, latency, valid structured output flags), and **Audit Logs**.
   - Switch to the **Agent Evaluation Suite** tab and click **运行全部 8 项评测场景 (Run All 8 Scenarios)**:
     - Watch all 8 scenarios execute live in an isolated sandbox organization (~0.5–0.8s) and report **8 / 8 PASSED (`100%`)**, including `SCENARIO_8_MALFORMED_LLM_OUTPUT_RETRY` proving automatic retry & safe recovery on malformed LLM JSON!
2. Open **Settings (`/settings`)**:
   - Show transparent runtime configuration: active DB profile (`local` H2 PostgreSQL-mode or `prod` PostgreSQL 16), LLM mode (`demo` fallback vs `openai`), `DEMO_PERSISTED` notification adapter, upload allowlist (`15MB`), rate limit (`120 req/min`), and locked mandatory HITL guardrails.

---

## Act 7: Optional Engineering Deep-Dive — Crash & Restart Recovery

To demonstrate durable workflow recovery live on a local machine:
1. Run the backend with default `local` profile (which writes to `./data/ewa-db`) or PostgreSQL 16.
2. Any task interrupted mid-execution while `executionStatus = RUNNING` is automatically detected on the next Spring Boot startup by `WorkflowRecoveryService` (`ApplicationReadyEvent`).
3. On restart, check backend startup logs for `recovered N interrupted workflow task(s) on startup` and open `/logs -> Audit Logs` to see `WORKFLOW_RECOVERY_TRIGGERED`, verifying that already-completed steps were **never duplicated** thanks to `idempotency_records`.
