export type Role = 'ADMIN' | 'OPERATOR' | 'ACCOUNTANT'
export type TaxpayerType = 'GENERAL_TAXPAYER' | 'SMALL_SCALE_TAXPAYER'
export type CustomerStatus = 'ACTIVE' | 'INACTIVE'

export type DocumentType =
  | 'BANK_STATEMENT'
  | 'INVOICE'
  | 'SALES_RECORD'
  | 'PURCHASE_RECORD'
  | 'PAYROLL'
  | 'CONTRACT'
  | 'OTHER'
  | 'UNKNOWN'

export type DocumentStatus =
  | 'UPLOADED'
  | 'PARSED'
  | 'CLASSIFIED'
  | 'CONFIRMED'
  | 'MANUAL_REVIEW_REQUIRED'
  | 'CORRUPTED'
  | 'DUPLICATE'
  | 'WRONG_PERIOD'

export type WorkflowState =
  | 'START'
  | 'LOAD_CUSTOMER'
  | 'LOAD_REQUIREMENTS'
  | 'INSPECT_DOCUMENTS'
  | 'CLASSIFY_DOCUMENTS'
  | 'VALIDATE_COMPLETENESS'
  | 'GENERATE_MISSING_LIST'
  | 'GENERATE_NOTIFICATION'
  | 'HUMAN_APPROVAL'
  | 'SEND_NOTIFICATION'
  | 'WAIT_FOR_UPLOAD'
  | 'RECHECK'
  | 'COMPLETED'
  | 'WAITING_MANUAL_DOCUMENT_REVIEW'
  | 'APPROVAL_REJECTED'
  | 'FAILED'
  | 'CANCELLED'

export type TaskExecutionStatus =
  | 'PENDING'
  | 'RUNNING'
  | 'WAITING_HUMAN'
  | 'WAITING_CLIENT'
  | 'COMPLETED'
  | 'REJECTED'
  | 'FAILED'
  | 'CANCELLED'

export type StepStatus = 'PENDING' | 'RUNNING' | 'SUCCEEDED' | 'WAITING' | 'FAILED' | 'SKIPPED'

export type ApprovalType =
  | 'SEND_CLIENT_NOTIFICATION'
  | 'FINAL_COMPLETION'
  | 'CUSTOMER_PROFILE_UPDATE'
  | 'TASK_STATUS_OVERRIDE'

export type ApprovalStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'EXPIRED'
export type NotificationChannel = 'DEMO_EMAIL' | 'DEMO_WECHAT' | 'INTERNAL_ACCOUNTANT'
export type NotificationStatus = 'DRAFT' | 'PENDING_APPROVAL' | 'SENT_SIMULATED' | 'CANCELLED'
export type ToolCallStatus = 'SUCCEEDED' | 'FAILED' | 'RETRIED' | 'BLOCKED_BY_POLICY'

export interface ApiErrorEnvelope {
  timestamp: string
  status: number
  error: string
  message: string
  path: string
  code?: string
}

export interface PageResponse<T> {
  items: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface HealthDto {
  status: string
  service: string
  version: string
  database: string
  profile: string
  llmMode: string
  notificationAdapterMode: string
  timestamp: string
}

export interface UserProfileDto {
  id: string
  username: string
  displayName: string
  email: string
  role: Role
  organizationId: string
  organizationName: string
}

export interface LoginRequest {
  username: string
  password: string
}

export interface LoginResponse {
  accessToken: string
  tokenType: string
  expiresInMs: number
  user: UserProfileDto
}

export interface PendingApprovalBriefDto {
  id: string
  type: ApprovalType
  status: ApprovalStatus
  taskId: string | null
  customerId: string | null
  customerName: string | null
  billingPeriod: string | null
  title: string
  createdAt: string
}

export interface RecentTaskBriefDto {
  id: string
  title: string
  customerId: string
  customerCode: string
  customerName: string
  billingPeriod: string
  currentState: WorkflowState
  executionStatus: TaskExecutionStatus
  cycleNumber: number
  retryCount: number
  totalDurationMs: number | null
  updatedAt: string
}

export interface DashboardStatsDto {
  totalTasks: number
  runningTasks: number
  waitingHumanTasks: number
  waitingClientTasks: number
  pendingApprovalCount: number
  completedTasks: number
  failedTasks: number
  avgDurationMs: number | null
  totalCustomers: number
  totalDocuments: number
  manualReviewDocuments: number
  stateBreakdown: Record<string, number>
  pendingApprovals: PendingApprovalBriefDto[]
  recentTasks: RecentTaskBriefDto[]
}

export interface CustomerRequirementDto {
  id?: string
  documentType: DocumentType
  required: boolean
  minCount: number
  description: string
}

export interface CustomerSummaryDto {
  id: string
  code: string
  name: string
  taxpayerType: TaxpayerType
  industry: string
  contactName: string
  contactEmail: string
  contactPhone: string
  status: CustomerStatus
  notes: string | null
  requiredDocumentCount: number
  uploadedDocumentCount: number
  latestTaskState: WorkflowState | null
  latestTaskId: string | null
  createdAt: string
  updatedAt: string
}

export interface CustomerDetailDto {
  id: string
  code: string
  name: string
  taxpayerType: TaxpayerType
  industry: string
  contactName: string
  contactEmail: string
  contactPhone: string
  status: CustomerStatus
  notes: string | null
  requirements: CustomerRequirementDto[]
  recentDocuments: DocumentDto[]
  taskHistory: WorkflowTaskSummaryDto[]
  createdAt: string
  updatedAt: string
}

export interface CreateCustomerRequest {
  code: string
  name: string
  taxpayerType: TaxpayerType
  industry: string
  contactName: string
  contactEmail: string
  contactPhone: string
  notes?: string
  requirements?: Omit<CustomerRequirementDto, 'id'>[]
}

export interface UpdateCustomerRequest {
  name: string
  taxpayerType: TaxpayerType
  industry: string
  contactName: string
  contactEmail: string
  contactPhone: string
  status: CustomerStatus
  notes?: string
  requireApproval?: boolean
}

export interface CustomerMutationResponse {
  applied: boolean
  approvalRequired: boolean
  customer?: Partial<CustomerDetailDto> | null
  requirements?: CustomerRequirementDto[] | null
  approvalRequest?: Partial<ApprovalRequestDto> | null
  message: string
}

export interface DocumentDto {
  id: string
  customerId: string
  customerCode: string
  customerName: string
  billingPeriod: string
  originalFileName: string
  extension: string
  contentType: string
  fileSizeBytes: number
  sha256: string
  versionNumber: number
  documentType: DocumentType
  status: DocumentStatus
  confidence: number | null
  detectedPeriod: string | null
  classificationReason: string | null
  isDuplicate: boolean
  duplicateOfId: string | null
  isCorrupted: boolean
  parseError: string | null
  pageCount: number | null
  sheetCount: number | null
  imageWidth: number | null
  imageHeight: number | null
  extractedTextSnippet: string | null
  confirmedBy: string | null
  confirmedAt: string | null
  uploadedBy: string | null
  createdAt: string
}

export interface DocumentPreviewDto {
  id: string
  originalFileName: string
  extension: string
  contentType: string
  fileSizeBytes: number
  status: DocumentStatus
  documentType: DocumentType
  confidence: number | null
  detectedPeriod: string | null
  isCorrupted: boolean
  isDuplicate: boolean
  parseError: string | null
  extractedText: string | null
  metadata: Record<string, unknown> | null
}

export interface ConfirmClassificationRequest {
  documentType: DocumentType
  detectedPeriod?: string
  notes?: string
  resumeTaskId?: string
}

export interface ConfirmClassificationResponse {
  document: DocumentDto
  taskResumed: boolean
  taskState: WorkflowState | null
}

export interface MissingItemDto {
  documentType: DocumentType
  requiredCount: number
  validCount: number
  reason: string
}

export interface ExcludedDocumentDto {
  documentId: string
  fileName: string
  status: DocumentStatus
  reason: string
}

export interface MissingReportDto {
  complete: boolean
  requiredTotal: number
  satisfiedTotal: number
  missingItems: MissingItemDto[]
  excludedDocuments: ExcludedDocumentDto[]
}

export interface WorkflowStepExecutionDto {
  id: string
  taskId: string
  taskTitle?: string
  stepName: WorkflowState
  cycleNumber: number
  status: StepStatus
  attempt: number
  startedAt: string | null
  finishedAt: string | null
  durationMs: number | null
  inputSummary: string | null
  outputSummary: string | null
  errorMessage: string | null
  idempotencyKey: string | null
}

export interface WorkflowTaskSummaryDto {
  id: string
  title: string
  customerId: string
  customerCode: string
  customerName: string
  billingPeriod: string
  currentState: WorkflowState
  executionStatus: TaskExecutionStatus
  failedStep: WorkflowState | null
  cycleNumber: number
  stepCount: number
  retryCount: number
  totalDurationMs: number | null
  pendingApprovalId: string | null
  pendingApprovalType: ApprovalType | null
  createdBy: string | null
  createdAt: string
  updatedAt: string
  completedAt: string | null
}

export interface WorkflowTaskDetailDto {
  id: string
  title: string
  customerId: string
  customerCode: string
  customerName: string
  billingPeriod: string
  currentState: WorkflowState
  executionStatus: TaskExecutionStatus
  failedStep: WorkflowState | null
  cycleNumber: number
  retryCount: number
  totalDurationMs: number | null
  lastError: string | null
  missingReport: MissingReportDto | null
  steps: WorkflowStepExecutionDto[]
  documents: DocumentDto[]
  approvals: ApprovalRequestDto[]
  notifications: NotificationDto[]
  toolCalls: ToolCallLogDto[]
  llmCalls: LlmCallLogDto[]
  createdBy: string | null
  createdAt: string
  updatedAt: string
  completedAt: string | null
}

export interface CreateTaskRequest {
  customerId: string
  billingPeriod: string
  title?: string
  autoStart?: boolean
}

export interface ApprovalRequestDto {
  id: string
  type: ApprovalType
  status: ApprovalStatus
  taskId: string | null
  taskTitle: string | null
  taskCurrentState: WorkflowState | null
  customerId: string | null
  customerCode: string | null
  customerName: string | null
  billingPeriod: string | null
  title: string
  summary: string | null
  notificationId: string | null
  notificationSubject: string | null
  notificationContent: string | null
  notificationAdapterMode: string | null
  notificationSimulated: boolean | null
  missingReport: MissingReportDto | null
  proposedPayload: string | null
  currentPayload: string | null
  requestedBy: string | null
  decidedBy: string | null
  decisionComment: string | null
  createdAt: string
  decidedAt: string | null
}

export interface ApproveDecisionRequest {
  comment?: string
  editedNotificationSubject?: string
  editedNotificationContent?: string
}

export interface RejectDecisionRequest {
  comment: string
}

export interface ApprovalDecisionResponse {
  approval: ApprovalRequestDto
  taskState: WorkflowState | null
  taskExecutionStatus: TaskExecutionStatus | null
  message: string
}

export interface NotificationDto {
  id: string
  taskId: string | null
  customerId: string | null
  customerName: string | null
  channel: NotificationChannel
  recipientName: string
  recipientContact: string
  subject: string
  content: string
  status: NotificationStatus
  adapterMode: string
  simulated: boolean
  approvalRequestId: string | null
  sentAt: string | null
  createdAt: string
}

export interface ToolCallLogDto {
  id: string
  taskId: string | null
  stepName: string | null
  toolName: string
  status: ToolCallStatus
  inputJson: string | null
  outputJson: string | null
  errorMessage: string | null
  durationMs: number | null
  idempotencyKey: string | null
  executedBy: string | null
  createdAt: string
}

export interface LlmCallLogDto {
  id: string
  taskId: string | null
  documentId: string | null
  operation: string
  provider: string
  modelName: string
  promptTokens: number | null
  completionTokens: number | null
  totalTokens: number | null
  latencyMs: number | null
  validStructuredOutput: boolean
  retryCount: number
  errorMessage: string | null
  createdAt: string
}

export interface AuditLogDto {
  id: string
  actorUsername: string
  actorRole: string
  action: string
  resourceType: string
  resourceId: string | null
  details: string | null
  clientIp: string | null
  createdAt: string
}

export interface EvaluationScenarioDto {
  id: string
  name: string
  category: string
  description: string
}

export interface EvaluationScenarioResultDto {
  scenarioId: string
  name: string
  category: string
  passed: boolean
  durationMs: number
  expectedOutcome: string
  actualOutcome: string
  assertions: string[]
  errorMessage: string | null
}

export interface EvaluationRunReportDto {
  runId: string
  executedAt: string
  totalScenarios: number
  passedScenarios: number
  failedScenarios: number
  passRate: number
  hitlGuardrailCompliant: boolean
  duplicatePreventionCompliant: boolean
  failureRecoveryCompliant: boolean
  totalDurationMs: number
  results: EvaluationScenarioResultDto[]
}

export interface RuntimeSettingsDto {
  activeProfile: string
  databaseMode: string
  llmConfiguredMode: string
  llmEffectiveMode: string
  llmModelName: string
  llmFallbackActive: boolean
  llmFallbackReason: string | null
  notificationAdapterMode: string
  notificationSimulated: boolean
  storageDirectory: string
  maxUploadSizeMb: number
  allowedExtensions: string[]
  rateLimitPerMinute: number
  healthStatus: string
}

export interface SystemPolicyDto {
  confidenceThreshold: number
  requireApprovalForClientNotification: boolean
  requireApprovalForFinalCompletion: boolean
  requireApprovalForCustomerProfileUpdate: boolean
  requireApprovalForTaskStatusOverride: boolean
  maxStepRetries: number
  stepTimeoutMs: number
  rateLimitPerMinute: number
  updatedBy: string | null
  updatedAt: string | null
}

export interface UpdateSystemPolicyRequest {
  confidenceThreshold: number
  requireApprovalForCustomerProfileUpdate: boolean
  maxStepRetries: number
  stepTimeoutMs: number
  rateLimitPerMinute: number
}
