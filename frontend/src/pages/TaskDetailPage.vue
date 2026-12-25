<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  ArrowLeft,
  RefreshCw,
  Play,
  FastForward,
  RotateCcw,
  Upload,
  ShieldCheck,
  ShieldAlert,
  AlertTriangle,
  CheckCircle2,
  XCircle,
  SlidersHorizontal,
  Mail,
  Wrench,
  Cpu,
  Clock
} from 'lucide-vue-next'
import AppShell from '@/components/AppShell.vue'
import StatusPill from '@/components/StatusPill.vue'
import WorkflowGraph from '@/components/WorkflowGraph.vue'
import JsonViewer from '@/components/JsonViewer.vue'
import ModalDialog from '@/components/ModalDialog.vue'
import EmptyState from '@/components/EmptyState.vue'
import { approvalsApi, documentsApi, tasksApi } from '@/api/endpoints'
import { useToastStore } from '@/stores/toast'
import type {
  DocumentType,
  WorkflowState,
  WorkflowStepExecutionDto,
  WorkflowTaskDetailDto
} from '@/types/api'
import {
  APPROVAL_TYPE_LABELS,
  DOCUMENT_TYPE_LABELS,
  DOCUMENT_TYPE_SHORT,
  formatDateTime,
  formatDurationMs,
  formatPercent,
  shortId
} from '@/utils/format'

const route = useRoute()
const router = useRouter()
const toast = useToastStore()

const task = ref<WorkflowTaskDetailDto | null>(null)
const loading = ref(true)
const acting = ref(false)
const selectedNode = ref<string | null>(null)

// Inline Approval State
const approvalComment = ref('已核实缺件清单与通知正文，批准执行')
const editedSubject = ref('')
const editedContent = ref('')
const decidingApproval = ref(false)

// Inline Manual Classification State
const manualEdits = reactive<Record<string, { documentType: DocumentType; detectedPeriod: string }>>({})
const confirmingDocId = ref<string | null>(null)

// Supplemental Upload + Recheck Modal
const uploadModalOpen = ref(false)
const supplementalFile = ref<File | null>(null)
const uploadingAndRechecking = ref(false)

// Status Override Modal
const overrideModalOpen = ref(false)
const overrideForm = reactive({
  targetState: 'CANCELLED' as WorkflowState,
  reason: ''
})
const submittingOverride = ref(false)

const confirmableDocTypes: DocumentType[] = [
  'BANK_STATEMENT',
  'INVOICE',
  'SALES_RECORD',
  'PURCHASE_RECORD',
  'PAYROLL',
  'CONTRACT',
  'OTHER'
]

const pendingApproval = computed(() =>
  task.value?.approvals.find((a) => a.status === 'PENDING') || null
)

const manualReviewDocs = computed(() =>
  (task.value?.documents || []).filter((d) => d.status === 'MANUAL_REVIEW_REQUIRED')
)

const selectedSteps = computed<WorkflowStepExecutionDto[]>(() => {
  if (!task.value || !selectedNode.value) return []
  return task.value.steps.filter((s) => s.stepName === selectedNode.value)
})

const activeInspectorStep = computed<WorkflowStepExecutionDto | null>(() => {
  if (selectedSteps.value.length === 0) return null
  return selectedSteps.value[selectedSteps.value.length - 1]
})

const inspectorToolCalls = computed(() => {
  if (!task.value || !selectedNode.value) return []
  return task.value.toolCalls.filter((t) => t.stepName === selectedNode.value)
})

const inspectorLlmCalls = computed(() => {
  if (!task.value || !selectedNode.value) return []
  if (selectedNode.value === 'CLASSIFY_DOCUMENTS') {
    return task.value.llmCalls.filter((l) => l.operation.includes('CLASSIFY'))
  }
  if (selectedNode.value === 'GENERATE_NOTIFICATION') {
    return task.value.llmCalls.filter((l) => l.operation.includes('NOTIFICATION'))
  }
  return []
})

async function loadTask() {
  const id = String(route.params.id)
  loading.value = true
  try {
    const data = await tasksApi.get(id)
    task.value = data
    if (!selectedNode.value) {
      selectedNode.value = data.currentState
    }
    // Init inline approval editor if pending
    const pa = data.approvals.find((a) => a.status === 'PENDING')
    if (pa) {
      editedSubject.value = pa.notificationSubject || ''
      editedContent.value = pa.notificationContent || ''
    }
    // Init inline manual review edits
    for (const d of data.documents) {
      if (d.status === 'MANUAL_REVIEW_REQUIRED' && !manualEdits[d.id]) {
        manualEdits[d.id] = {
          documentType: d.documentType === 'UNKNOWN' ? 'BANK_STATEMENT' : d.documentType,
          detectedPeriod: d.detectedPeriod || data.billingPeriod
        }
      }
    }
  } catch (err) {
    toast.error('加载任务详情失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    loading.value = false
  }
}

async function runLifecycle(action: 'run' | 'resume' | 'retry' | 'recheck') {
  if (!task.value) return
  acting.value = true
  try {
    const fn = {
      run: tasksApi.run,
      resume: tasksApi.resume,
      retry: tasksApi.retry,
      recheck: tasksApi.recheck
    }[action]
    const updated = await fn(task.value.id)
    task.value = updated
    selectedNode.value = updated.currentState
    toast.success('工作流已推进', `当前状态：${updated.currentState}`)
    await loadTask()
  } catch (err) {
    toast.error('执行操作失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    acting.value = false
  }
}

async function handleInlineApprove() {
  if (!pendingApproval.value) return
  decidingApproval.value = true
  try {
    const res = await approvalsApi.approve(pendingApproval.value.id, {
      comment: approvalComment.value.trim() || '批准执行',
      editedNotificationSubject:
        pendingApproval.value.type === 'SEND_CLIENT_NOTIFICATION' ? editedSubject.value : undefined,
      editedNotificationContent:
        pendingApproval.value.type === 'SEND_CLIENT_NOTIFICATION' ? editedContent.value : undefined
    })
    toast.success('审批已通过并继续执行', `任务当前状态：${res.taskState || '已更新'}`)
    await loadTask()
    if (task.value) selectedNode.value = task.value.currentState
  } catch (err) {
    toast.error('审批批准失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    decidingApproval.value = false
  }
}

async function handleInlineReject() {
  if (!pendingApproval.value) return
  if (!approvalComment.value.trim()) {
    toast.warning('请填写拒绝原因')
    return
  }
  decidingApproval.value = true
  try {
    const res = await approvalsApi.reject(pendingApproval.value.id, {
      comment: approvalComment.value.trim()
    })
    toast.warning('审批已拒绝', `任务状态切换为 ${res.taskState || 'APPROVAL_REJECTED'}`)
    await loadTask()
    if (task.value) selectedNode.value = task.value.currentState
  } catch (err) {
    toast.error('审批拒绝操作失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    decidingApproval.value = false
  }
}

async function confirmManualDoc(docId: string) {
  if (!task.value) return
  const form = manualEdits[docId]
  if (!form) return
  confirmingDocId.value = docId
  try {
    const res = await documentsApi.confirmClassification(docId, {
      documentType: form.documentType,
      detectedPeriod: form.detectedPeriod,
      notes: '在任务执行页人工确认分类',
      resumeTaskId: task.value.id
    })
    toast.success(
      '文档分类已确认',
      res.taskResumed
        ? `工作流已自动继续至 ${res.taskState}`
        : '文档已确认，请确认剩余文件后点击继续工作流'
    )
    await loadTask()
    if (task.value) selectedNode.value = task.value.currentState
  } catch (err) {
    toast.error('人工确认失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    confirmingDocId.value = null
  }
}

function onSupplementalFileChange(event: Event) {
  const input = event.target as HTMLInputElement
  if (input.files && input.files.length > 0) {
    supplementalFile.value = input.files[0]
  }
}

async function submitSupplementalUpload() {
  if (!task.value || !supplementalFile.value) {
    toast.warning('请先选择补交的文件')
    return
  }
  uploadingAndRechecking.value = true
  try {
    const doc = await documentsApi.upload({
      file: supplementalFile.value,
      customerId: task.value.customerId,
      billingPeriod: task.value.billingPeriod,
      taskId: task.value.id,
      triggerRecheck: true
    })
    toast.success('补交资料已上传并触发复核', `已上传 ${doc.originalFileName}`)
    uploadModalOpen.value = false
    supplementalFile.value = null
    await loadTask()
    if (task.value) selectedNode.value = task.value.currentState
  } catch (err) {
    toast.error('补交上传失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    uploadingAndRechecking.value = false
  }
}

async function submitStatusOverride() {
  if (!task.value || !overrideForm.reason.trim()) {
    toast.warning('请填写人工状态覆盖申请理由')
    return
  }
  submittingOverride.value = true
  try {
    const req = await tasksApi.requestStatusOverride(task.value.id, {
      targetState: overrideForm.targetState,
      reason: overrideForm.reason.trim()
    })
    toast.warning('状态覆盖审批单已创建', `审批单 ${shortId(req.id, 8)} 已提交至人工审批中心`)
    overrideModalOpen.value = false
    overrideForm.reason = ''
    await loadTask()
  } catch (err) {
    toast.error('申请状态覆盖失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    submittingOverride.value = false
  }
}

watch(() => route.params.id, () => {
  selectedNode.value = null
  loadTask()
})

onMounted(loadTask)
</script>

<template>
  <AppShell>
    <!-- Top Breadcrumb & Controls -->
    <div class="mb-4 flex flex-wrap items-center justify-between gap-3">
      <button
        type="button"
        class="inline-flex items-center gap-1.5 text-xs font-medium text-slate-500 transition hover:text-slate-900"
        @click="router.push('/tasks')"
      >
        <ArrowLeft class="h-3.5 w-3.5" /> 返回任务列表
      </button>

      <div v-if="task" class="flex flex-wrap items-center gap-2">
        <button
          type="button"
          class="inline-flex items-center gap-1.5 rounded-xl border border-slate-200 bg-white px-3 py-1.5 text-xs font-semibold text-slate-700 hover:bg-slate-50"
          @click="loadTask"
        >
          <RefreshCw class="h-3.5 w-3.5" :class="{ 'animate-spin': loading }" />
          刷新轨迹
        </button>

        <button
          v-if="task.currentState === 'START'"
          type="button"
          :disabled="acting"
          class="inline-flex items-center gap-1.5 rounded-xl bg-indigo-600 px-3.5 py-1.5 text-xs font-semibold text-white hover:bg-indigo-700 disabled:opacity-60"
          @click="runLifecycle('run')"
        >
          <Play class="h-3.5 w-3.5" /> 启动执行
        </button>

        <button
          v-if="task.executionStatus === 'RUNNING' || task.currentState === 'WAITING_MANUAL_DOCUMENT_REVIEW'"
          type="button"
          :disabled="acting"
          class="inline-flex items-center gap-1.5 rounded-xl bg-amber-500 px-3.5 py-1.5 text-xs font-semibold text-slate-950 hover:bg-amber-400 disabled:opacity-60"
          @click="runLifecycle('resume')"
        >
          <FastForward class="h-3.5 w-3.5" /> 恢复 / 继续工作流
        </button>

        <button
          v-if="task.currentState === 'FAILED'"
          type="button"
          :disabled="acting"
          class="inline-flex items-center gap-1.5 rounded-xl bg-rose-600 px-3.5 py-1.5 text-xs font-semibold text-white hover:bg-rose-700 disabled:opacity-60"
          @click="runLifecycle('retry')"
        >
          <RotateCcw class="h-3.5 w-3.5" /> 重试失败步骤 ({{ task.failedStep || 'RETRY' }})
        </button>

        <button
          v-if="task.currentState === 'WAIT_FOR_UPLOAD'"
          type="button"
          class="inline-flex items-center gap-1.5 rounded-xl bg-sky-600 px-3.5 py-1.5 text-xs font-semibold text-white hover:bg-sky-700"
          @click="uploadModalOpen = true"
        >
          <Upload class="h-3.5 w-3.5" /> 补交文件并触发复核
        </button>

        <button
          v-if="task.currentState === 'WAIT_FOR_UPLOAD' || task.currentState === 'APPROVAL_REJECTED'"
          type="button"
          :disabled="acting"
          class="inline-flex items-center gap-1.5 rounded-xl border border-sky-200 bg-sky-50 px-3.5 py-1.5 text-xs font-semibold text-sky-800 hover:bg-sky-100 disabled:opacity-60"
          @click="runLifecycle('recheck')"
        >
          <RefreshCw class="h-3.5 w-3.5" /> 仅触发复核 (Recheck)
        </button>

        <button
          v-if="task.currentState !== 'COMPLETED' && task.currentState !== 'CANCELLED'"
          type="button"
          class="inline-flex items-center gap-1.5 rounded-xl border border-slate-200 bg-white px-3 py-1.5 text-xs font-semibold text-slate-700 hover:bg-slate-50"
          @click="overrideModalOpen = true"
        >
          <SlidersHorizontal class="h-3.5 w-3.5" /> 申请人工修改状态
        </button>
      </div>
    </div>

    <div v-if="loading && !task" class="rounded-2xl border border-slate-200 bg-white p-12 text-center text-xs text-slate-500">
      正在加载工作流执行详情...
    </div>

    <template v-else-if="task">
      <!-- Task Summary Header Card -->
      <div class="mb-5 rounded-2xl border border-slate-200 bg-white p-5 shadow-subtle">
        <div class="flex flex-col justify-between gap-4 lg:flex-row lg:items-center">
          <div>
            <div class="flex flex-wrap items-center gap-2.5">
              <h1 class="text-lg font-bold tracking-tight text-slate-900 sm:text-xl">{{ task.title }}</h1>
              <StatusPill :status="task.currentState" kind="workflow" show-code />
            </div>
            <div class="mt-2 flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-slate-500">
              <span>Task ID: <code class="tabular-nums-mono text-slate-700">{{ task.id }}</code></span>
              <span>客户: <strong class="text-slate-800">{{ task.customerName }}</strong> ({{ task.customerCode }})</span>
              <span>账期: <code class="tabular-nums-mono font-semibold text-slate-800">{{ task.billingPeriod }}</code></span>
              <span>执行轮次: <code class="tabular-nums-mono font-semibold text-slate-800">Cycle #{{ task.cycleNumber }}</code></span>
              <span>总耗时: <code class="tabular-nums-mono font-semibold text-slate-800">{{ formatDurationMs(task.totalDurationMs) }}</code></span>
            </div>
          </div>
          <div class="flex shrink-0 items-center gap-4 rounded-xl bg-slate-50 px-4 py-2.5 text-xs ring-1 ring-slate-200/70">
            <div>
              <p class="text-[10px] uppercase text-slate-400">步骤数</p>
              <p class="tabular-nums-mono font-bold text-slate-900">{{ task.steps.length }}</p>
            </div>
            <div class="h-6 w-px bg-slate-200" />
            <div>
              <p class="text-[10px] uppercase text-slate-400">工具调用</p>
              <p class="tabular-nums-mono font-bold text-slate-900">{{ task.toolCalls.length }}</p>
            </div>
            <div class="h-6 w-px bg-slate-200" />
            <div>
              <p class="text-[10px] uppercase text-slate-400">LLM 调用</p>
              <p class="tabular-nums-mono font-bold text-indigo-700">{{ task.llmCalls.length }}</p>
            </div>
          </div>
        </div>
      </div>

      <!-- Context-Aware Action Banners -->
      <!-- 1) HUMAN_APPROVAL Banner & Inline Approval Box -->
      <div
        v-if="task.currentState === 'HUMAN_APPROVAL' && pendingApproval"
        class="mb-5 rounded-2xl border-2 border-amber-300 bg-amber-50/70 p-5 shadow-card"
      >
        <div class="flex flex-wrap items-start justify-between gap-3">
          <div class="flex items-start gap-3">
            <div class="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-amber-500 text-slate-950">
              <ShieldAlert class="h-5 w-5" />
            </div>
            <div>
              <div class="flex flex-wrap items-center gap-2">
                <h2 class="text-sm font-bold text-amber-950">工作流已停靠在人工审批门禁 (HUMAN_APPROVAL)</h2>
                <span class="rounded bg-amber-200/80 px-2 py-0.5 text-[11px] font-semibold text-amber-950">
                  {{ APPROVAL_TYPE_LABELS[pendingApproval.type]?.zh || pendingApproval.type }}
                </span>
              </div>
              <p class="mt-1 text-xs text-amber-900">{{ pendingApproval.summary || pendingApproval.title }}</p>
            </div>
          </div>
          <button
            type="button"
            class="rounded-lg border border-amber-400 bg-white px-3 py-1.5 text-xs font-semibold text-amber-900 hover:bg-amber-100"
            @click="router.push(`/approvals?id=${pendingApproval.id}`)"
          >
            前往审批中心全屏查看 →
          </button>
        </div>

        <!-- Editable Notification Preview for SEND_CLIENT_NOTIFICATION -->
        <div
          v-if="pendingApproval.type === 'SEND_CLIENT_NOTIFICATION'"
          class="mt-4 rounded-xl border border-amber-200 bg-white p-4"
        >
          <div class="mb-2.5 flex flex-wrap items-center justify-between gap-2">
            <span class="inline-flex items-center gap-1.5 text-xs font-semibold text-slate-800">
              <Mail class="h-4 w-4 text-indigo-600" /> AI 起草的客户催交通知（审批前可修改）
            </span>
            <span class="rounded-full bg-indigo-50 px-2.5 py-0.5 text-[11px] font-semibold text-indigo-700 ring-1 ring-inset ring-indigo-600/20">
              Demo Adapter · 仅保存至系统，不会发送真实外部邮件
            </span>
          </div>
          <div class="space-y-2.5">
            <input
              v-model="editedSubject"
              type="text"
              placeholder="通知主题"
              class="w-full rounded-lg border border-slate-200 px-3 py-2 text-xs font-semibold text-slate-900"
            />
            <textarea
              v-model="editedContent"
              rows="4"
              class="w-full rounded-lg border border-slate-200 px-3 py-2 text-xs leading-relaxed text-slate-700"
            />
          </div>
        </div>

        <div class="mt-4 flex flex-col gap-3 sm:flex-row sm:items-center">
          <input
            v-model="approvalComment"
            type="text"
            placeholder="填写审批意见（批准或拒绝理由）..."
            class="flex-1 rounded-xl border border-amber-300 bg-white px-3.5 py-2 text-xs outline-none focus:border-amber-500"
          />
          <div class="flex shrink-0 items-center gap-2">
            <button
              type="button"
              :disabled="decidingApproval"
              class="inline-flex items-center gap-1.5 rounded-xl bg-emerald-600 px-4 py-2 text-xs font-semibold text-white shadow-sm transition hover:bg-emerald-700 disabled:opacity-60"
              @click="handleInlineApprove"
            >
              <CheckCircle2 class="h-4 w-4" />
              {{ decidingApproval ? '处理中...' : '确认批准并继续执行' }}
            </button>
            <button
              type="button"
              :disabled="decidingApproval"
              class="inline-flex items-center gap-1.5 rounded-xl border border-rose-300 bg-white px-4 py-2 text-xs font-semibold text-rose-700 transition hover:bg-rose-50 disabled:opacity-60"
              @click="handleInlineReject"
            >
              <XCircle class="h-4 w-4" />
              拒绝
            </button>
          </div>
        </div>
      </div>

      <!-- 2) WAITING_MANUAL_DOCUMENT_REVIEW Banner & Inline Confirmation -->
      <div
        v-if="task.currentState === 'WAITING_MANUAL_DOCUMENT_REVIEW'"
        class="mb-5 rounded-2xl border-2 border-amber-300 bg-amber-50/70 p-5 shadow-card"
      >
        <div class="flex flex-wrap items-center justify-between gap-3">
          <div class="flex items-start gap-3">
            <AlertTriangle class="mt-0.5 h-5 w-5 shrink-0 text-amber-600" />
            <div>
              <h2 class="text-sm font-bold text-amber-950">存在低置信度文件，需人工确认分类 (WAITING_MANUAL_DOCUMENT_REVIEW)</h2>
              <p class="mt-0.5 text-xs text-amber-900">请逐一确认下方文档的真实凭证类型与账期，全部确认后工作流将自动继续进入完整性核查。</p>
            </div>
          </div>
          <button
            type="button"
            :disabled="acting"
            class="rounded-xl bg-slate-900 px-4 py-2 text-xs font-semibold text-white hover:bg-indigo-600 disabled:opacity-60"
            @click="runLifecycle('resume')"
          >
            继续执行工作流 (Resume)
          </button>
        </div>

        <div v-if="manualReviewDocs.length > 0" class="mt-4 space-y-3">
          <div
            v-for="doc in manualReviewDocs"
            :key="doc.id"
            class="grid items-center gap-3 rounded-xl border border-amber-200 bg-white p-3.5 lg:grid-cols-12"
          >
            <div class="lg:col-span-4">
              <p class="truncate text-xs font-bold text-slate-900">{{ doc.originalFileName }}</p>
              <p class="mt-0.5 text-[11px] text-slate-500">
                当前识别：{{ doc.documentType }} · 置信度 {{ formatPercent(doc.confidence) }}
              </p>
              <p v-if="doc.extractedTextSnippet" class="mt-1 line-clamp-1 text-[11px] text-slate-400">
                {{ doc.extractedTextSnippet }}
              </p>
            </div>
            <div class="lg:col-span-4">
              <select
                v-if="manualEdits[doc.id]"
                v-model="manualEdits[doc.id].documentType"
                class="w-full rounded-lg border border-slate-200 px-2.5 py-2 text-xs"
              >
                <option v-for="dt in confirmableDocTypes" :key="dt" :value="dt">
                  {{ DOCUMENT_TYPE_LABELS[dt] }}
                </option>
              </select>
            </div>
            <div class="lg:col-span-2">
              <input
                v-if="manualEdits[doc.id]"
                v-model="manualEdits[doc.id].detectedPeriod"
                type="text"
                class="tabular-nums-mono w-full rounded-lg border border-slate-200 px-2.5 py-2 text-xs"
              />
            </div>
            <div class="lg:col-span-2 text-right">
              <button
                type="button"
                :disabled="confirmingDocId === doc.id"
                class="w-full rounded-lg bg-indigo-600 px-3 py-2 text-xs font-semibold text-white hover:bg-indigo-700 disabled:opacity-60"
                @click="confirmManualDoc(doc.id)"
              >
                {{ confirmingDocId === doc.id ? '确认中...' : '确认分类' }}
              </button>
            </div>
          </div>
        </div>
      </div>

      <!-- 3) WAIT_FOR_UPLOAD Banner -->
      <div
        v-if="task.currentState === 'WAIT_FOR_UPLOAD'"
        class="mb-5 flex flex-col justify-between gap-4 rounded-2xl border border-sky-200 bg-sky-50/70 p-5 sm:flex-row sm:items-center"
      >
        <div>
          <h2 class="text-sm font-bold text-sky-950">催交通知已发送（Demo 持久化），等待客户补交缺失资料 (WAIT_FOR_UPLOAD)</h2>
          <p class="mt-1 text-xs text-sky-900">
            您可以直接上传缺失的财务凭证并立即触发新一轮复核循环（Cycle #{{ task.cycleNumber + 1 }}），验证完整补交闭环！
          </p>
        </div>
        <button
          type="button"
          class="inline-flex shrink-0 items-center gap-1.5 rounded-xl bg-sky-600 px-4 py-2.5 text-xs font-semibold text-white shadow-sm hover:bg-sky-700"
          @click="uploadModalOpen = true"
        >
          <Upload class="h-4 w-4" />
          补交文件并触发复核
        </button>
      </div>

      <!-- 4) FAILED Banner -->
      <div
        v-if="task.currentState === 'FAILED'"
        class="mb-5 flex flex-col justify-between gap-4 rounded-2xl border border-rose-200 bg-rose-50 p-5 sm:flex-row sm:items-center"
      >
        <div>
          <h2 class="text-sm font-bold text-rose-900">步骤 {{ task.failedStep || '未知' }} 执行失败 (FAILED)</h2>
          <p class="mt-1 text-xs text-rose-800">{{ task.lastError || '重试次数已耗尽，可检查 Step Inspector 日志后点击重试。' }}</p>
        </div>
        <button
          type="button"
          :disabled="acting"
          class="inline-flex shrink-0 items-center gap-1.5 rounded-xl bg-rose-600 px-4 py-2.5 text-xs font-semibold text-white hover:bg-rose-700 disabled:opacity-60"
          @click="runLifecycle('retry')"
        >
          <RotateCcw class="h-4 w-4" /> 重试当前步骤
        </button>
      </div>

      <!-- HERO: Interactive Visual Workflow Graph -->
      <WorkflowGraph
        :current-state="task.currentState"
        :steps="task.steps"
        :selected-node="selectedNode"
        @select="(nodeId) => (selectedNode = nodeId)"
      />

      <!-- Inspector + Missing Report / Notifications Split -->
      <div class="mt-6 grid gap-6 lg:grid-cols-12">
        <!-- Step Inspector Panel -->
        <div class="rounded-2xl border border-slate-200 bg-white p-5 shadow-subtle lg:col-span-7">
          <div class="flex flex-wrap items-center justify-between gap-2 border-b border-slate-100 pb-3.5">
            <div>
              <h2 class="text-sm font-bold text-slate-900">Step Inspector · 节点执行检视器</h2>
              <p class="tabular-nums-mono mt-0.5 text-xs text-indigo-600">
                当前选中节点：{{ selectedNode || task.currentState }}
              </p>
            </div>
            <StatusPill
              v-if="activeInspectorStep"
              :status="activeInspectorStep.status"
              kind="step"
              show-code
            />
          </div>

          <div v-if="activeInspectorStep" class="mt-4 space-y-4">
            <div class="grid grid-cols-2 gap-3 rounded-xl bg-slate-50 p-3.5 text-xs sm:grid-cols-4">
              <div>
                <span class="text-[11px] text-slate-400">执行轮次 / 尝试</span>
                <p class="tabular-nums-mono mt-0.5 font-semibold text-slate-900">
                  Cycle #{{ activeInspectorStep.cycleNumber }} · Attempt #{{ activeInspectorStep.attempt }}
                </p>
              </div>
              <div>
                <span class="text-[11px] text-slate-400">执行耗时</span>
                <p class="tabular-nums-mono mt-0.5 font-semibold text-slate-900">
                  {{ formatDurationMs(activeInspectorStep.durationMs) }}
                </p>
              </div>
              <div>
                <span class="text-[11px] text-slate-400">开始时间</span>
                <p class="tabular-nums-mono mt-0.5 text-[11px] text-slate-700">
                  {{ formatDateTime(activeInspectorStep.startedAt) }}
                </p>
              </div>
              <div>
                <span class="text-[11px] text-slate-400">结束时间</span>
                <p class="tabular-nums-mono mt-0.5 text-[11px] text-slate-700">
                  {{ formatDateTime(activeInspectorStep.finishedAt) }}
                </p>
              </div>
            </div>

            <div
              v-if="activeInspectorStep.errorMessage"
              class="rounded-xl border border-rose-200 bg-rose-50 p-3 text-xs text-rose-800"
            >
              <strong>错误信息：</strong>{{ activeInspectorStep.errorMessage }}
            </div>

            <div class="grid gap-3 md:grid-cols-2">
              <JsonViewer title="Input Summary JSON" :data="activeInspectorStep.inputSummary" max-height="190px" />
              <JsonViewer title="Output Summary JSON" :data="activeInspectorStep.outputSummary" max-height="190px" />
            </div>

            <!-- Associated Tool Calls -->
            <div v-if="inspectorToolCalls.length > 0">
              <h3 class="mb-2 flex items-center gap-1.5 text-xs font-semibold text-slate-800">
                <Wrench class="h-3.5 w-3.5 text-indigo-600" /> 关联工具调用 ({{ inspectorToolCalls.length }})
              </h3>
              <div class="space-y-2">
                <div
                  v-for="tc in inspectorToolCalls"
                  :key="tc.id"
                  class="rounded-xl border border-slate-200 bg-slate-50/70 p-3 text-xs"
                >
                  <div class="flex items-center justify-between gap-2">
                    <span class="tabular-nums-mono font-bold text-slate-900">{{ tc.toolName }}</span>
                    <div class="flex items-center gap-2">
                      <span class="tabular-nums-mono text-[11px] text-slate-500">{{ formatDurationMs(tc.durationMs) }}</span>
                      <StatusPill :status="tc.status" kind="generic" size="xs" />
                    </div>
                  </div>
                  <p v-if="tc.idempotencyKey" class="tabular-nums-mono mt-1 text-[10px] text-slate-400">
                    idempotencyKey: {{ tc.idempotencyKey }}
                  </p>
                </div>
              </div>
            </div>

            <!-- Associated LLM Calls -->
            <div v-if="inspectorLlmCalls.length > 0">
              <h3 class="mb-2 flex items-center gap-1.5 text-xs font-semibold text-slate-800">
                <Cpu class="h-3.5 w-3.5 text-violet-600" /> 关联 LLM 推理指标 ({{ inspectorLlmCalls.length }})
              </h3>
              <div class="space-y-2">
                <div
                  v-for="lc in inspectorLlmCalls"
                  :key="lc.id"
                  class="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-violet-200/70 bg-violet-50/40 px-3.5 py-2.5 text-xs"
                >
                  <div>
                    <span class="font-semibold text-violet-950">{{ lc.operation }}</span>
                    <span class="tabular-nums-mono ml-2 text-[11px] text-violet-700">{{ lc.provider }} / {{ lc.modelName }}</span>
                  </div>
                  <div class="tabular-nums-mono flex items-center gap-3 text-[11px] text-slate-600">
                    <span>Tokens: <strong>{{ lc.totalTokens ?? 0 }}</strong></span>
                    <span>{{ formatDurationMs(lc.latencyMs) }}</span>
                    <span :class="lc.validStructuredOutput ? 'text-emerald-600 font-semibold' : 'text-rose-600 font-semibold'">
                      {{ lc.validStructuredOutput ? 'JSON Valid ✓' : 'Invalid ✗' }}
                    </span>
                  </div>
                </div>
              </div>
            </div>
          </div>

          <EmptyState
            v-else
            class="mt-4"
            :title="`节点 ${selectedNode || ''} 尚未产生步骤执行记录`"
            description="该状态可能为挂起态或尚未到达，点击上方绿色/蓝色已执行的节点可检视详细输入输出 JSON"
          />
        </div>

        <!-- Right Side: Missing Report & Notifications & Documents -->
        <div class="space-y-6 lg:col-span-5">
          <!-- Missing Report Card -->
          <div class="rounded-2xl border border-slate-200 bg-white p-5 shadow-subtle">
            <div class="flex items-center justify-between">
              <h3 class="text-sm font-semibold text-slate-900">完整性核查与缺件清单</h3>
              <span
                v-if="task.missingReport"
                class="tabular-nums-mono rounded-full px-2.5 py-0.5 text-[11px] font-semibold"
                :class="
                  task.missingReport.complete
                    ? 'bg-emerald-50 text-emerald-700 ring-1 ring-emerald-600/20'
                    : 'bg-amber-50 text-amber-800 ring-1 ring-amber-600/20'
                "
              >
                {{ task.missingReport.satisfiedTotal }} / {{ task.missingReport.requiredTotal }} 项齐备
              </span>
            </div>

            <div v-if="task.missingReport" class="mt-3.5 space-y-3">
              <div v-if="task.missingReport.missingItems.length > 0" class="space-y-2">
                <div
                  v-for="m in task.missingReport.missingItems"
                  :key="m.documentType"
                  class="flex items-start justify-between gap-2 rounded-xl border border-rose-200 bg-rose-50/50 px-3.5 py-2.5 text-xs"
                >
                  <div>
                    <p class="font-semibold text-rose-900">{{ DOCUMENT_TYPE_SHORT[m.documentType] || m.documentType }}</p>
                    <p class="mt-0.5 text-[11px] text-rose-700">{{ m.reason }}</p>
                  </div>
                  <span class="tabular-nums-mono shrink-0 font-semibold text-rose-700">
                    {{ m.validCount }}/{{ m.requiredCount }}
                  </span>
                </div>
              </div>
              <div
                v-else
                class="flex items-center gap-2 rounded-xl border border-emerald-200 bg-emerald-50/70 px-3.5 py-3 text-xs font-medium text-emerald-800"
              >
                <ShieldCheck class="h-4 w-4 text-emerald-600" />
                本月必需财务资料已全部齐备并通过校验！
              </div>

              <div v-if="task.missingReport.excludedDocuments.length > 0" class="pt-1">
                <p class="mb-1.5 text-[11px] font-semibold text-slate-500">已被排除的异常文件</p>
                <div
                  v-for="ex in task.missingReport.excludedDocuments"
                  :key="ex.documentId"
                  class="mb-1.5 flex items-center justify-between gap-2 rounded-lg border border-slate-200 bg-slate-50 px-3 py-2 text-[11px]"
                >
                  <div class="min-w-0">
                    <p class="truncate font-semibold text-slate-800">{{ ex.fileName }}</p>
                    <p class="truncate text-slate-500">{{ ex.reason }}</p>
                  </div>
                  <StatusPill :status="ex.status" kind="document" size="xs" />
                </div>
              </div>
            </div>
            <p v-else class="mt-3 text-xs text-slate-400">尚未执行到完整性核查步骤。</p>
          </div>

          <!-- Persisted Notifications Card -->
          <div class="rounded-2xl border border-slate-200 bg-white p-5 shadow-subtle">
            <div class="flex items-center justify-between">
              <h3 class="text-sm font-semibold text-slate-900">任务关联通知记录 ({{ task.notifications.length }})</h3>
              <span class="text-[10px] font-semibold text-indigo-600">Demo Persisted Adapter</span>
            </div>
            <div v-if="task.notifications.length > 0" class="mt-3 space-y-2.5">
              <div
                v-for="n in task.notifications"
                :key="n.id"
                class="rounded-xl border border-slate-200 bg-slate-50/60 p-3 text-xs"
              >
                <div class="flex items-center justify-between gap-2">
                  <span class="font-semibold text-slate-900 truncate">{{ n.subject }}</span>
                  <StatusPill :status="n.status" kind="generic" size="xs" />
                </div>
                <p class="mt-1 text-[11px] text-slate-500">
                  收件人：{{ n.recipientName }} ({{ n.recipientContact }}) · {{ n.channel }}
                </p>
                <p class="mt-1.5 line-clamp-2 text-[11px] leading-relaxed text-slate-600">{{ n.content }}</p>
              </div>
            </div>
            <p v-else class="mt-3 text-xs text-slate-400">暂无通知记录。</p>
          </div>
        </div>
      </div>

      <!-- Full Step Execution History Table (supports multiple cycles/rechecks) -->
      <div class="mt-6 overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-subtle">
        <div class="flex items-center justify-between border-b border-slate-100 px-5 py-4">
          <div class="flex items-center gap-2">
            <Clock class="h-4 w-4 text-indigo-600" />
            <h3 class="text-sm font-semibold text-slate-900">完整步骤执行流水 (含多轮复核与重试记录)</h3>
          </div>
          <span class="tabular-nums-mono text-xs text-slate-500">共 {{ task.steps.length }} 条步骤快照</span>
        </div>
        <div class="overflow-x-auto">
          <table class="min-w-full divide-y divide-slate-100 text-left text-xs">
            <thead class="bg-slate-50/70 text-[11px] font-semibold uppercase tracking-wider text-slate-500">
              <tr>
                <th class="px-5 py-3">轮次 / 尝试</th>
                <th class="px-4 py-3">步骤节点</th>
                <th class="px-4 py-3">状态</th>
                <th class="px-4 py-3">耗时</th>
                <th class="px-4 py-3">幂等键 (Idempotency Key)</th>
                <th class="px-4 py-3">开始时间</th>
                <th class="px-5 py-3">输出 / 错误摘要</th>
              </tr>
            </thead>
            <tbody class="divide-y divide-slate-100 bg-white">
              <tr
                v-for="s in task.steps"
                :key="s.id"
                class="cursor-pointer transition hover:bg-indigo-50/40"
                :class="selectedNode === s.stepName ? 'bg-indigo-50/30' : ''"
                @click="selectedNode = s.stepName"
              >
                <td class="tabular-nums-mono px-5 py-3 font-medium text-slate-700">
                  C{{ s.cycleNumber }} · #{{ s.attempt }}
                </td>
                <td class="tabular-nums-mono px-4 py-3 font-semibold text-slate-900">{{ s.stepName }}</td>
                <td class="px-4 py-3">
                  <StatusPill :status="s.status" kind="step" size="xs" />
                </td>
                <td class="tabular-nums-mono px-4 py-3 text-slate-700">{{ formatDurationMs(s.durationMs) }}</td>
                <td class="tabular-nums-mono px-4 py-3 text-[11px] text-slate-500">{{ s.idempotencyKey || '—' }}</td>
                <td class="tabular-nums-mono px-4 py-3 text-[11px] text-slate-500">{{ formatDateTime(s.startedAt) }}</td>
                <td class="max-w-xs truncate px-5 py-3 text-[11px]" :class="s.errorMessage ? 'font-medium text-rose-600' : 'text-slate-500'">
                  {{ s.errorMessage || s.outputSummary || '—' }}
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>

      <!-- Supplemental Upload + Recheck Modal -->
      <ModalDialog
        :open="uploadModalOpen"
        title="补交客户缺失资料并触发复核"
        :subtitle="`${task.customerName} · 账期 ${task.billingPeriod} · 上传后将自动触发 RECHECK 复核流程`"
        @close="uploadModalOpen = false"
      >
        <div class="space-y-4">
          <div class="rounded-xl border border-sky-200 bg-sky-50/60 p-3.5 text-xs text-sky-900">
            上传缺失文件（如银行流水 PDF、工资表 XLSX/CSV 或发票明细）后，后端将自动解析并把任务推进至
            <code class="tabular-nums-mono font-semibold">RECHECK → INSPECT_DOCUMENTS → VALIDATE_COMPLETENESS</code>。
          </div>
          <div class="flex flex-col items-center justify-center rounded-xl border-2 border-dashed border-slate-300 bg-slate-50 p-6 text-center">
            <Upload class="h-7 w-7 text-sky-600" />
            <p class="mt-2 text-xs font-semibold text-slate-800">
              {{ supplementalFile ? supplementalFile.name : '请选择需要补交的财务文件' }}
            </p>
            <label class="mt-3 inline-flex cursor-pointer items-center gap-1.5 rounded-lg bg-white px-3.5 py-2 text-xs font-semibold text-slate-700 ring-1 ring-slate-200 hover:bg-slate-50">
              选择文件
              <input type="file" class="hidden" accept=".pdf,.docx,.xlsx,.csv,.png,.jpg,.jpeg,.webp" @change="onSupplementalFileChange" />
            </label>
          </div>
        </div>
        <template #footer>
          <button type="button" class="rounded-xl border border-slate-200 px-4 py-2 text-xs font-semibold text-slate-600" @click="uploadModalOpen = false">
            取消
          </button>
          <button
            type="button"
            :disabled="uploadingAndRechecking || !supplementalFile"
            class="rounded-xl bg-sky-600 px-4 py-2 text-xs font-semibold text-white hover:bg-sky-700 disabled:opacity-60"
            @click="submitSupplementalUpload"
          >
            {{ uploadingAndRechecking ? '上传并复核中...' : '上传并立即复核' }}
          </button>
        </template>
      </ModalDialog>

      <!-- Task Status Override Approval Request Modal -->
      <ModalDialog
        :open="overrideModalOpen"
        title="申请人工修改任务状态 (TASK_STATUS_OVERRIDE)"
        subtitle="该操作受强制 HITL 审批保护，提交后须在人工审批中心批准方可生效"
        @close="overrideModalOpen = false"
      >
        <div class="space-y-4">
          <div>
            <label class="mb-1 block text-xs font-semibold text-slate-700">目标状态</label>
            <select v-model="overrideForm.targetState" class="w-full rounded-xl border border-slate-200 px-3 py-2 text-xs">
              <option value="CANCELLED">CANCELLED（取消任务）</option>
              <option value="WAIT_FOR_UPLOAD">WAIT_FOR_UPLOAD（等待补交）</option>
              <option value="COMPLETED">COMPLETED（人工强制结案）</option>
            </select>
          </div>
          <div>
            <label class="mb-1 block text-xs font-semibold text-slate-700">变更理由 *</label>
            <textarea
              v-model="overrideForm.reason"
              rows="3"
              placeholder="请详细说明需要人工覆盖工作流状态的业务原因..."
              class="w-full rounded-xl border border-slate-200 px-3 py-2 text-xs"
            />
          </div>
        </div>
        <template #footer>
          <button type="button" class="rounded-xl border border-slate-200 px-4 py-2 text-xs font-semibold text-slate-600" @click="overrideModalOpen = false">
            取消
          </button>
          <button
            type="button"
            :disabled="submittingOverride"
            class="rounded-xl bg-amber-500 px-4 py-2 text-xs font-semibold text-slate-950 hover:bg-amber-400 disabled:opacity-60"
            @click="submitStatusOverride"
          >
            {{ submittingOverride ? '提交中...' : '提交审批申请' }}
          </button>
        </template>
      </ModalDialog>
    </template>
  </AppShell>
</template>
