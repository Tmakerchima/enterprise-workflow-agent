<script setup lang="ts">
import { computed } from 'vue'
import {
  Play,
  Building2,
  ClipboardList,
  FileSearch,
  Sparkles,
  ShieldCheck,
  ListChecks,
  MailCheck,
  UserCheck,
  Send,
  UploadCloud,
  RefreshCw,
  CheckCircle2,
  AlertTriangle,
  XCircle,
  Ban,
  ArrowRight,
  CornerDownRight
} from 'lucide-vue-next'
import { formatDurationMs } from '@/utils/format'

export interface WorkflowGraphStepSummary {
  stepName: string
  status: string
  attempt?: number
  attemptNumber?: number
  cycleNumber?: number
  durationMs?: number | null
  errorMessage?: string | null
  startedAt?: string | null
  finishedAt?: string | null
}

const props = defineProps<{
  currentState: string
  steps: WorkflowGraphStepSummary[]
  selectedNode?: string | null
}>()

const emit = defineEmits<{
  (e: 'select', stateName: string): void
}>()

interface NodeDef {
  id: string
  zh: string
  short: string
  category: 'system' | 'ai' | 'hitl' | 'terminal' | 'exception'
  icon: unknown
}

const ROW_1_NODES: NodeDef[] = [
  { id: 'START', zh: '启动任务', short: 'START', category: 'system', icon: Play },
  { id: 'LOAD_CUSTOMER', zh: '加载客户', short: 'LOAD_CUSTOMER', category: 'system', icon: Building2 },
  { id: 'LOAD_REQUIREMENTS', zh: '加载清单', short: 'LOAD_REQUIREMENTS', category: 'system', icon: ClipboardList },
  { id: 'INSPECT_DOCUMENTS', zh: '文件巡检', short: 'INSPECT_DOCUMENTS', category: 'system', icon: FileSearch },
  { id: 'CLASSIFY_DOCUMENTS', zh: 'AI 智能分类', short: 'CLASSIFY_DOCUMENTS', category: 'ai', icon: Sparkles },
  { id: 'VALIDATE_COMPLETENESS', zh: '完整性核查', short: 'VALIDATE_COMPLETENESS', category: 'system', icon: ShieldCheck }
]

const ROW_2_NODES: NodeDef[] = [
  { id: 'GENERATE_MISSING_LIST', zh: '生成缺件清单', short: 'GENERATE_MISSING_LIST', category: 'system', icon: ListChecks },
  { id: 'GENERATE_NOTIFICATION', zh: 'AI 起草催交', short: 'GENERATE_NOTIFICATION', category: 'ai', icon: MailCheck },
  { id: 'HUMAN_APPROVAL', zh: '人工审批门禁', short: 'HUMAN_APPROVAL', category: 'hitl', icon: UserCheck },
  { id: 'SEND_NOTIFICATION', zh: '发送催交通知', short: 'SEND_NOTIFICATION', category: 'system', icon: Send },
  { id: 'WAIT_FOR_UPLOAD', zh: '等待客户补交', short: 'WAIT_FOR_UPLOAD', category: 'hitl', icon: UploadCloud },
  { id: 'RECHECK', zh: '复核补交资料', short: 'RECHECK', category: 'system', icon: RefreshCw },
  { id: 'COMPLETED', zh: '归档结案', short: 'COMPLETED', category: 'terminal', icon: CheckCircle2 }
]

const EXCEPTION_NODES: NodeDef[] = [
  {
    id: 'WAITING_MANUAL_DOCUMENT_REVIEW',
    zh: '低置信度人工复核',
    short: 'WAITING_MANUAL_DOCUMENT_REVIEW',
    category: 'exception',
    icon: AlertTriangle
  },
  {
    id: 'APPROVAL_REJECTED',
    zh: '人工审批拒绝',
    short: 'APPROVAL_REJECTED',
    category: 'exception',
    icon: Ban
  },
  {
    id: 'FAILED',
    zh: '步骤异常失败',
    short: 'FAILED',
    category: 'exception',
    icon: XCircle
  }
]

const latestStepByName = computed(() => {
  const map = new Map<string, WorkflowGraphStepSummary>()
  for (const s of props.steps) {
    const key = (s.stepName || '').toUpperCase()
    const existing = map.get(key)
    if (!existing) {
      map.set(key, s)
    } else {
      const existingTime = existing.startedAt ? new Date(existing.startedAt).getTime() : 0
      const curTime = s.startedAt ? new Date(s.startedAt).getTime() : 0
      if (curTime >= existingTime) {
        map.set(key, s)
      }
    }
  }
  return map
})

export type NodeVisualState = 'succeeded' | 'running' | 'waiting_human' | 'failed' | 'pending'

function resolveNodeState(nodeId: string): NodeVisualState {
  const cur = (props.currentState || '').toUpperCase()
  const step = latestStepByName.value.get(nodeId)

  if (cur === nodeId) {
    if (nodeId === 'COMPLETED') return 'succeeded'
    if (nodeId === 'FAILED' || nodeId === 'APPROVAL_REJECTED') return 'failed'
    if (
      nodeId === 'HUMAN_APPROVAL' ||
      nodeId === 'WAITING_MANUAL_DOCUMENT_REVIEW' ||
      nodeId === 'WAIT_FOR_UPLOAD'
    ) {
      return 'waiting_human'
    }
    return 'running'
  }

  if (step) {
    const st = (step.status || '').toUpperCase()
    if (['SUCCEEDED', 'SUCCESS', 'COMPLETED'].includes(st)) return 'succeeded'
    if (st === 'RUNNING') return 'running'
    if (['WAITING_HUMAN', 'WAITING', 'PAUSED'].includes(st)) {
      // Historical pause node: the task has already progressed past this state
      if (
        cur === 'COMPLETED' ||
        cur !== nodeId
      ) {
        return 'succeeded'
      }
      return 'waiting_human'
    }
    if (['FAILED', 'ERROR', 'REJECTED'].includes(st)) return 'failed'
  }

  if (nodeId === 'START' && props.steps.length > 0) return 'succeeded'
  if (cur === 'COMPLETED' && nodeId === 'COMPLETED') return 'succeeded'

  return 'pending'
}

function getCardClasses(nodeId: string) {
  const state = resolveNodeState(nodeId)
  const isSelected = props.selectedNode === nodeId
  const isCurrent = (props.currentState || '').toUpperCase() === nodeId

  const base =
    'group relative flex min-w-0 flex-col justify-between overflow-hidden rounded-xl border p-2.5 text-left transition-all duration-150 cursor-pointer select-none'

  const stateMap: Record<NodeVisualState, string> = {
    succeeded: 'border-emerald-200 bg-emerald-50/50 hover:border-emerald-300 hover:bg-emerald-50/80',
    running: 'border-indigo-300 bg-indigo-50/70 shadow-sm ring-2 ring-indigo-500/20',
    waiting_human: 'border-amber-300 bg-amber-50/80 shadow-sm ring-2 ring-amber-500/25',
    failed: 'border-rose-300 bg-rose-50/80 shadow-sm ring-2 ring-rose-500/20',
    pending: 'border-slate-200 bg-white hover:border-slate-300 hover:bg-slate-50/60'
  }

  const selectedRing = isSelected ? 'ring-2 ring-slate-900 border-slate-900 shadow-card' : ''
  const currentAccent = isCurrent && !isSelected ? 'scale-[1.01]' : ''

  return [base, stateMap[state], selectedRing, currentAccent].join(' ')
}

function getStatusDot(state: NodeVisualState) {
  switch (state) {
    case 'succeeded':
      return 'bg-emerald-500'
    case 'running':
      return 'bg-indigo-500 animate-pulse'
    case 'waiting_human':
      return 'bg-amber-500 animate-pulse'
    case 'failed':
      return 'bg-rose-500'
    default:
      return 'bg-slate-300'
  }
}

function getStatusLabel(state: NodeVisualState) {
  switch (state) {
    case 'succeeded':
      return 'SUCCEEDED'
    case 'running':
      return 'RUNNING'
    case 'waiting_human':
      return 'WAITING'
    case 'failed':
      return 'FAILED'
    default:
      return 'PENDING'
  }
}

function getIconClasses(state: NodeVisualState) {
  switch (state) {
    case 'succeeded':
      return 'bg-emerald-100 text-emerald-700'
    case 'running':
      return 'bg-indigo-100 text-indigo-700'
    case 'waiting_human':
      return 'bg-amber-100 text-amber-800'
    case 'failed':
      return 'bg-rose-100 text-rose-700'
    default:
      return 'bg-slate-100 text-slate-500'
  }
}

function getStepInfo(nodeId: string) {
  return latestStepByName.value.get(nodeId)
}
</script>

<template>
  <div class="rounded-2xl border border-slate-200 bg-white shadow-card overflow-hidden">
    <!-- Canvas Header -->
    <div class="flex flex-wrap items-center justify-between gap-3 border-b border-slate-100 bg-slate-50/70 px-5 py-3">
      <div class="flex items-center gap-2.5">
        <span class="inline-flex h-2 w-2 rounded-full bg-indigo-500" />
        <h2 class="text-sm font-semibold text-slate-900">确定性状态机执行拓扑图 (Workflow State Graph)</h2>
        <span class="hidden rounded-md bg-slate-200/70 px-2 py-0.5 text-[11px] font-medium text-slate-600 sm:inline-block">
          点击任意节点查看 Step Inspector 详情
        </span>
      </div>
      <!-- Legend -->
      <div class="flex flex-wrap items-center gap-3 text-[11px] font-medium text-slate-600">
        <span class="inline-flex items-center gap-1.5">
          <span class="h-2 w-2 rounded-full bg-emerald-500" /> 已完成
        </span>
        <span class="inline-flex items-center gap-1.5">
          <span class="h-2 w-2 rounded-full bg-indigo-500" /> 执行中
        </span>
        <span class="inline-flex items-center gap-1.5">
          <span class="h-2 w-2 rounded-full bg-amber-500" /> 人工门禁 / 等待
        </span>
        <span class="inline-flex items-center gap-1.5">
          <span class="h-2 w-2 rounded-full bg-rose-500" /> 失败 / 拒绝
        </span>
        <span class="inline-flex items-center gap-1.5">
          <span class="h-2 w-2 rounded-full bg-slate-300" /> 待执行
        </span>
      </div>
    </div>

    <!-- Graph Canvas with subtle dot grid -->
    <div
      class="relative overflow-x-auto p-4"
      style="background-image: radial-gradient(#cbd5e1 1px, transparent 1px); background-size: 20px 20px;"
    >
      <div class="min-w-[820px] space-y-5">
        <!-- Row 1: Intake & AI Inspection -->
        <div>
          <div class="mb-2 flex items-center gap-2">
            <span class="rounded bg-slate-800 px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-white">
              Stage 1 · 资料加载与 AI 分类核查
            </span>
          </div>
          <div class="flex items-center gap-1.5">
            <template v-for="(node, idx) in ROW_1_NODES" :key="node.id">
              <button
                type="button"
                :data-node-id="node.id"
                :data-node-state="resolveNodeState(node.id)"
                :class="getCardClasses(node.id)"
                class="flex-1"
                @click="emit('select', node.id)"
              >
                <div class="flex items-start justify-between gap-1.5">
                  <div
                    class="flex h-6 w-6 shrink-0 items-center justify-center rounded-lg"
                    :class="getIconClasses(resolveNodeState(node.id))"
                  >
                    <component :is="node.icon" class="h-3.5 w-3.5" />
                  </div>
                  <div class="flex items-center gap-1">
                    <span
                      v-if="node.category === 'ai'"
                      class="rounded bg-violet-100 px-1 py-0.5 text-[9px] font-semibold text-violet-700"
                    >
                      AI
                    </span>
                    <span
                      class="h-2 w-2 rounded-full"
                      :class="getStatusDot(resolveNodeState(node.id))"
                    />
                  </div>
                </div>
                <div class="mt-2 min-w-0">
                  <p class="truncate text-xs font-semibold text-slate-900 leading-tight">{{ node.zh }}</p>
                  <p class="tabular-nums-mono mt-0.5 truncate text-[10px] text-slate-500">{{ node.short }}</p>
                </div>
                <div class="mt-2 flex items-center justify-between border-t border-slate-200/70 pt-1.5 text-[10px]">
                  <span class="tabular-nums-mono truncate font-medium text-slate-500">
                    {{ getStepInfo(node.id)?.durationMs != null ? formatDurationMs(getStepInfo(node.id)?.durationMs) : getStatusLabel(resolveNodeState(node.id)) }}
                  </span>
                  <span
                    v-if="((getStepInfo(node.id)?.attempt ?? getStepInfo(node.id)?.attemptNumber) || 0) > 1"
                    class="tabular-nums-mono shrink-0 rounded bg-slate-200/80 px-1 text-[9px] font-semibold text-slate-700"
                  >
                    #{{ getStepInfo(node.id)?.attempt ?? getStepInfo(node.id)?.attemptNumber }}
                  </span>
                </div>
              </button>
              <ArrowRight
                v-if="idx < ROW_1_NODES.length - 1"
                class="h-3.5 w-3.5 shrink-0 text-slate-400"
              />
            </template>
          </div>
        </div>

        <!-- Connector Indicator between Stage 1 and Stage 2 -->
        <div class="flex flex-wrap items-center justify-between gap-2 px-2 text-[11px] text-slate-500">
          <div class="flex items-center gap-2 rounded-full border border-slate-200 bg-white/95 px-3 py-1 shadow-subtle">
            <CornerDownRight class="h-3.5 w-3.5 text-indigo-500" />
            <span>缺件分支：<code class="tabular-nums-mono text-indigo-700">VALIDATE_COMPLETENESS → GENERATE_MISSING_LIST → HUMAN_APPROVAL</code></span>
          </div>
          <div class="flex items-center gap-2 rounded-full border border-emerald-200 bg-emerald-50/90 px-3 py-1 text-emerald-800">
            <ShieldCheck class="h-3.5 w-3.5 text-emerald-600" />
            <span>资料齐备直通：<code class="tabular-nums-mono">VALIDATE_COMPLETENESS → HUMAN_APPROVAL (FINAL_COMPLETION) → COMPLETED</code></span>
          </div>
        </div>

        <!-- Row 2: Missing List, HITL Gate, Notification, Upload Recheck & Completion -->
        <div>
          <div class="mb-2 flex items-center gap-2">
            <span class="rounded bg-indigo-700 px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-white">
              Stage 2 · 人工审批门禁、客户催交与补交复核闭环
            </span>
          </div>
          <div class="flex items-center gap-1.5">
            <template v-for="(node, idx) in ROW_2_NODES" :key="node.id">
              <button
                type="button"
                :data-node-id="node.id"
                :data-node-state="resolveNodeState(node.id)"
                :class="getCardClasses(node.id)"
                class="flex-1"
                @click="emit('select', node.id)"
              >
                <div class="flex items-start justify-between gap-1.5">
                  <div
                    class="flex h-6 w-6 shrink-0 items-center justify-center rounded-lg"
                    :class="getIconClasses(resolveNodeState(node.id))"
                  >
                    <component :is="node.icon" class="h-3.5 w-3.5" />
                  </div>
                  <div class="flex items-center gap-1">
                    <span
                      v-if="node.category === 'hitl'"
                      class="rounded bg-amber-100 px-1 py-0.5 text-[9px] font-semibold text-amber-800"
                    >
                      HITL
                    </span>
                    <span
                      v-else-if="node.category === 'ai'"
                      class="rounded bg-violet-100 px-1 py-0.5 text-[9px] font-semibold text-violet-700"
                    >
                      AI
                    </span>
                    <span
                      class="h-2 w-2 rounded-full"
                      :class="getStatusDot(resolveNodeState(node.id))"
                    />
                  </div>
                </div>
                <div class="mt-2 min-w-0">
                  <p class="truncate text-xs font-semibold text-slate-900 leading-tight">{{ node.zh }}</p>
                  <p class="tabular-nums-mono mt-0.5 truncate text-[10px] text-slate-500">{{ node.short }}</p>
                </div>
                <div class="mt-2 flex items-center justify-between border-t border-slate-200/70 pt-1.5 text-[10px]">
                  <span class="tabular-nums-mono truncate font-medium text-slate-500">
                    {{ getStepInfo(node.id)?.durationMs != null ? formatDurationMs(getStepInfo(node.id)?.durationMs) : getStatusLabel(resolveNodeState(node.id)) }}
                  </span>
                  <span
                    v-if="((getStepInfo(node.id)?.attempt ?? getStepInfo(node.id)?.attemptNumber) || 0) > 1"
                    class="tabular-nums-mono shrink-0 rounded bg-slate-200/80 px-1 text-[9px] font-semibold text-slate-700"
                  >
                    #{{ getStepInfo(node.id)?.attempt ?? getStepInfo(node.id)?.attemptNumber }}
                  </span>
                </div>
              </button>
              <ArrowRight
                v-if="idx < ROW_2_NODES.length - 1"
                class="h-3.5 w-3.5 shrink-0 text-slate-400"
              />
            </template>
          </div>
        </div>

        <!-- Exception / Side-Branch Rail -->
        <div class="rounded-xl border border-dashed border-slate-300 bg-white/85 p-3.5">
          <div class="mb-2.5 flex items-center justify-between">
            <span class="text-[11px] font-semibold uppercase tracking-wider text-slate-500">
              异常与分支挂起节点 (Exception &amp; Human Review Branches)
            </span>
            <span class="text-[11px] text-slate-400">
              分类低置信度 / 审批拒绝 / 可重试错误将安全挂起并持久化状态
            </span>
          </div>
          <div class="grid grid-cols-3 gap-3">
            <button
              v-for="node in EXCEPTION_NODES"
              :key="node.id"
              type="button"
              :data-node-id="node.id"
              :data-node-state="resolveNodeState(node.id)"
              :class="getCardClasses(node.id)"
              @click="emit('select', node.id)"
            >
              <div class="flex items-center justify-between gap-2">
                <div class="flex items-center gap-2">
                  <div
                    class="flex h-6 w-6 shrink-0 items-center justify-center rounded-md"
                    :class="getIconClasses(resolveNodeState(node.id))"
                  >
                    <component :is="node.icon" class="h-3.5 w-3.5" />
                  </div>
                  <span class="text-xs font-semibold text-slate-900">{{ node.zh }}</span>
                </div>
                <span class="h-2 w-2 rounded-full" :class="getStatusDot(resolveNodeState(node.id))" />
              </div>
              <p class="tabular-nums-mono mt-1.5 truncate text-[10px] text-slate-500">{{ node.short }}</p>
            </button>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>
