# Enterprise Workflow Agent — Workflow State Machine, Tools & Guardrails Design

---

## 1. Complete Workflow State Machine

Enterprise Workflow Agent orchestrates monthly client financial document handovers through **17 explicit states**:
- **13 primary pipeline states:** `START`, `LOAD_CUSTOMER`, `LOAD_REQUIREMENTS`, `INSPECT_DOCUMENTS`, `CLASSIFY_DOCUMENTS`, `VALIDATE_COMPLETENESS`, `GENERATE_MISSING_LIST`, `GENERATE_NOTIFICATION`, `HUMAN_APPROVAL`, `SEND_NOTIFICATION`, `WAIT_FOR_UPLOAD`, `RECHECK`, `COMPLETED`
- **4 exception / branch / terminal states:** `WAITING_MANUAL_DOCUMENT_REVIEW`, `APPROVAL_REJECTED`, `FAILED`, `CANCELLED`

### 1.1 State Transition Diagram (Mermaid `stateDiagram-v2`)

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

    FAILED --> LOAD_CUSTOMER : Manual retry (if failed at LOAD_CUSTOMER)
    FAILED --> CLASSIFY_DOCUMENTS : Manual retry (resumes failed step)
    FAILED --> GENERATE_NOTIFICATION : Manual retry (resumes failed step)
    FAILED --> RECHECK : Manual retry / full recheck

    COMPLETED --> [*]
    CANCELLED --> [*]
```

### 1.2 Detailed State & Transition Guard Specification

| State | Mode | Primary Tool(s) Called | Entry / Exit Guard & Next State |
| :--- | :--- | :--- | :--- |
| `START` | Initial | — | Created by operator/demo-run. Transitions to `LOAD_CUSTOMER` on `/run` or `autoStart=true`. |
| `LOAD_CUSTOMER` | Automated | `getCustomerInfo` | Loads tenant-scoped customer profile. Fails if customer not found or inactive. Next: `LOAD_REQUIREMENTS`. |
| `LOAD_REQUIREMENTS` | Automated | `getRequiredDocuments` | Loads monthly required document checklist (`minCount`, `required`). Next: `INSPECT_DOCUMENTS`. |
| `INSPECT_DOCUMENTS` | Automated | `listUploadedDocuments`, `validateDocument` | Lists uploads for `(customerId, billingPeriod)`, verifies physical parseability (PDFBox/POI/CSV/ImageIO), flags `CORRUPTED` and `DUPLICATE` (SHA-256). Next: `CLASSIFY_DOCUMENTS`. |
| `CLASSIFY_DOCUMENTS` | Automated (AI) | `classifyDocument` | Runs `LlmGateway` structured classification on unclassified non-corrupt, non-duplicate files. Extracts `documentType`, `confidence`, `detectedPeriod`, `reason`. Flags `WRONG_PERIOD` if `detectedPeriod != billingPeriod`, or `MANUAL_REVIEW_REQUIRED` if `confidence < threshold` (default `0.75`) or `documentType == UNKNOWN`. **Branch Guard:** If any active doc is `MANUAL_REVIEW_REQUIRED` -> pause at `WAITING_MANUAL_DOCUMENT_REVIEW`; else -> `VALIDATE_COMPLETENESS`. |
| `WAITING_MANUAL_DOCUMENT_REVIEW` | Paused (Human) | — | Waits for operator/accountant to confirm uncertain files via `POST /api/v1/documents/{id}/confirm-classification`. Upon confirmation + `/resume` (or `/recheck`), transitions to `VALIDATE_COMPLETENESS` (if no remaining `MANUAL_REVIEW_REQUIRED` docs). |
| `VALIDATE_COMPLETENESS` | Automated | `validateDocument` | Evaluates valid documents (`CLASSIFIED` or `CONFIRMED`, not `CORRUPTED`, not `DUPLICATE`, not `WRONG_PERIOD`) against required `minCount` per `DocumentType`. **Branch Guard:** If all required items satisfied -> creates `ApprovalRequest(FINAL_COMPLETION)` and pauses at `HUMAN_APPROVAL`; else -> `GENERATE_MISSING_LIST`. |
| `GENERATE_MISSING_LIST` | Automated | `generateMissingReport` | Builds structured missing-document report detailing missing types, shortfall counts, and rejected anomalies (`CORRUPTED`, `DUPLICATE`, `WRONG_PERIOD`). Next: `GENERATE_NOTIFICATION`. |
| `GENERATE_NOTIFICATION` | Automated (AI) | `createNotification` | Calls `LlmGateway` to draft polite, actionable Chinese client follow-up notification listing missing & rejected items; persists draft `Notification(PENDING_APPROVAL)` and creates `ApprovalRequest(SEND_CLIENT_NOTIFICATION)`. Next: pauses at `HUMAN_APPROVAL`. |
| `HUMAN_APPROVAL` | Paused (Human) | — | **Strict HITL Gate.** Cannot advance automatically. Waiting for `POST /api/v1/approvals/{id}/approve` or `/reject`. On `APPROVE`: if `SEND_CLIENT_NOTIFICATION` -> `SEND_NOTIFICATION`; if `FINAL_COMPLETION` -> executes `notifyAccountant` + `updateTaskStatus(COMPLETED)` -> `COMPLETED`. On `REJECT` -> `APPROVAL_REJECTED`. |
| `SEND_NOTIFICATION` | Automated (Gated) | `sendNotification` | **Guard:** Verifies `APPROVED` `ApprovalRequest(SEND_CLIENT_NOTIFICATION)` exists in DB (else throws `ApprovalRequiredException`). Executes `DemoNotificationAdapter` (`adapterMode="DEMO_PERSISTED"`, `simulated=true`) with idempotency key. Transitions immediately to `WAIT_FOR_UPLOAD`. |
| `WAIT_FOR_UPLOAD` | Paused (External) | — | Waits for client supplemental documents to be uploaded via `/api/v1/documents/upload`. Transitions to `RECHECK` when operator calls `/recheck` (or uploads with `triggerRecheck=true`). |
| `RECHECK` | Automated | — | Increments `task.cycleNumber` (e.g., `1 -> 2`), records `RECHECK` step completion, and loops back to `INSPECT_DOCUMENTS` to inspect newly uploaded files while preserving prior cycle history. |
| `COMPLETED` | Terminal (Gated) | `notifyAccountant`, `updateTaskStatus` | **Guard:** Reached ONLY after `APPROVED` `ApprovalRequest(FINAL_COMPLETION)` (or approved `TASK_STATUS_OVERRIDE`). Notifies assigned accountant and marks task `COMPLETED`. |
| `APPROVAL_REJECTED` | Exception / Paused | — | Reached when reviewer rejects `SEND_CLIENT_NOTIFICATION` or `FINAL_COMPLETION`. Operator may revise documents/trigger `/recheck`, or cancel/override via approval. |
| `FAILED` | Exception / Recoverable | — | Reached when a step exhausts `maxStepRetries` or hits a non-retryable error. Preserves `failedStep` so `POST /api/v1/tasks/{id}/retry` resumes cleanly from that exact step. |
| `CANCELLED` | Terminal | `updateTaskStatus` | Task cancelled by `ADMIN` or via approved `TASK_STATUS_OVERRIDE`. |

---

## 2. Four Mandatory Human-in-the-Loop (HITL) Guardrails

Every high-impact action is protected at the **domain service and tool execution layer** — never merely hidden in the UI. Bypassing approval throws `ApprovalRequiredException` (`HTTP 409 Conflict`, code `APPROVAL_REQUIRED`).

| # | `ApprovalType` | Trigger Point | What Is Paused / Protected | Post-Approval Action |
| :--- | :--- | :--- | :--- | :--- |
| 1 | `SEND_CLIENT_NOTIFICATION` | End of `GENERATE_NOTIFICATION` | External client follow-up message containing missing document findings | Reviewer may inspect & edit notification subject/body; upon `APPROVE`, `sendNotification` runs via `DemoNotificationAdapter` (`simulated=true`) and task moves to `WAIT_FOR_UPLOAD`. |
| 2 | `FINAL_COMPLETION` | `VALIDATE_COMPLETENESS` passes 100% | Final attestation that monthly tax handover materials are complete | Upon `APPROVE`, executes `notifyAccountant` and `updateTaskStatus(COMPLETED)` to finalize task in `COMPLETED`. |
| 3 | `CUSTOMER_PROFILE_UPDATE` | `PUT /api/v1/customers/{id}` or `PUT /api/v1/customers/{id}/requirements` (when `requireApproval=true`, non-admin `OPERATOR`, or policy enabled) | Mutating client master data or monthly required document checklist | Stores proposed JSON diff (`proposedPayload`) without modifying customer yet; upon `APPROVE`, atomically applies changes and logs audit entry. |
| 4 | `TASK_STATUS_OVERRIDE` | `POST /api/v1/tasks/{id}/request-status-override` | Manually overriding a workflow task's state (e.g., force-cancelling or resetting a stuck task) | Stores target state + justification; upon `APPROVE`, executes validated override via `updateTaskStatus` with full audit trail. |

---

## 3. Ten Typed Business Agent Tools (`AgentTool<I, O>`)

Every tool implements a common contract with:
- Unique `toolName` and JSON Schema descriptors for input & output
- Input validation (Bean Validation / schema assertions)
- Permission & HITL guardrail enforcement
- Bounded timeout + retry support for transient errors
- Idempotency key deduplication (`idempotency_records`) for write/side-effecting tools
- Mandatory persistence into `tool_call_logs`

### Tool 1: `getCustomerInfo` (Read)
- **Input JSON:**
  ```json
  { "customerId": "uuid", "organizationId": "uuid" }
  ```
- **Output JSON:**
  ```json
  {
    "customerId": "uuid",
    "code": "CLIENT-A",
    "name": "星辰精密制造有限公司",
    "taxpayerType": "GENERAL_TAXPAYER",
    "contactName": "林致远",
    "contactEmail": "lin.zhiyuan@xingchen-mfg.example",
    "contactPhone": "13800138001",
    "status": "ACTIVE"
  }
  ```

### Tool 2: `getRequiredDocuments` (Read)
- **Input JSON:**
  ```json
  { "customerId": "uuid", "organizationId": "uuid" }
  ```
- **Output JSON:**
  ```json
  {
    "customerId": "uuid",
    "requirements": [
      { "documentType": "BANK_STATEMENT", "required": true, "minCount": 1, "description": "对公银行月度流水" },
      { "documentType": "INVOICE", "required": true, "minCount": 1, "description": "进销项发票汇总" }
    ]
  }
  ```

### Tool 3: `listUploadedDocuments` (Read)
- **Input JSON:**
  ```json
  { "customerId": "uuid", "billingPeriod": "2026-12", "organizationId": "uuid" }
  ```
- **Output JSON:**
  ```json
  {
    "customerId": "uuid",
    "billingPeriod": "2026-12",
    "totalCount": 3,
    "documents": [
      {
        "documentId": "uuid",
        "fileName": "2026-12_bank_statement.pdf",
        "extension": "pdf",
        "sha256": "e3b0c442...",
        "status": "UPLOADED",
        "documentType": "UNKNOWN",
        "isDuplicate": false,
        "isCorrupted": false,
        "versionNumber": 1
      }
    ]
  }
  ```

### Tool 4: `classifyDocument` (AI / Write)
- **Input JSON:**
  ```json
  {
    "documentId": "uuid",
    "fileName": "2026-12_invoice.xlsx",
    "extractedText": "星辰精密制造有限公司 2026年12月 增值税专用发票明细...",
    "expectedBillingPeriod": "2026-12",
    "confidenceThreshold": 0.75
  }
  ```
- **Output JSON:**
  ```json
  {
    "documentId": "uuid",
    "documentType": "INVOICE",
    "confidence": 0.94,
    "detectedPeriod": "2026-12",
    "periodMatched": true,
    "manualReviewRequired": false,
    "resultingStatus": "CLASSIFIED",
    "reason": "Matched invoice keywords and 2026-12 period header",
    "llmMode": "demo",
    "modelName": "demo-deterministic-v1"
  }
  ```

### Tool 5: `validateDocument` (Read / Write)
- **Input JSON:**
  ```json
  {
    "documentId": "uuid",
    "expectedBillingPeriod": "2026-12",
    "organizationId": "uuid"
  }
  ```
- **Output JSON:**
  ```json
  {
    "documentId": "uuid",
    "validForCompleteness": false,
    "status": "WRONG_PERIOD",
    "isCorrupted": false,
    "isDuplicate": false,
    "periodMatched": false,
    "detectedPeriod": "2026-11",
    "issues": ["Document billing period 2026-11 does not match task period 2026-12"]
  }
  ```

### Tool 6: `generateMissingReport` (Compute / Write)
- **Input JSON:**
  ```json
  {
    "taskId": "uuid",
    "customerId": "uuid",
    "billingPeriod": "2026-12",
    "cycleNumber": 1
  }
  ```
- **Output JSON:**
  ```json
  {
    "taskId": "uuid",
    "billingPeriod": "2026-12",
    "complete": false,
    "requiredTotal": 4,
    "satisfiedTotal": 2,
    "missingItems": [
      { "documentType": "BANK_STATEMENT", "requiredCount": 1, "validCount": 0, "reason": "Missing valid 2026-12 bank statement" },
      { "documentType": "PAYROLL", "requiredCount": 1, "validCount": 0, "reason": "No payroll file uploaded" }
    ],
    "excludedDocuments": [
      { "documentId": "uuid", "fileName": "scan_corrupt.pdf", "status": "CORRUPTED", "reason": "PDFBox header parse error" }
    ]
  }
  ```

### Tool 7: `createNotification` (AI / Write — Idempotent)
- **Input JSON:**
  ```json
  {
    "taskId": "uuid",
    "customerId": "uuid",
    "billingPeriod": "2026-12",
    "missingReport": { "missingItems": [], "excludedDocuments": [] },
    "idempotencyKey": "taskId:GENERATE_NOTIFICATION:1"
  }
  ```
- **Output JSON:**
  ```json
  {
    "notificationId": "uuid",
    "approvalRequestId": "uuid",
    "recipientName": "林致远",
    "recipientEmail": "lin.zhiyuan@xingchen-mfg.example",
    "subject": "【资料补交提醒】星辰精密制造有限公司 2026-12 月度记账资料核查结果",
    "content": "尊敬的林总：您好！我们对贵司 2026-12 月度记账资料进行了核查...",
    "status": "PENDING_APPROVAL",
    "adapterMode": "DEMO_PERSISTED",
    "simulated": true
  }
  ```

### Tool 8: `sendNotification` (Side-Effect / Strictly HITL-Gated / Idempotent)
- **Guard:** Requires `APPROVED` `ApprovalRequest(SEND_CLIENT_NOTIFICATION)` matching `approvalRequestId` & `taskId`.
- **Input JSON:**
  ```json
  {
    "notificationId": "uuid",
    "approvalRequestId": "uuid",
    "taskId": "uuid",
    "idempotencyKey": "taskId:SEND_NOTIFICATION:1"
  }
  ```
- **Output JSON:**
  ```json
  {
    "notificationId": "uuid",
    "status": "SENT_SIMULATED",
    "adapterMode": "DEMO_PERSISTED",
    "simulated": true,
    "sentAt": "2026-12-25T10:35:00Z",
    "deduplicated": false
  }
  ```

### Tool 9: `updateTaskStatus` (Write / HITL-Gated for `COMPLETED` & overrides / Idempotent)
- **Guard:** Transitioning to `COMPLETED` requires an `APPROVED` `ApprovalRequest(FINAL_COMPLETION)` (or `TASK_STATUS_OVERRIDE`).
- **Input JSON:**
  ```json
  {
    "taskId": "uuid",
    "targetState": "COMPLETED",
    "targetExecutionStatus": "COMPLETED",
    "approvalRequestId": "uuid",
    "reason": "Final completion approved by accountant",
    "idempotencyKey": "taskId:COMPLETED:1"
  }
  ```
- **Output JSON:**
  ```json
  {
    "taskId": "uuid",
    "previousState": "HUMAN_APPROVAL",
    "currentState": "COMPLETED",
    "executionStatus": "COMPLETED",
    "updatedAt": "2026-12-25T10:40:00Z",
    "deduplicated": false
  }
  ```

### Tool 10: `notifyAccountant` (Side-Effect / Strictly HITL-Gated / Idempotent)
- **Guard:** Requires `APPROVED` `ApprovalRequest(FINAL_COMPLETION)` for the task.
- **Input JSON:**
  ```json
  {
    "taskId": "uuid",
    "customerId": "uuid",
    "billingPeriod": "2026-12",
    "approvalRequestId": "uuid",
    "idempotencyKey": "taskId:NOTIFY_ACCOUNTANT:1"
  }
  ```
- **Output JSON:**
  ```json
  {
    "notificationId": "uuid",
    "channel": "INTERNAL_ACCOUNTANT",
    "recipientName": "王敏（主办会计）",
    "status": "SENT_SIMULATED",
    "adapterMode": "DEMO_PERSISTED",
    "simulated": true,
    "sentAt": "2026-12-25T10:40:00Z",
    "deduplicated": false
  }
  ```

---

## 4. Reliability Protocols: Retries, Timeouts, Idempotency & Crash Recovery

### 4.1 Timeout & Retry Policy
- Each automated step executes with configurable `stepTimeoutMs` (default `15000ms`) and `maxStepRetries` (default `3`).
- Retryable errors: transient LLM/network exceptions, malformed LLM JSON structured output (triggers automatic repair prompt / retry), temporary lock timeouts.
- Backoff strategy: bounded exponential backoff (`200ms`, `600ms`, `1500ms` — fast in tests/demo, resilient in production).
- Non-retryable errors: `ApprovalRequiredException`, `TenantAccessException`, `IllegalStateTransitionException`, missing customer record. These fail fast without wasted retries.
- Exhausted retries persist the `WorkflowStepExecution` with `status = FAILED` and `errorMessage`, set `task.currentState = FAILED`, `task.executionStatus = FAILED`, `task.failedStep = <stepName>`, and stop cleanly for operator inspection & `/retry`.

### 4.2 Idempotency Protocol
- Table `idempotency_records(organization_id, idempotency_key UNIQUE, operation_type, response_payload, created_at)` ensures **at-most-once side effects**.
- Key format: `{taskId}:{stepOrTool}:{cycleNumber}` (e.g., `a1b2...:SEND_NOTIFICATION:1`, `a1b2...:APPROVAL_SEND:1`).
- Before executing `createNotification`, `sendNotification`, `notifyAccountant`, `updateTaskStatus(COMPLETED)`, or creating a cycle's `ApprovalRequest`, the engine checks `idempotency_records`. If present, it returns the stored result (`deduplicated = true`) without re-executing the side effect.

### 4.3 Startup Crash Recovery Protocol (`WorkflowRecoveryService`)
On Spring `ApplicationReadyEvent`:
1. Query `workflow_tasks` where `execution_status = 'RUNNING'` (meaning the JVM crashed or was forcefully stopped mid-workflow).
2. For each interrupted task:
   - Inspect its latest `workflow_step_executions` row for `task.cycleNumber`.
   - If the latest step was left in `RUNNING`, mark that unfinished attempt as `FAILED` with `errorMessage = "Recovered after unexpected process restart"` and log an `AUDIT` entry (`WORKFLOW_RECOVERY_TRIGGERED`).
   - Check `idempotency_records` so any step whose side effect already committed before the crash is **not** executed a second time.
   - Resume the deterministic state machine cleanly from the safe step (`task.currentState`) until it reaches a stable pause state (`HUMAN_APPROVAL`, `WAITING_MANUAL_DOCUMENT_REVIEW`, `WAIT_FOR_UPLOAD`) or terminal state (`COMPLETED`, `FAILED`).
3. Expose `POST /api/v1/tasks/{id}/resume` so operators can also trigger recovery manually.
