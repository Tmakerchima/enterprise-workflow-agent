export function formatDateTime(value?: string | null): string {
  if (!value) return '—'
  const d = new Date(value)
  if (Number.isNaN(d.getTime())) return value
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
}

export function formatTimeShort(value?: string | null): string {
  if (!value) return '—'
  const d = new Date(value)
  if (Number.isNaN(d.getTime())) return value
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
}

export function formatDurationMs(ms?: number | null): string {
  if (ms === null || ms === undefined || Number.isNaN(ms)) return '—'
  if (ms < 1000) return `${Math.round(ms)}ms`
  if (ms < 60_000) return `${(ms / 1000).toFixed(2)}s`
  const mins = Math.floor(ms / 60_000)
  const secs = Math.round((ms % 60_000) / 1000)
  return `${mins}m ${secs}s`
}

export function formatBytes(bytes?: number | null): string {
  if (bytes === null || bytes === undefined || Number.isNaN(bytes)) return '—'
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`
}

export function formatPercent(val?: number | null): string {
  if (val === null || val === undefined || Number.isNaN(val)) return '—'
  const pct = val <= 1 ? val * 100 : val
  return `${pct.toFixed(1)}%`
}

export function shortId(id?: string | null, len = 8): string {
  if (!id) return '—'
  return id.length > len ? id.slice(0, len) : id
}

export function safeJsonParse(raw?: string | Record<string, unknown> | unknown[] | null): unknown {
  if (raw === null || raw === undefined) return null
  if (typeof raw !== 'string') return raw
  const trimmed = raw.trim()
  if (!trimmed) return null
  try {
    return JSON.parse(trimmed)
  } catch {
    return trimmed
  }
}

export const WORKFLOW_STATE_META: Record<
  string,
  { label: string; zh: string; tone: 'indigo' | 'emerald' | 'amber' | 'rose' | 'sky' | 'slate' | 'violet'; pulse?: boolean }
> = {
  START: { label: 'START', zh: '初始化', tone: 'slate' },
  CREATED: { label: 'CREATED', zh: '已创建', tone: 'slate' },
  LOAD_CUSTOMER: { label: 'LOAD_CUSTOMER', zh: '加载客户档案', tone: 'indigo', pulse: true },
  LOAD_REQUIREMENTS: { label: 'LOAD_REQUIREMENTS', zh: '加载资料清单', tone: 'indigo', pulse: true },
  INSPECT_DOCUMENTS: { label: 'INSPECT_DOCUMENTS', zh: '文件巡检解析', tone: 'indigo', pulse: true },
  CLASSIFY_DOCUMENTS: { label: 'CLASSIFY_DOCUMENTS', zh: 'AI 智能分类', tone: 'violet', pulse: true },
  VALIDATE_COMPLETENESS: { label: 'VALIDATE_COMPLETENESS', zh: '完整性核查', tone: 'indigo', pulse: true },
  GENERATE_MISSING_LIST: { label: 'GENERATE_MISSING_LIST', zh: '生成缺件清单', tone: 'indigo', pulse: true },
  GENERATE_NOTIFICATION: { label: 'GENERATE_NOTIFICATION', zh: '生成催交话术', tone: 'violet', pulse: true },
  HUMAN_APPROVAL: { label: 'HUMAN_APPROVAL', zh: '待人工审批', tone: 'amber', pulse: true },
  SEND_NOTIFICATION: { label: 'SEND_NOTIFICATION', zh: '发送催交通知', tone: 'sky', pulse: true },
  WAIT_FOR_UPLOAD: { label: 'WAIT_FOR_UPLOAD', zh: '等待客户补交', tone: 'sky', pulse: true },
  RECHECK: { label: 'RECHECK', zh: '复核补交资料', tone: 'indigo', pulse: true },
  COMPLETED: { label: 'COMPLETED', zh: '已完成', tone: 'emerald' },
  WAITING_MANUAL_DOCUMENT_REVIEW: {
    label: 'WAITING_MANUAL_DOCUMENT_REVIEW',
    zh: '待人工确认分类',
    tone: 'amber',
    pulse: true
  },
  APPROVAL_REJECTED: { label: 'APPROVAL_REJECTED', zh: '审批已拒绝', tone: 'rose' },
  FAILED: { label: 'FAILED', zh: '执行失败', tone: 'rose' },
  CANCELLED: { label: 'CANCELLED', zh: '已取消', tone: 'slate' },
  RUNNING: { label: 'RUNNING', zh: '运行中', tone: 'indigo', pulse: true }
}

export const DOCUMENT_TYPE_LABELS: Record<string, string> = {
  BANK_STATEMENT: '银行流水 (BANK_STATEMENT)',
  INVOICE: '发票凭证 (INVOICE)',
  SALES_RECORD: '销售明细 (SALES_RECORD)',
  PURCHASE_RECORD: '采购明细 (PURCHASE_RECORD)',
  PAYROLL: '工资表 (PAYROLL)',
  CONTRACT: '业务合同 (CONTRACT)',
  OTHER: '其他资料 (OTHER)',
  UNKNOWN: '未识别类型 (UNKNOWN)'
}

export const DOCUMENT_TYPE_SHORT: Record<string, string> = {
  BANK_STATEMENT: '银行流水',
  INVOICE: '发票凭证',
  SALES_RECORD: '销售明细',
  PURCHASE_RECORD: '采购明细',
  PAYROLL: '工资表',
  CONTRACT: '业务合同',
  OTHER: '其他资料',
  UNKNOWN: '未识别'
}

export const DOCUMENT_STATUS_META: Record<
  string,
  { zh: string; tone: 'emerald' | 'amber' | 'rose' | 'sky' | 'slate' | 'indigo' }
> = {
  UPLOADED: { zh: '已上传', tone: 'slate' },
  PARSED: { zh: '已解析', tone: 'sky' },
  CLASSIFIED: { zh: 'AI 已分类', tone: 'indigo' },
  CONFIRMED: { zh: '人工已确认', tone: 'emerald' },
  MANUAL_REVIEW_REQUIRED: { zh: '待人工复核', tone: 'amber' },
  CORRUPTED: { zh: '文件损坏', tone: 'rose' },
  DUPLICATE: { zh: '重复文件', tone: 'amber' },
  WRONG_PERIOD: { zh: '账期不符', tone: 'rose' }
}

export const APPROVAL_TYPE_LABELS: Record<string, { zh: string; desc: string }> = {
  SEND_CLIENT_NOTIFICATION: {
    zh: '发送客户催交通知',
    desc: 'AI 已起草缺件催交通知，发送前须经人工复核批准'
  },
  FINAL_COMPLETION: {
    zh: '资料齐备结案确认',
    desc: '所有必需财务资料已齐备，结案并通知主管会计前须人工确认'
  },
  CUSTOMER_PROFILE_UPDATE: {
    zh: '客户敏感档案变更',
    desc: '修改纳税人识别号/联系人等核心档案信息需经过审批留痕'
  },
  TASK_STATUS_OVERRIDE: {
    zh: '人工强制修改任务状态',
    desc: '跳过或覆盖工作流自动状态转移需经审批门禁批准'
  }
}
