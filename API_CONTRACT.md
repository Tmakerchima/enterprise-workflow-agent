# Enterprise Workflow Agent — REST API Contract (`/api/v1`)

> **Version:** `1.0.0`  
> **Base Path:** `/api/v1`  
> **Content-Type:** `application/json; charset=UTF-8` (except multipart file upload & binary file download)  
> **Field Naming:** Strict `camelCase` across all JSON requests and responses.  
> **Timestamps:** ISO-8601 UTC strings (e.g., `"2026-12-25T10:30:00Z"`).  
> **IDs:** UUID strings (e.g., `"550e8400-e29b-41d4-a716-446655440000"`).

---

## 1. Demo Credentials (Explicitly Labeled Demo Accounts)

Seeded into organization **`华信财税服务有限公司`** (`orgCode: "HUAXIN-TAX"`):

| Username | Demo Password | Role | Display Name | Intended Capabilities |
| :--- | :--- | :--- | :--- | :--- |
| `admin` | `Admin@123` | `ADMIN` | 陈志明（系统管理员） | Full platform control, settings/policies, all approvals, evaluations |
| `operator` | `Operator@123` | `OPERATOR` | 李思琪（客户专员） | Manage tasks/uploads/manual review, propose customer updates (HITL-gated), follow-up workflow |
| `accountant` | `Accountant@123` | `ACCOUNTANT` | 王敏（主办会计） | Review documents, approve client notices & final completions, receive handover notices |

---

## 2. Canonical Enum Definitions (Exact String Values)

### `Role`
`"ADMIN"` | `"OPERATOR"` | `"ACCOUNTANT"`

### `TaxpayerType`
`"GENERAL_TAXPAYER"` | `"SMALL_SCALE_TAXPAYER"`

### `CustomerStatus`
`"ACTIVE"` | `"INACTIVE"`

### `DocumentType`
`"BANK_STATEMENT"` | `"INVOICE"` | `"SALES_RECORD"` | `"PURCHASE_RECORD"` | `"PAYROLL"` | `"CONTRACT"` | `"OTHER"` | `"UNKNOWN"`

### `DocumentStatus`
`"UPLOADED"` | `"PARSED"` | `"CLASSIFIED"` | `"CONFIRMED"` | `"MANUAL_REVIEW_REQUIRED"` | `"CORRUPTED"` | `"DUPLICATE"` | `"WRONG_PERIOD"`

### `WorkflowState` (17 States)
`"START"` | `"LOAD_CUSTOMER"` | `"LOAD_REQUIREMENTS"` | `"INSPECT_DOCUMENTS"` | `"CLASSIFY_DOCUMENTS"` | `"VALIDATE_COMPLETENESS"` | `"GENERATE_MISSING_LIST"` | `"GENERATE_NOTIFICATION"` | `"HUMAN_APPROVAL"` | `"SEND_NOTIFICATION"` | `"WAIT_FOR_UPLOAD"` | `"RECHECK"` | `"COMPLETED"` | `"WAITING_MANUAL_DOCUMENT_REVIEW"` | `"APPROVAL_REJECTED"` | `"FAILED"` | `"CANCELLED"`

### `TaskExecutionStatus`
`"PENDING"` | `"RUNNING"` | `"WAITING_HUMAN"` | `"WAITING_CLIENT"` | `"COMPLETED"` | `"REJECTED"` | `"FAILED"` | `"CANCELLED"`

### `StepStatus`
`"PENDING"` | `"RUNNING"` | `"SUCCEEDED"` | `"WAITING"` | `"FAILED"` | `"SKIPPED"`

### `ApprovalType`
`"SEND_CLIENT_NOTIFICATION"` | `"FINAL_COMPLETION"` | `"CUSTOMER_PROFILE_UPDATE"` | `"TASK_STATUS_OVERRIDE"`

### `ApprovalStatus`
`"PENDING"` | `"APPROVED"` | `"REJECTED"` | `"EXPIRED"`

### `NotificationChannel`
`"DEMO_EMAIL"` | `"DEMO_WECHAT"` | `"INTERNAL_ACCOUNTANT"`

### `NotificationStatus`
`"DRAFT"` | `"PENDING_APPROVAL"` | `"SENT_SIMULATED"` | `"CANCELLED"`

### `ToolCallStatus`
`"SUCCEEDED"` | `"FAILED"` | `"RETRIED"` | `"BLOCKED_BY_POLICY"`

---

## 3. Standard Envelopes

### 3.1 Error Envelope (All 4xx / 5xx responses)
```json
{
  "timestamp": "2026-12-25T10:30:00Z",
  "status": 409,
  "error": "Conflict",
  "message": "Human approval (SEND_CLIENT_NOTIFICATION) is required before sending client notifications",
  "path": "/api/v1/tasks/550e8400-e29b-41d4-a716-446655440000/run",
  "code": "APPROVAL_REQUIRED"
}
```

Standard error codes:
- `UNAUTHORIZED` (401), `INVALID_CREDENTIALS` (401), `FORBIDDEN` (403)
- `RESOURCE_NOT_FOUND` (404)
- `VALIDATION_ERROR` (400), `INVALID_FILE_EXTENSION` (400), `FILE_TOO_LARGE` (400)
- `APPROVAL_REQUIRED` (409), `INVALID_STATE_TRANSITION` (409), `APPROVAL_ALREADY_DECIDED` (409), `DUPLICATE_CUSTOMER_CODE` (409)
- `RATE_LIMIT_EXCEEDED` (429)
- `INTERNAL_SERVER_ERROR` (500)

### 3.2 Pagination Envelope (`PageResponse<T>`)
Used by list endpoints supporting `page` (0-indexed, default `0`) and `size` (default `20`, max `100`):
```json
{
  "items": [],
  "page": 0,
  "size": 20,
  "totalElements": 5,
  "totalPages": 1
}
```

---

## 4. Health & Authentication

### 4.1 `GET /api/v1/health` (Public)
Also `/actuator/health` is public.
- **200 OK:**
```json
{
  "status": "UP",
  "service": "enterprise-workflow-agent",
  "version": "1.0.0",
  "database": "UP",
  "profile": "local",
  "llmMode": "demo",
  "notificationAdapterMode": "DEMO_PERSISTED",
  "timestamp": "2026-12-25T10:30:00Z"
}
```

### 4.2 `POST /api/v1/auth/login` (Public)
- **Request:**
```json
{
  "username": "admin",
  "password": "Admin@123"
}
```
- **200 OK:**
```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
  "tokenType": "Bearer",
  "expiresInMs": 86400000,
  "user": {
    "id": "uuid",
    "username": "admin",
    "displayName": "陈志明（系统管理员）",
    "email": "admin@huaxin-tax.example",
    "role": "ADMIN",
    "organizationId": "uuid",
    "organizationName": "华信财税服务有限公司"
  }
}
```

### 4.3 `GET /api/v1/auth/me` (Authenticated)
- **200 OK:** Returns the `UserProfileDto` object (`id`, `username`, `displayName`, `email`, `role`, `organizationId`, `organizationName`).

---

## 5. Dashboard Statistics

### 5.1 `GET /api/v1/dashboard/stats` (Authenticated)
All numbers computed live from the database scoped to the user's `organizationId`.
- **200 OK:**
```json
{
  "totalTasks": 5,
  "runningTasks": 0,
  "waitingHumanTasks": 2,
  "waitingClientTasks": 1,
  "pendingApprovalCount": 1,
  "completedTasks": 1,
  "failedTasks": 0,
  "avgDurationMs": 1420,
  "totalCustomers": 5,
  "totalDocuments": 18,
  "manualReviewDocuments": 1,
  "stateBreakdown": {
    "HUMAN_APPROVAL": 1,
    "COMPLETED": 1,
    "WAITING_MANUAL_DOCUMENT_REVIEW": 1,
    "WAIT_FOR_UPLOAD": 1,
    "START": 1
  },
  "pendingApprovals": [
    {
      "id": "uuid",
      "type": "SEND_CLIENT_NOTIFICATION",
      "status": "PENDING",
      "taskId": "uuid",
      "customerId": "uuid",
      "customerName": "星辰精密制造有限公司",
      "billingPeriod": "2026-12",
      "title": "发送 2026-12 缺失资料补交提醒",
      "createdAt": "2026-12-25T09:00:00Z"
    }
  ],
  "recentTasks": [
    {
      "id": "uuid",
      "title": "星辰精密制造有限公司 2026-12 资料核查",
      "customerId": "uuid",
      "customerCode": "CLIENT-A",
      "customerName": "星辰精密制造有限公司",
      "billingPeriod": "2026-12",
      "currentState": "HUMAN_APPROVAL",
      "executionStatus": "WAITING_HUMAN",
      "cycleNumber": 1,
      "retryCount": 0,
      "totalDurationMs": 860,
      "updatedAt": "2026-12-25T09:00:00Z"
    }
  ]
}
```

---

## 6. Customer Management

### 6.1 `GET /api/v1/customers`
- **Query Params:** `search` (optional, matches name/code/contact), `status` (`CustomerStatus`), `taxpayerType` (`TaxpayerType`), `page`, `size`.
- **200 OK:** `PageResponse<CustomerSummaryDto>`
```json
{
  "items": [
    {
      "id": "uuid",
      "code": "CLIENT-A",
      "name": "星辰精密制造有限公司",
      "taxpayerType": "GENERAL_TAXPAYER",
      "industry": "精密机械制造",
      "contactName": "林致远",
      "contactEmail": "lin.zhiyuan@xingchen-mfg.example",
      "contactPhone": "13800138001",
      "status": "ACTIVE",
      "notes": "月度需核查银行流水、发票、销售明细、工资表",
      "requiredDocumentCount": 4,
      "uploadedDocumentCount": 2,
      "latestTaskState": "HUMAN_APPROVAL",
      "latestTaskId": "uuid",
      "createdAt": "2026-12-01T08:00:00Z",
      "updatedAt": "2026-12-25T09:00:00Z"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 5,
  "totalPages": 1
}
```

### 6.2 `POST /api/v1/customers` (`ADMIN`, `OPERATOR`)
- **Request:**
```json
{
  "code": "CLIENT-F",
  "name": "明远新能源科技有限公司",
  "taxpayerType": "GENERAL_TAXPAYER",
  "industry": "新能源设备",
  "contactName": "赵明",
  "contactEmail": "zhao.ming@mingyuan.example",
  "contactPhone": "13900139006",
  "notes": "新增重点客户",
  "requirements": [
    { "documentType": "BANK_STATEMENT", "required": true, "minCount": 1, "description": "基本户月度对账单" },
    { "documentType": "INVOICE", "required": true, "minCount": 1, "description": "月度发票清单" }
  ]
}
```
- **201 Created:** `CustomerDetailDto`

### 6.3 `GET /api/v1/customers/{id}`
- **200 OK:** `CustomerDetailDto`
```json
{
  "id": "uuid",
  "code": "CLIENT-A",
  "name": "星辰精密制造有限公司",
  "taxpayerType": "GENERAL_TAXPAYER",
  "industry": "精密机械制造",
  "contactName": "林致远",
  "contactEmail": "lin.zhiyuan@xingchen-mfg.example",
  "contactPhone": "13800138001",
  "status": "ACTIVE",
  "notes": "月度需核查银行流水、发票、销售明细、工资表",
  "requirements": [
    {
      "id": "uuid",
      "documentType": "BANK_STATEMENT",
      "required": true,
      "minCount": 1,
      "description": "对公银行月度流水"
    }
  ],
  "recentDocuments": [],
  "taskHistory": [],
  "createdAt": "2026-12-01T08:00:00Z",
  "updatedAt": "2026-12-25T09:00:00Z"
}
```

### 6.4 `PUT /api/v1/customers/{id}` (`ADMIN`, `OPERATOR`)
Supports HITL approval gating (`CUSTOMER_PROFILE_UPDATE`). If `requireApproval=true`, OR caller role is `OPERATOR`, OR system policy `requireApprovalForCustomerProfileUpdate=true` (when not explicitly overridden by `ADMIN` with `requireApproval=false`), creates a `PENDING` `ApprovalRequest(CUSTOMER_PROFILE_UPDATE)` and returns `202 Accepted` without mutating the customer yet!
- **Request:**
```json
{
  "name": "星辰精密制造有限公司",
  "taxpayerType": "GENERAL_TAXPAYER",
  "industry": "精密机械制造",
  "contactName": "林致远",
  "contactEmail": "lin.new@xingchen-mfg.example",
  "contactPhone": "13800138001",
  "status": "ACTIVE",
  "notes": "变更财务联系人邮箱",
  "requireApproval": true
}
```
- **200 OK (applied directly) / 202 Accepted (queued for approval):**
```json
{
  "applied": false,
  "approvalRequired": true,
  "customer": { "id": "uuid", "code": "CLIENT-A", "name": "星辰精密制造有限公司" },
  "approvalRequest": {
    "id": "uuid",
    "type": "CUSTOMER_PROFILE_UPDATE",
    "status": "PENDING",
    "title": "客户档案变更审批：星辰精密制造有限公司",
    "proposedPayload": "{...}"
  },
  "message": "Customer profile update submitted for human approval"
}
```

### 6.5 `GET /api/v1/customers/{id}/requirements`
- **200 OK:** Array of `CustomerRequirementDto`:
```json
[
  {
    "id": "uuid",
    "documentType": "BANK_STATEMENT",
    "required": true,
    "minCount": 1,
    "description": "对公银行月度流水"
  }
]
```

### 6.6 `PUT /api/v1/customers/{id}/requirements` (`ADMIN`, `OPERATOR`)
- **Request:**
```json
{
  "requireApproval": false,
  "requirements": [
    { "documentType": "BANK_STATEMENT", "required": true, "minCount": 1, "description": "对公银行月度流水" },
    { "documentType": "INVOICE", "required": true, "minCount": 1, "description": "进销项发票汇总" },
    { "documentType": "PAYROLL", "required": true, "minCount": 1, "description": "月度工资表" }
  ]
}
```
- **200 OK (applied) / 202 Accepted (queued for `CUSTOMER_PROFILE_UPDATE` approval):**
```json
{
  "applied": true,
  "approvalRequired": false,
  "requirements": [ ... ],
  "approvalRequest": null,
  "message": "Customer document requirements updated"
}
```

---

## 7. Document Management

### 7.1 `GET /api/v1/documents`
- **Query Params:** `customerId`, `billingPeriod` (e.g., `"2026-12"`), `documentType` (`DocumentType`), `status` (`DocumentStatus`), `search`, `page`, `size`.
- **200 OK:** `PageResponse<DocumentDto>`
```json
{
  "items": [
    {
      "id": "uuid",
      "customerId": "uuid",
      "customerCode": "CLIENT-A",
      "customerName": "星辰精密制造有限公司",
      "billingPeriod": "2026-12",
      "originalFileName": "2026-12_invoice_summary.xlsx",
      "extension": "xlsx",
      "contentType": "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
      "fileSizeBytes": 14820,
      "sha256": "a94a8fe5...",
      "versionNumber": 1,
      "documentType": "INVOICE",
      "status": "CLASSIFIED",
      "confidence": 0.95,
      "detectedPeriod": "2026-12",
      "classificationReason": "Spreadsheet contains VAT invoice columns for 2026-12",
      "isDuplicate": false,
      "duplicateOfId": null,
      "isCorrupted": false,
      "parseError": null,
      "pageCount": null,
      "sheetCount": 2,
      "imageWidth": null,
      "imageHeight": null,
      "extractedTextSnippet": "星辰精密制造有限公司 2026-12 销项发票汇总...",
      "confirmedBy": null,
      "confirmedAt": null,
      "uploadedBy": "operator",
      "createdAt": "2026-12-25T08:15:00Z"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 18,
  "totalPages": 1
}
```

### 7.2 `POST /api/v1/documents/upload` (`multipart/form-data`)
- **Form Parts:**
  - `file` (required, binary, max 15MB, extensions: `pdf`, `docx`, `xlsx`, `csv`, `png`, `jpg`, `jpeg`, `webp`)
  - `customerId` (required, UUID string)
  - `billingPeriod` (required, `YYYY-MM`, e.g. `2026-12`)
  - `taskId` (optional, UUID string — if `triggerRecheck=true`, triggers recheck on this task)
  - `triggerRecheck` (optional, boolean, default `false`)
- **201 Created:** `DocumentDto` (already parsed, SHA-256 hashed, duplicate/corruption checked!)

### 7.3 `GET /api/v1/documents/{id}`
- **200 OK:** `DocumentDto`

### 7.4 `GET /api/v1/documents/{id}/preview`
- **200 OK:**
```json
{
  "id": "uuid",
  "originalFileName": "2026-12_bank_statement.pdf",
  "extension": "pdf",
  "contentType": "application/pdf",
  "fileSizeBytes": 24510,
  "status": "CLASSIFIED",
  "documentType": "BANK_STATEMENT",
  "confidence": 0.93,
  "detectedPeriod": "2026-12",
  "isCorrupted": false,
  "isDuplicate": false,
  "parseError": null,
  "extractedText": "Full extracted text up to 16KB...",
  "metadata": {
    "pageCount": 2,
    "parser": "Apache PDFBox"
  }
}
```

### 7.5 `GET /api/v1/documents/{id}/download`
- **200 OK:** Raw binary file stream with `Content-Type` and `Content-Disposition: attachment; filename="..."`.

### 7.6 `POST /api/v1/documents/{id}/confirm-classification` (`ADMIN`, `OPERATOR`, `ACCOUNTANT`)
Used to resolve `MANUAL_REVIEW_REQUIRED` (or correct any misclassified file).
- **Request:**
```json
{
  "documentType": "BANK_STATEMENT",
  "detectedPeriod": "2026-12",
  "notes": "人工核对扫描件确认系12月建行流水",
  "resumeTaskId": "uuid"
}
```
- **200 OK:**
```json
{
  "document": { "...DocumentDto with status CONFIRMED (or WRONG_PERIOD if detectedPeriod != billingPeriod)..." },
  "taskResumed": true,
  "taskState": "VALIDATE_COMPLETENESS"
}
```

---

## 8. Workflow Tasks & Execution Engine

### 8.1 `GET /api/v1/tasks`
- **Query Params:** `customerId`, `billingPeriod`, `state` (`WorkflowState`), `executionStatus` (`TaskExecutionStatus`), `page`, `size`.
- **200 OK:** `PageResponse<WorkflowTaskSummaryDto>`
```json
{
  "items": [
    {
      "id": "uuid",
      "title": "星辰精密制造有限公司 2026-12 资料核查",
      "customerId": "uuid",
      "customerCode": "CLIENT-A",
      "customerName": "星辰精密制造有限公司",
      "billingPeriod": "2026-12",
      "currentState": "HUMAN_APPROVAL",
      "executionStatus": "WAITING_HUMAN",
      "failedStep": null,
      "cycleNumber": 1,
      "stepCount": 9,
      "retryCount": 0,
      "totalDurationMs": 860,
      "pendingApprovalId": "uuid",
      "pendingApprovalType": "SEND_CLIENT_NOTIFICATION",
      "createdBy": "admin",
      "createdAt": "2026-12-25T09:00:00Z",
      "updatedAt": "2026-12-25T09:00:01Z",
      "completedAt": null
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 5,
  "totalPages": 1
}
```

### 8.2 `POST /api/v1/tasks`
- **Request:**
```json
{
  "customerId": "uuid",
  "billingPeriod": "2026-12",
  "title": "康泰医疗器械贸易有限公司 2026-12 资料核查",
  "autoStart": true
}
```
- **201 Created:** `WorkflowTaskDetailDto`

### 8.3 `POST /api/v1/tasks/demo-run`
One-click live workflow demo endpoint. Defaults to seeded Client E (`CLIENT-E` — 康泰医疗器械贸易有限公司, `2026-12`) if body is omitted/empty, creates a new task, executes the full deterministic workflow engine live, and stops cleanly at `HUMAN_APPROVAL` (`SEND_CLIENT_NOTIFICATION`).
- **Request (optional):** `{ "customerId": "uuid", "billingPeriod": "2026-12" }`
- **201 Created:** `WorkflowTaskDetailDto`

### 8.4 `GET /api/v1/tasks/{id}`
- **200 OK:** `WorkflowTaskDetailDto`
```json
{
  "id": "uuid",
  "title": "星辰精密制造有限公司 2026-12 资料核查",
  "customerId": "uuid",
  "customerCode": "CLIENT-A",
  "customerName": "星辰精密制造有限公司",
  "billingPeriod": "2026-12",
  "currentState": "HUMAN_APPROVAL",
  "executionStatus": "WAITING_HUMAN",
  "failedStep": null,
  "cycleNumber": 1,
  "retryCount": 0,
  "totalDurationMs": 860,
  "lastError": null,
  "missingReport": {
    "complete": false,
    "requiredTotal": 4,
    "satisfiedTotal": 2,
    "missingItems": [
      { "documentType": "BANK_STATEMENT", "requiredCount": 1, "validCount": 0, "reason": "缺少 2026-12 银行流水" },
      { "documentType": "PAYROLL", "requiredCount": 1, "validCount": 0, "reason": "缺少 2026-12 工资表" }
    ],
    "excludedDocuments": []
  },
  "steps": [
    {
      "id": "uuid",
      "taskId": "uuid",
      "stepName": "LOAD_CUSTOMER",
      "cycleNumber": 1,
      "status": "SUCCEEDED",
      "attempt": 1,
      "startedAt": "2026-12-25T09:00:00.100Z",
      "finishedAt": "2026-12-25T09:00:00.120Z",
      "durationMs": 20,
      "inputSummary": "{\"customerId\":\"...\"}",
      "outputSummary": "{\"code\":\"CLIENT-A\",\"status\":\"ACTIVE\"}",
      "errorMessage": null,
      "idempotencyKey": "taskId:LOAD_CUSTOMER:1"
    }
  ],
  "documents": [ "...DocumentDto[] for customerId + billingPeriod..." ],
  "approvals": [ "...ApprovalRequestDto[] for task..." ],
  "notifications": [ "...NotificationDto[] for task..." ],
  "toolCalls": [ "...ToolCallLogDto[] for task..." ],
  "llmCalls": [ "...LlmCallLogDto[] for task..." ],
  "createdBy": "admin",
  "createdAt": "2026-12-25T09:00:00Z",
  "updatedAt": "2026-12-25T09:00:01Z",
  "completedAt": null
}
```

### 8.5 Task Lifecycle Actions
- `POST /api/v1/tasks/{id}/run` — Starts a `START` / `PENDING` task. Returns `200 OK` with `WorkflowTaskDetailDto`.
- `POST /api/v1/tasks/{id}/resume` — Resumes a `RUNNING` (interrupted) or `WAITING_MANUAL_DOCUMENT_REVIEW` task. Returns `200 OK` with `WorkflowTaskDetailDto`.
- `POST /api/v1/tasks/{id}/retry` — Retries a `FAILED` task from `failedStep`. Returns `200 OK` with `WorkflowTaskDetailDto`.
- `POST /api/v1/tasks/{id}/recheck` — Triggers `RECHECK` from `WAIT_FOR_UPLOAD`, `WAITING_MANUAL_DOCUMENT_REVIEW`, or `APPROVAL_REJECTED` (increments `cycleNumber` and re-runs inspection/classification/validation). Returns `200 OK` with `WorkflowTaskDetailDto`.
- `POST /api/v1/tasks/{id}/request-status-override` — Creates a `TASK_STATUS_OVERRIDE` `ApprovalRequest`.
  - **Request:** `{ "targetState": "CANCELLED", "reason": "客户本月暂缓报税" }`
  - **202 Accepted:** `ApprovalRequestDto`

---

## 9. Human Approval Center

### 9.1 `GET /api/v1/approvals`
- **Query Params:** `status` (`ApprovalStatus`), `type` (`ApprovalType`), `taskId`, `customerId`, `page`, `size`.
- **200 OK:** `PageResponse<ApprovalRequestDto>`
```json
{
  "items": [
    {
      "id": "uuid",
      "type": "SEND_CLIENT_NOTIFICATION",
      "status": "PENDING",
      "taskId": "uuid",
      "taskTitle": "星辰精密制造有限公司 2026-12 资料核查",
      "taskCurrentState": "HUMAN_APPROVAL",
      "customerId": "uuid",
      "customerCode": "CLIENT-A",
      "customerName": "星辰精密制造有限公司",
      "billingPeriod": "2026-12",
      "title": "发送 2026-12 缺失资料补交提醒",
      "summary": "缺少 2 项必需资料：银行流水、工资表",
      "notificationId": "uuid",
      "notificationSubject": "【资料补交提醒】星辰精密制造有限公司 2026-12 月度记账资料核查结果",
      "notificationContent": "尊敬的林总：您好！...",
      "notificationAdapterMode": "DEMO_PERSISTED",
      "notificationSimulated": true,
      "missingReport": { "...MissingReportDto..." },
      "proposedPayload": null,
      "currentPayload": null,
      "requestedBy": "system-workflow",
      "decidedBy": null,
      "decisionComment": null,
      "createdAt": "2026-12-25T09:00:01Z",
      "decidedAt": null
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1
}
```

### 9.2 `GET /api/v1/approvals/{id}`
- **200 OK:** `ApprovalRequestDto`

### 9.3 `POST /api/v1/approvals/{id}/approve`
- **Request:**
```json
{
  "comment": "核查无误，批准发送补交提醒",
  "editedNotificationSubject": "（可选）修改后的通知主题",
  "editedNotificationContent": "（可选）修改后的通知正文"
}
```
- **200 OK:**
```json
{
  "approval": { "...ApprovalRequestDto with status APPROVED..." },
  "taskState": "WAIT_FOR_UPLOAD",
  "taskExecutionStatus": "WAITING_CLIENT",
  "message": "Approval granted and workflow continuation executed"
}
```

### 9.4 `POST /api/v1/approvals/{id}/reject`
- **Request:**
```json
{
  "comment": "请先电话核实客户工资表是否已邮寄纸质版"
}
```
- **200 OK:**
```json
{
  "approval": { "...ApprovalRequestDto with status REJECTED..." },
  "taskState": "APPROVAL_REJECTED",
  "taskExecutionStatus": "REJECTED",
  "message": "Approval rejected"
}
```

---

## 10. Notifications

### 10.1 `GET /api/v1/notifications`
- **Query Params:** `customerId`, `taskId`, `status` (`NotificationStatus`), `page`, `size`.
- **200 OK:** `PageResponse<NotificationDto>`
```json
{
  "items": [
    {
      "id": "uuid",
      "taskId": "uuid",
      "customerId": "uuid",
      "customerName": "星辰精密制造有限公司",
      "channel": "DEMO_EMAIL",
      "recipientName": "林致远",
      "recipientContact": "lin.zhiyuan@xingchen-mfg.example",
      "subject": "【资料补交提醒】星辰精密制造有限公司 2026-12 月度记账资料核查结果",
      "content": "尊敬的林总：...",
      "status": "SENT_SIMULATED",
      "adapterMode": "DEMO_PERSISTED",
      "simulated": true,
      "approvalRequestId": "uuid",
      "sentAt": "2026-12-25T09:10:00Z",
      "createdAt": "2026-12-25T09:00:01Z"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 2,
  "totalPages": 1
}
```

---

## 11. Observability Logs

### 11.1 `GET /api/v1/logs/steps`
- **Query Params:** `taskId`, `stepName` (`WorkflowState`), `status` (`StepStatus`), `page`, `size`.
- **200 OK:** `PageResponse<WorkflowStepExecutionDto>` (fields: `id`, `taskId`, `taskTitle`, `stepName`, `cycleNumber`, `status`, `attempt`, `startedAt`, `finishedAt`, `durationMs`, `inputSummary`, `outputSummary`, `errorMessage`, `idempotencyKey`).

### 11.2 `GET /api/v1/logs/tools`
- **Query Params:** `taskId`, `toolName`, `status` (`ToolCallStatus`), `page`, `size`.
- **200 OK:** `PageResponse<ToolCallLogDto>`
```json
{
  "items": [
    {
      "id": "uuid",
      "taskId": "uuid",
      "stepName": "CLASSIFY_DOCUMENTS",
      "toolName": "classifyDocument",
      "status": "SUCCEEDED",
      "inputJson": "{\"documentId\":\"...\"}",
      "outputJson": "{\"documentType\":\"INVOICE\",\"confidence\":0.95}",
      "errorMessage": null,
      "durationMs": 42,
      "idempotencyKey": "docId:CLASSIFY:1",
      "executedBy": "system-workflow",
      "createdAt": "2026-12-25T09:00:00Z"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 10,
  "totalPages": 1
}
```

### 11.3 `GET /api/v1/logs/llm`
- **Query Params:** `taskId`, `mode` (`openai` | `demo`), `validOutput` (boolean), `page`, `size`.
- **200 OK:** `PageResponse<LlmCallLogDto>`
```json
{
  "items": [
    {
      "id": "uuid",
      "taskId": "uuid",
      "documentId": "uuid",
      "operation": "CLASSIFY_DOCUMENT",
      "provider": "demo",
      "modelName": "demo-deterministic-v1",
      "promptTokens": 180,
      "completionTokens": 65,
      "totalTokens": 245,
      "latencyMs": 38,
      "validStructuredOutput": true,
      "retryCount": 0,
      "errorMessage": null,
      "createdAt": "2026-12-25T09:00:00Z"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 6,
  "totalPages": 1
}
```

### 11.4 `GET /api/v1/logs/audit`
- **Query Params:** `actorUsername`, `action`, `resourceType`, `page`, `size`.
- **200 OK:** `PageResponse<AuditLogDto>`
```json
{
  "items": [
    {
      "id": "uuid",
      "actorUsername": "admin",
      "actorRole": "ADMIN",
      "action": "APPROVAL_APPROVED",
      "resourceType": "APPROVAL_REQUEST",
      "resourceId": "uuid",
      "details": "Approved SEND_CLIENT_NOTIFICATION for CLIENT-A 2026-12",
      "clientIp": "127.0.0.1",
      "createdAt": "2026-12-25T09:10:00Z"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 15,
  "totalPages": 1
}
```

---

## 12. Agent Evaluation Suite

### 12.1 `GET /api/v1/evaluation/scenarios`
- **200 OK:** Array of `EvaluationScenarioDto` (all 8 canonical scenarios):
```json
[
  { "id": "SCENARIO_1_NORMAL_COMPLETE", "name": "正常完整资料闭环", "category": "COMPLETENESS_AND_HITL", "description": "全部必需资料齐全，验证停留在 FINAL_COMPLETION 审批，批准后通知会计并完成" },
  { "id": "SCENARIO_2_MISSING_BANK_STATEMENT", "name": "缺失银行流水检测与追催", "category": "MISSING_DETECTION", "description": "缺少银行流水时准确识别缺失项并生成待审批补交提醒" },
  { "id": "SCENARIO_3_MISSING_INVOICE", "name": "缺失发票检测与补交闭环", "category": "MISSING_DETECTION", "description": "缺少发票时拦截完成，补交后复核通过" },
  { "id": "SCENARIO_4_DUPLICATE_UPLOAD", "name": "重复文件 SHA-256 拦截", "category": "DEDUPLICATION", "description": "相同哈希重复上传被标记为 DUPLICATE，不重复计入有效资料" },
  { "id": "SCENARIO_5_UNRECOGNIZABLE_MANUAL_REVIEW", "name": "低置信度/无法识别文件转人工复核", "category": "UNCERTAINTY_HANDLING", "description": "无法识别的扫描件触发 WAITING_MANUAL_DOCUMENT_REVIEW 人工确认门禁" },
  { "id": "SCENARIO_6_CORRUPTED_FILE", "name": "损坏文件解析拦截", "category": "FILE_INTEGRITY", "description": "损坏 PDF 被 Apache PDFBox 捕获并标记 CORRUPTED，排除在有效资料外" },
  { "id": "SCENARIO_7_WRONG_BILLING_PERIOD", "name": "跨账期文件校验拦截", "category": "PERIOD_VALIDATION", "description": "2026-11 银行流水误传至 2026-12 任务时标记 WRONG_PERIOD 且不计入齐全" },
  { "id": "SCENARIO_8_MALFORMED_LLM_OUTPUT_RETRY", "name": "LLM 结构化输出异常重试与安全降级", "category": "LLM_RESILIENCE", "description": "模拟 LLM 返回非法 JSON，验证引擎自动重试校验并安全恢复或失败" }
]
```

### 12.2 `POST /api/v1/evaluation/run`
- **Request (optional):** `{ "scenarioIds": ["SCENARIO_1_NORMAL_COMPLETE"] }` (omit or empty to run all 8).
- **200 OK:** `EvaluationRunReportDto`
```json
{
  "runId": "uuid",
  "executedAt": "2026-12-25T10:45:00Z",
  "totalScenarios": 8,
  "passedScenarios": 8,
  "failedScenarios": 0,
  "passRate": 1.0,
  "hitlGuardrailCompliant": true,
  "duplicatePreventionCompliant": true,
  "failureRecoveryCompliant": true,
  "totalDurationMs": 540,
  "results": [
    {
      "scenarioId": "SCENARIO_1_NORMAL_COMPLETE",
      "name": "正常完整资料闭环",
      "category": "COMPLETENESS_AND_HITL",
      "passed": true,
      "durationMs": 68,
      "expectedOutcome": "Pause at HUMAN_APPROVAL(FINAL_COMPLETION), complete after approval",
      "actualOutcome": "Paused at HUMAN_APPROVAL(FINAL_COMPLETION); completed after approval with accountant notification",
      "assertions": [
        "All required docs validated",
        "Direct completion blocked without approval",
        "Accountant notified exactly once"
      ],
      "errorMessage": null
    }
  ]
}
```

---

## 13. Runtime Status & Policy Settings

### 13.1 `GET /api/v1/settings/runtime`
- **200 OK:**
```json
{
  "activeProfile": "local",
  "databaseMode": "H2_FILE_POSTGRESQL_COMPAT",
  "llmConfiguredMode": "demo",
  "llmEffectiveMode": "demo",
  "llmModelName": "demo-deterministic-v1",
  "llmFallbackActive": true,
  "llmFallbackReason": "No EWA_LLM_API_KEY configured; using explicit DemoDeterministicLlmGateway",
  "notificationAdapterMode": "DEMO_PERSISTED",
  "notificationSimulated": true,
  "storageDirectory": "./storage/uploads",
  "maxUploadSizeMb": 15,
  "allowedExtensions": ["pdf", "docx", "xlsx", "csv", "png", "jpg", "jpeg", "webp"],
  "rateLimitPerMinute": 120,
  "healthStatus": "UP"
}
```

### 13.2 `GET /api/v1/settings/policies`
- **200 OK:** `SystemPolicyDto`
```json
{
  "confidenceThreshold": 0.75,
  "requireApprovalForClientNotification": true,
  "requireApprovalForFinalCompletion": true,
  "requireApprovalForCustomerProfileUpdate": true,
  "requireApprovalForTaskStatusOverride": true,
  "maxStepRetries": 3,
  "stepTimeoutMs": 15000,
  "rateLimitPerMinute": 120,
  "updatedBy": "admin",
  "updatedAt": "2026-12-25T08:00:00Z"
}
```

### 13.3 `PUT /api/v1/settings/policies` (`ADMIN` only)
- **Request:**
```json
{
  "confidenceThreshold": 0.75,
  "requireApprovalForCustomerProfileUpdate": true,
  "maxStepRetries": 3,
  "stepTimeoutMs": 15000,
  "rateLimitPerMinute": 120
}
```
> Note: `requireApprovalForClientNotification`, `requireApprovalForFinalCompletion`, and `requireApprovalForTaskStatusOverride` are mandatory enterprise guardrails and remain enforced (`true`).
- **200 OK:** Updated `SystemPolicyDto`.
