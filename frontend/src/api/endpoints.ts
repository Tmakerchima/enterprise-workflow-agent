import { apiDownload, apiRequest } from './client'
import type {
  ApprovalDecisionResponse,
  ApprovalRequestDto,
  ApprovalStatus,
  ApprovalType,
  ApproveDecisionRequest,
  AuditLogDto,
  ConfirmClassificationRequest,
  ConfirmClassificationResponse,
  CreateCustomerRequest,
  CreateTaskRequest,
  CustomerDetailDto,
  CustomerMutationResponse,
  CustomerRequirementDto,
  CustomerStatus,
  CustomerSummaryDto,
  DashboardStatsDto,
  DocumentDto,
  DocumentPreviewDto,
  DocumentStatus,
  DocumentType,
  EvaluationRunReportDto,
  EvaluationScenarioDto,
  HealthDto,
  LlmCallLogDto,
  LoginRequest,
  LoginResponse,
  NotificationDto,
  NotificationStatus,
  PageResponse,
  RejectDecisionRequest,
  RuntimeSettingsDto,
  StepStatus,
  SystemPolicyDto,
  TaskExecutionStatus,
  TaxpayerType,
  ToolCallLogDto,
  ToolCallStatus,
  UpdateCustomerRequest,
  UpdateSystemPolicyRequest,
  UserProfileDto,
  WorkflowState,
  WorkflowStepExecutionDto,
  WorkflowTaskDetailDto,
  WorkflowTaskSummaryDto
} from '@/types/api'

export const healthApi = {
  get: (options?: {
    timeoutMs?: number
    retries?: number
    retryDelayMs?: number
    onRetry?: (attempt: number, reason: string) => void
  }) =>
    apiRequest<HealthDto>('/health', {
      auth: false,
      timeoutMs: options?.timeoutMs ?? 25_000,
      retries: options?.retries ?? 2,
      retryDelayMs: options?.retryDelayMs,
      onRetry: options?.onRetry
    })
}

export const authApi = {
  login: (
    payload: LoginRequest,
    options?: {
      timeoutMs?: number
      retries?: number
      retryDelayMs?: number
      onRetry?: (attempt: number, reason: string) => void
    }
  ) =>
    apiRequest<LoginResponse>('/auth/login', {
      method: 'POST',
      body: payload,
      auth: false,
      timeoutMs: options?.timeoutMs ?? 30_000,
      retries: options?.retries ?? 2,
      retryDelayMs: options?.retryDelayMs,
      onRetry: options?.onRetry
    }),
  me: () => apiRequest<UserProfileDto>('/auth/me')
}

export const dashboardApi = {
  getStats: () => apiRequest<DashboardStatsDto>('/dashboard/stats')
}

export const customersApi = {
  list: (params?: {
    search?: string
    status?: CustomerStatus | ''
    taxpayerType?: TaxpayerType | ''
    page?: number
    size?: number
  }) => apiRequest<PageResponse<CustomerSummaryDto>>('/customers', { query: params }),

  get: (id: string) => apiRequest<CustomerDetailDto>(`/customers/${id}`),

  create: (payload: CreateCustomerRequest) =>
    apiRequest<CustomerDetailDto>('/customers', { method: 'POST', body: payload }),

  update: (id: string, payload: UpdateCustomerRequest) =>
    apiRequest<CustomerMutationResponse>(`/customers/${id}`, { method: 'PUT', body: payload }),

  getRequirements: (id: string) =>
    apiRequest<CustomerRequirementDto[]>(`/customers/${id}/requirements`),

  updateRequirements: (
    id: string,
    payload: { requireApproval: boolean; requirements: Omit<CustomerRequirementDto, 'id'>[] }
  ) =>
    apiRequest<CustomerMutationResponse>(`/customers/${id}/requirements`, {
      method: 'PUT',
      body: payload
    })
}

export const documentsApi = {
  list: (params?: {
    customerId?: string
    billingPeriod?: string
    documentType?: DocumentType | ''
    status?: DocumentStatus | ''
    search?: string
    page?: number
    size?: number
  }) => apiRequest<PageResponse<DocumentDto>>('/documents', { query: params }),

  get: (id: string) => apiRequest<DocumentDto>(`/documents/${id}`),

  preview: (id: string) => apiRequest<DocumentPreviewDto>(`/documents/${id}/preview`),

  download: (id: string, fileName: string) => apiDownload(`/documents/${id}/download`, fileName),

  upload: (payload: {
    file: File
    customerId: string
    billingPeriod: string
    taskId?: string
    triggerRecheck?: boolean
  }) => {
    const fd = new FormData()
    fd.append('file', payload.file)
    fd.append('customerId', payload.customerId)
    fd.append('billingPeriod', payload.billingPeriod)
    if (payload.taskId) fd.append('taskId', payload.taskId)
    if (payload.triggerRecheck !== undefined) {
      fd.append('triggerRecheck', String(payload.triggerRecheck))
    }
    return apiRequest<DocumentDto>('/documents/upload', { method: 'POST', body: fd })
  },

  confirmClassification: (id: string, payload: ConfirmClassificationRequest) =>
    apiRequest<ConfirmClassificationResponse>(`/documents/${id}/confirm-classification`, {
      method: 'POST',
      body: payload
    })
}

export const tasksApi = {
  list: (params?: {
    customerId?: string
    billingPeriod?: string
    state?: WorkflowState | ''
    executionStatus?: TaskExecutionStatus | ''
    page?: number
    size?: number
  }) => apiRequest<PageResponse<WorkflowTaskSummaryDto>>('/tasks', { query: params }),

  get: (id: string) => apiRequest<WorkflowTaskDetailDto>(`/tasks/${id}`),

  create: (payload: CreateTaskRequest) =>
    apiRequest<WorkflowTaskDetailDto>('/tasks', { method: 'POST', body: payload }),

  demoRun: (payload?: { customerId?: string; billingPeriod?: string }) =>
    apiRequest<WorkflowTaskDetailDto>('/tasks/demo-run', { method: 'POST', body: payload || {} }),

  run: (id: string) => apiRequest<WorkflowTaskDetailDto>(`/tasks/${id}/run`, { method: 'POST' }),

  resume: (id: string) => apiRequest<WorkflowTaskDetailDto>(`/tasks/${id}/resume`, { method: 'POST' }),

  retry: (id: string) => apiRequest<WorkflowTaskDetailDto>(`/tasks/${id}/retry`, { method: 'POST' }),

  recheck: (id: string) => apiRequest<WorkflowTaskDetailDto>(`/tasks/${id}/recheck`, { method: 'POST' }),

  requestStatusOverride: (id: string, payload: { targetState: WorkflowState; reason: string }) =>
    apiRequest<ApprovalRequestDto>(`/tasks/${id}/request-status-override`, {
      method: 'POST',
      body: payload
    })
}

export const approvalsApi = {
  list: (params?: {
    status?: ApprovalStatus | ''
    type?: ApprovalType | ''
    taskId?: string
    customerId?: string
    page?: number
    size?: number
  }) => apiRequest<PageResponse<ApprovalRequestDto>>('/approvals', { query: params }),

  get: (id: string) => apiRequest<ApprovalRequestDto>(`/approvals/${id}`),

  approve: (id: string, payload: ApproveDecisionRequest) =>
    apiRequest<ApprovalDecisionResponse>(`/approvals/${id}/approve`, {
      method: 'POST',
      body: payload
    }),

  reject: (id: string, payload: RejectDecisionRequest) =>
    apiRequest<ApprovalDecisionResponse>(`/approvals/${id}/reject`, {
      method: 'POST',
      body: payload
    })
}

export const notificationsApi = {
  list: (params?: {
    customerId?: string
    taskId?: string
    status?: NotificationStatus | ''
    page?: number
    size?: number
  }) => apiRequest<PageResponse<NotificationDto>>('/notifications', { query: params })
}

export const logsApi = {
  steps: (params?: {
    taskId?: string
    stepName?: WorkflowState | ''
    status?: StepStatus | ''
    page?: number
    size?: number
  }) => apiRequest<PageResponse<WorkflowStepExecutionDto>>('/logs/steps', { query: params }),

  tools: (params?: {
    taskId?: string
    toolName?: string
    status?: ToolCallStatus | ''
    page?: number
    size?: number
  }) => apiRequest<PageResponse<ToolCallLogDto>>('/logs/tools', { query: params }),

  llm: (params?: {
    taskId?: string
    mode?: string
    validOutput?: boolean | ''
    page?: number
    size?: number
  }) => apiRequest<PageResponse<LlmCallLogDto>>('/logs/llm', { query: params }),

  audit: (params?: {
    actorUsername?: string
    action?: string
    resourceType?: string
    page?: number
    size?: number
  }) => apiRequest<PageResponse<AuditLogDto>>('/logs/audit', { query: params })
}

export const evaluationApi = {
  scenarios: () => apiRequest<EvaluationScenarioDto[]>('/evaluation/scenarios'),
  run: (scenarioIds?: string[]) =>
    apiRequest<EvaluationRunReportDto>('/evaluation/run', {
      method: 'POST',
      body: scenarioIds && scenarioIds.length > 0 ? { scenarioIds } : {},
      timeoutMs: 45_000
    })
}

export const settingsApi = {
  getRuntime: () => apiRequest<RuntimeSettingsDto>('/settings/runtime'),
  getPolicies: () => apiRequest<SystemPolicyDto>('/settings/policies'),
  updatePolicies: (payload: UpdateSystemPolicyRequest) =>
    apiRequest<SystemPolicyDto>('/settings/policies', { method: 'PUT', body: payload })
}
