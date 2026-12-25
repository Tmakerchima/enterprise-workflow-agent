<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  Activity,
  Wrench,
  Cpu,
  Shield,
  FlaskConical,
  Play,
  RefreshCw,
  CheckCircle2,
  XCircle,
  ShieldCheck,
  CopyCheck,
  RotateCcw
} from 'lucide-vue-next'
import AppShell from '@/components/AppShell.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusPill from '@/components/StatusPill.vue'
import JsonViewer from '@/components/JsonViewer.vue'
import EmptyState from '@/components/EmptyState.vue'
import { evaluationApi, logsApi } from '@/api/endpoints'
import { useToastStore } from '@/stores/toast'
import type {
  AuditLogDto,
  EvaluationRunReportDto,
  EvaluationScenarioDto,
  LlmCallLogDto,
  ToolCallLogDto,
  WorkflowStepExecutionDto
} from '@/types/api'
import { formatDateTime, formatDurationMs, formatPercent, shortId } from '@/utils/format'

const router = useRouter()
const toast = useToastStore()

type LogTab = 'steps' | 'tools' | 'llm' | 'audit' | 'eval'
const activeTab = ref<LogTab>('steps')

const stepLogs = ref<WorkflowStepExecutionDto[]>([])
const toolLogs = ref<ToolCallLogDto[]>([])
const llmLogs = ref<LlmCallLogDto[]>([])
const auditLogs = ref<AuditLogDto[]>([])
const scenarios = ref<EvaluationScenarioDto[]>([])
const evalReport = ref<EvaluationRunReportDto | null>(null)

const loading = ref(false)
const runningEval = ref(false)
const expandedToolId = ref<string | null>(null)

const llmStats = computed(() => {
  const total = llmLogs.value.length
  const tokens = llmLogs.value.reduce((acc, x) => acc + (x.totalTokens || 0), 0)
  const avgLatency =
    total > 0
      ? Math.round(llmLogs.value.reduce((acc, x) => acc + (x.latencyMs || 0), 0) / total)
      : 0
  const validCount = llmLogs.value.filter((x) => x.validStructuredOutput).length
  const validRate = total > 0 ? validCount / total : 1
  return { total, tokens, avgLatency, validRate }
})

async function loadTab(tab: LogTab) {
  activeTab.value = tab
  loading.value = true
  try {
    if (tab === 'steps') {
      const res = await logsApi.steps({ page: 0, size: 50 })
      stepLogs.value = res.items
    } else if (tab === 'tools') {
      const res = await logsApi.tools({ page: 0, size: 50 })
      toolLogs.value = res.items
    } else if (tab === 'llm') {
      const res = await logsApi.llm({ page: 0, size: 50 })
      llmLogs.value = res.items
    } else if (tab === 'audit') {
      const res = await logsApi.audit({ page: 0, size: 50 })
      auditLogs.value = res.items
    } else if (tab === 'eval') {
      scenarios.value = await evaluationApi.scenarios()
    }
  } catch (err) {
    toast.error('加载观测数据失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    loading.value = false
  }
}

async function runEvaluationSuite(scenarioIds?: string[]) {
  runningEval.value = true
  try {
    const report = await evaluationApi.run(scenarioIds)
    evalReport.value = report
    if (report.failedScenarios === 0) {
      toast.success(
        'Agent 评估套件全部通过',
        `${report.passedScenarios}/${report.totalScenarios} 场景通过，总耗时 ${formatDurationMs(report.totalDurationMs)}`
      )
    } else {
      toast.warning(
        'Agent 评估发现失败项',
        `通过 ${report.passedScenarios}/${report.totalScenarios}，失败 ${report.failedScenarios} 项`
      )
    }
  } catch (err) {
    toast.error('执行评估套件失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    runningEval.value = false
  }
}

const tabs: { id: LogTab; label: string; icon: unknown }[] = [
  { id: 'steps', label: '工作流步骤日志', icon: Activity },
  { id: 'tools', label: '工具调用日志 (Tools)', icon: Wrench },
  { id: 'llm', label: 'LLM 推理观测', icon: Cpu },
  { id: 'audit', label: '安全审计日志', icon: Shield },
  { id: 'eval', label: 'Agent 评估套件 (8 场景)', icon: FlaskConical }
]

onMounted(() => loadTab('steps'))
</script>

<template>
  <AppShell>
    <PageHeader
      title="执行日志与 Agent 可靠性观测"
      subtitle="全链路追踪步骤快照、10 项业务工具调用、LLM Token/结构化输出合规率、安全审计与 8 场景自动化评估"
      badge="Observability"
    >
      <template #actions>
        <button
          type="button"
          class="inline-flex items-center gap-1.5 rounded-xl border border-slate-200 bg-white px-3.5 py-2 text-xs font-semibold text-slate-700 hover:bg-slate-50"
          @click="loadTab(activeTab)"
        >
          <RefreshCw class="h-3.5 w-3.5" :class="{ 'animate-spin': loading }" />
          刷新当前视图
        </button>
      </template>
    </PageHeader>

    <!-- Tab Bar -->
    <div class="mb-5 flex flex-wrap items-center gap-1.5 rounded-2xl border border-slate-200 bg-white p-2 shadow-subtle">
      <button
        v-for="t in tabs"
        :key="t.id"
        type="button"
        class="inline-flex items-center gap-2 rounded-xl px-3.5 py-2 text-xs font-semibold transition"
        :class="
          activeTab === t.id
            ? 'bg-slate-900 text-white shadow-sm'
            : 'text-slate-600 hover:bg-slate-100 hover:text-slate-900'
        "
        @click="loadTab(t.id)"
      >
        <component :is="t.icon" class="h-3.5 w-3.5" />
        {{ t.label }}
      </button>
    </div>

    <!-- Tab 1: Step Logs -->
    <div v-if="activeTab === 'steps'" class="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-subtle">
      <div v-if="loading" class="p-10 text-center text-xs text-slate-500">正在加载步骤日志...</div>
      <div v-else-if="stepLogs.length > 0" class="overflow-x-auto">
        <table class="min-w-full divide-y divide-slate-100 text-left text-xs">
          <thead class="bg-slate-50/70 text-[11px] font-semibold uppercase text-slate-500">
            <tr>
              <th class="px-5 py-3">任务</th>
              <th class="px-4 py-3">步骤节点</th>
              <th class="px-4 py-3">轮次 / 尝试</th>
              <th class="px-4 py-3">状态</th>
              <th class="px-4 py-3">耗时</th>
              <th class="px-4 py-3">幂等键</th>
              <th class="px-5 py-3">时间</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-slate-100">
            <tr
              v-for="s in stepLogs"
              :key="s.id"
              class="cursor-pointer hover:bg-slate-50"
              @click="router.push(`/tasks/${s.taskId}`)"
            >
              <td class="px-5 py-3">
                <p class="font-semibold text-slate-900">{{ s.taskTitle || shortId(s.taskId, 10) }}</p>
                <p class="tabular-nums-mono text-[10px] text-slate-400">{{ shortId(s.taskId, 12) }}</p>
              </td>
              <td class="tabular-nums-mono px-4 py-3 font-semibold text-indigo-700">{{ s.stepName }}</td>
              <td class="tabular-nums-mono px-4 py-3 text-slate-600">C{{ s.cycleNumber }} · #{{ s.attempt }}</td>
              <td class="px-4 py-3"><StatusPill :status="s.status" kind="step" size="xs" /></td>
              <td class="tabular-nums-mono px-4 py-3 text-slate-700">{{ formatDurationMs(s.durationMs) }}</td>
              <td class="tabular-nums-mono max-w-[200px] truncate px-4 py-3 text-[11px] text-slate-500">{{ s.idempotencyKey || '—' }}</td>
              <td class="tabular-nums-mono px-5 py-3 text-[11px] text-slate-500">{{ formatDateTime(s.startedAt) }}</td>
            </tr>
          </tbody>
        </table>
      </div>
      <div v-else class="p-8"><EmptyState title="暂无步骤执行日志" /></div>
    </div>

    <!-- Tab 2: Tool Calling Logs -->
    <div v-if="activeTab === 'tools'" class="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-subtle">
      <div v-if="loading" class="p-10 text-center text-xs text-slate-500">正在加载工具调用日志...</div>
      <div v-else-if="toolLogs.length > 0" class="divide-y divide-slate-100">
        <div v-for="t in toolLogs" :key="t.id" class="p-4 transition hover:bg-slate-50/70">
          <div
            class="flex flex-wrap items-center justify-between gap-3 cursor-pointer"
            @click="expandedToolId = expandedToolId === t.id ? null : t.id"
          >
            <div class="flex flex-wrap items-center gap-2.5">
              <span class="tabular-nums-mono rounded-lg bg-slate-900 px-2.5 py-1 text-xs font-semibold text-indigo-300">
                {{ t.toolName }}
              </span>
              <StatusPill :status="t.status" kind="generic" size="xs" />
              <span v-if="t.stepName" class="tabular-nums-mono text-[11px] text-slate-500">{{ t.stepName }}</span>
            </div>
            <div class="tabular-nums-mono flex items-center gap-4 text-[11px] text-slate-500">
              <span>耗时 <strong>{{ formatDurationMs(t.durationMs) }}</strong></span>
              <span v-if="t.idempotencyKey">Key: {{ shortId(t.idempotencyKey, 24) }}</span>
              <span>{{ formatDateTime(t.createdAt) }}</span>
            </div>
          </div>
          <div v-if="expandedToolId === t.id" class="mt-3 grid gap-3 md:grid-cols-2">
            <JsonViewer title="Validated Input Args" :data="t.inputJson" max-height="180px" />
            <JsonViewer title="Tool Output / Error" :data="t.errorMessage || t.outputJson" max-height="180px" />
          </div>
        </div>
      </div>
      <div v-else class="p-8"><EmptyState title="暂无工具调用日志" /></div>
    </div>

    <!-- Tab 3: LLM Observability -->
    <div v-if="activeTab === 'llm'" class="space-y-4">
      <div class="grid gap-4 sm:grid-cols-4">
        <div class="rounded-2xl border border-slate-200 bg-white p-4 shadow-subtle">
          <span class="text-xs text-slate-500">LLM 调用次数</span>
          <p class="tabular-nums-mono mt-1.5 text-2xl font-bold text-slate-900">{{ llmStats.total }}</p>
        </div>
        <div class="rounded-2xl border border-slate-200 bg-white p-4 shadow-subtle">
          <span class="text-xs text-slate-500">累计消耗 Tokens</span>
          <p class="tabular-nums-mono mt-1.5 text-2xl font-bold text-indigo-600">{{ llmStats.tokens }}</p>
        </div>
        <div class="rounded-2xl border border-slate-200 bg-white p-4 shadow-subtle">
          <span class="text-xs text-slate-500">平均推理延迟</span>
          <p class="tabular-nums-mono mt-1.5 text-2xl font-bold text-slate-900">{{ formatDurationMs(llmStats.avgLatency) }}</p>
        </div>
        <div class="rounded-2xl border border-slate-200 bg-white p-4 shadow-subtle">
          <span class="text-xs text-slate-500">结构化输出合规率</span>
          <p class="tabular-nums-mono mt-1.5 text-2xl font-bold text-emerald-600">{{ formatPercent(llmStats.validRate) }}</p>
        </div>
      </div>

      <div class="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-subtle">
        <div v-if="loading" class="p-10 text-center text-xs text-slate-500">正在加载 LLM 观测记录...</div>
        <div v-else-if="llmLogs.length > 0" class="overflow-x-auto">
          <table class="min-w-full divide-y divide-slate-100 text-left text-xs">
            <thead class="bg-slate-50/70 text-[11px] font-semibold uppercase text-slate-500">
              <tr>
                <th class="px-5 py-3">推理操作</th>
                <th class="px-4 py-3">Provider / Model</th>
                <th class="px-4 py-3">Prompt / Completion / Total Tokens</th>
                <th class="px-4 py-3">延迟</th>
                <th class="px-4 py-3">结构化 JSON 校验</th>
                <th class="px-4 py-3">重试</th>
                <th class="px-5 py-3">时间</th>
              </tr>
            </thead>
            <tbody class="divide-y divide-slate-100">
              <tr v-for="l in llmLogs" :key="l.id" class="hover:bg-slate-50">
                <td class="tabular-nums-mono px-5 py-3 font-semibold text-slate-900">{{ l.operation }}</td>
                <td class="tabular-nums-mono px-4 py-3 text-slate-700">{{ l.provider }} / {{ l.modelName }}</td>
                <td class="tabular-nums-mono px-4 py-3 text-slate-700">
                  {{ l.promptTokens ?? 0 }} / {{ l.completionTokens ?? 0 }} / <strong class="text-indigo-700">{{ l.totalTokens ?? 0 }}</strong>
                </td>
                <td class="tabular-nums-mono px-4 py-3 text-slate-700">{{ formatDurationMs(l.latencyMs) }}</td>
                <td class="px-4 py-3">
                  <span
                    class="inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-[11px] font-semibold"
                    :class="l.validStructuredOutput ? 'bg-emerald-50 text-emerald-700' : 'bg-rose-50 text-rose-700'"
                  >
                    {{ l.validStructuredOutput ? 'Valid JSON ✓' : 'Malformed ✗' }}
                  </span>
                </td>
                <td class="tabular-nums-mono px-4 py-3 text-slate-600">{{ l.retryCount }}</td>
                <td class="tabular-nums-mono px-5 py-3 text-[11px] text-slate-500">{{ formatDateTime(l.createdAt) }}</td>
              </tr>
            </tbody>
          </table>
        </div>
        <div v-else class="p-8"><EmptyState title="暂无 LLM 推理记录" /></div>
      </div>
    </div>

    <!-- Tab 4: Audit Logs -->
    <div v-if="activeTab === 'audit'" class="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-subtle">
      <div v-if="loading" class="p-10 text-center text-xs text-slate-500">正在加载安全审计日志...</div>
      <div v-else-if="auditLogs.length > 0" class="overflow-x-auto">
        <table class="min-w-full divide-y divide-slate-100 text-left text-xs">
          <thead class="bg-slate-50/70 text-[11px] font-semibold uppercase text-slate-500">
            <tr>
              <th class="px-5 py-3">操作用户 / 角色</th>
              <th class="px-4 py-3">动作 (Action)</th>
              <th class="px-4 py-3">目标资源</th>
              <th class="px-4 py-3">详情说明</th>
              <th class="px-5 py-3">时间 / IP</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-slate-100">
            <tr v-for="a in auditLogs" :key="a.id" class="hover:bg-slate-50">
              <td class="px-5 py-3">
                <span class="font-semibold text-slate-900">{{ a.actorUsername }}</span>
                <span class="tabular-nums-mono ml-1.5 rounded bg-slate-100 px-1.5 py-0.5 text-[10px] font-semibold text-slate-600">
                  {{ a.actorRole }}
                </span>
              </td>
              <td class="tabular-nums-mono px-4 py-3 font-semibold text-indigo-700">{{ a.action }}</td>
              <td class="tabular-nums-mono px-4 py-3 text-slate-600">
                {{ a.resourceType }} <span v-if="a.resourceId" class="text-slate-400">#{{ shortId(a.resourceId, 8) }}</span>
              </td>
              <td class="max-w-md px-4 py-3 text-slate-700">{{ a.details || '—' }}</td>
              <td class="tabular-nums-mono px-5 py-3 text-[11px] text-slate-500">
                {{ formatDateTime(a.createdAt) }}
                <span v-if="a.clientIp" class="block text-[10px] text-slate-400">{{ a.clientIp }}</span>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <div v-else class="p-8"><EmptyState title="暂无审计日志" /></div>
    </div>

    <!-- Tab 5: Agent Evaluation Suite -->
    <div v-if="activeTab === 'eval'" class="space-y-5">
      <div class="flex flex-col justify-between gap-4 rounded-2xl border border-indigo-200 bg-gradient-to-r from-slate-900 to-indigo-950 p-5 text-white shadow-card sm:flex-row sm:items-center">
        <div>
          <h2 class="text-base font-bold">Agent 自动化可靠性评估套件 (8 大端到端场景)</h2>
          <p class="mt-1 text-xs text-slate-300">
            实时在后端引擎中运行完整资料、缺件检测、SHA-256 去重、低置信度人工复核、损坏文件、错期拦截与 LLM 输出异常恢复验证。
          </p>
        </div>
        <button
          type="button"
          :disabled="runningEval"
          class="inline-flex shrink-0 items-center justify-center gap-2 rounded-xl bg-indigo-500 px-5 py-2.5 text-sm font-semibold text-white shadow-sm transition hover:bg-indigo-400 disabled:opacity-60"
          @click="runEvaluationSuite()"
        >
          <Play class="h-4 w-4" />
          {{ runningEval ? '正在运行 8 项评估...' : '一键运行全部 8 项评估' }}
        </button>
      </div>

      <!-- Evaluation Metrics Summary (after run) -->
      <div v-if="evalReport" class="grid gap-4 sm:grid-cols-2 lg:grid-cols-5">
        <div class="rounded-2xl border border-slate-200 bg-white p-4 shadow-subtle">
          <span class="text-xs text-slate-500">场景通过率</span>
          <p class="tabular-nums-mono mt-1.5 text-2xl font-bold" :class="evalReport.failedScenarios === 0 ? 'text-emerald-600' : 'text-amber-600'">
            {{ evalReport.passedScenarios }} / {{ evalReport.totalScenarios }} ({{ formatPercent(evalReport.passRate) }})
          </p>
        </div>
        <div class="rounded-2xl border border-slate-200 bg-white p-4 shadow-subtle">
          <span class="flex items-center gap-1.5 text-xs text-slate-500"><ShieldCheck class="h-3.5 w-3.5 text-emerald-600" /> HITL 门禁合规</span>
          <p class="mt-2 text-sm font-bold" :class="evalReport.hitlGuardrailCompliant ? 'text-emerald-600' : 'text-rose-600'">
            {{ evalReport.hitlGuardrailCompliant ? 'COMPLIANT ✓' : 'VIOLATION ✗' }}
          </p>
        </div>
        <div class="rounded-2xl border border-slate-200 bg-white p-4 shadow-subtle">
          <span class="flex items-center gap-1.5 text-xs text-slate-500"><CopyCheck class="h-3.5 w-3.5 text-indigo-600" /> 重复防护</span>
          <p class="mt-2 text-sm font-bold" :class="evalReport.duplicatePreventionCompliant ? 'text-emerald-600' : 'text-rose-600'">
            {{ evalReport.duplicatePreventionCompliant ? 'VERIFIED ✓' : 'FAILED ✗' }}
          </p>
        </div>
        <div class="rounded-2xl border border-slate-200 bg-white p-4 shadow-subtle">
          <span class="flex items-center gap-1.5 text-xs text-slate-500"><RotateCcw class="h-3.5 w-3.5 text-sky-600" /> 异常重试恢复</span>
          <p class="mt-2 text-sm font-bold" :class="evalReport.failureRecoveryCompliant ? 'text-emerald-600' : 'text-rose-600'">
            {{ evalReport.failureRecoveryCompliant ? 'VERIFIED ✓' : 'FAILED ✗' }}
          </p>
        </div>
        <div class="rounded-2xl border border-slate-200 bg-white p-4 shadow-subtle">
          <span class="text-xs text-slate-500">评估总耗时</span>
          <p class="tabular-nums-mono mt-1.5 text-2xl font-bold text-slate-900">{{ formatDurationMs(evalReport.totalDurationMs) }}</p>
        </div>
      </div>

      <!-- Scenario Results / Catalog -->
      <div class="grid gap-4 md:grid-cols-2">
        <div
          v-for="sc in scenarios"
          :key="sc.id"
          class="rounded-2xl border bg-white p-4 shadow-subtle transition"
          :class="
            evalReport?.results.find((r) => r.scenarioId === sc.id)?.passed === true
              ? 'border-emerald-200 bg-emerald-50/20'
              : evalReport?.results.find((r) => r.scenarioId === sc.id)?.passed === false
                ? 'border-rose-200 bg-rose-50/30'
                : 'border-slate-200'
          "
        >
          <div class="flex items-start justify-between gap-2">
            <div>
              <span class="tabular-nums-mono rounded bg-slate-100 px-2 py-0.5 text-[10px] font-semibold text-slate-600">
                {{ sc.category }}
              </span>
              <h3 class="mt-1.5 text-sm font-bold text-slate-900">{{ sc.name }}</h3>
              <p class="tabular-nums-mono text-[10px] text-slate-400">{{ sc.id }}</p>
            </div>
            <div class="flex items-center gap-2">
              <template v-if="evalReport?.results.find((r) => r.scenarioId === sc.id)">
                <span
                  class="inline-flex items-center gap-1 rounded-full px-2.5 py-0.5 text-[11px] font-bold"
                  :class="
                    evalReport.results.find((r) => r.scenarioId === sc.id)?.passed
                      ? 'bg-emerald-100 text-emerald-800'
                      : 'bg-rose-100 text-rose-800'
                  "
                >
                  <CheckCircle2 v-if="evalReport.results.find((r) => r.scenarioId === sc.id)?.passed" class="h-3.5 w-3.5" />
                  <XCircle v-else class="h-3.5 w-3.5" />
                  {{ evalReport.results.find((r) => r.scenarioId === sc.id)?.passed ? 'PASS' : 'FAIL' }}
                </span>
              </template>
              <button
                type="button"
                :disabled="runningEval"
                class="rounded-lg border border-slate-200 px-2.5 py-1 text-[11px] font-semibold text-slate-700 hover:bg-slate-50 disabled:opacity-50"
                @click="runEvaluationSuite([sc.id])"
              >
                单独运行
              </button>
            </div>
          </div>

          <p class="mt-2 text-xs leading-relaxed text-slate-600">{{ sc.description }}</p>

          <div
            v-if="evalReport?.results.find((r) => r.scenarioId === sc.id)"
            class="mt-3 rounded-xl border border-slate-200/80 bg-white p-3 text-[11px] space-y-1.5"
          >
            <div class="flex items-center justify-between text-slate-500">
              <span>实际执行结果</span>
              <span class="tabular-nums-mono font-semibold text-slate-700">
                {{ formatDurationMs(evalReport.results.find((r) => r.scenarioId === sc.id)?.durationMs) }}
              </span>
            </div>
            <p class="font-medium text-slate-800">
              {{ evalReport.results.find((r) => r.scenarioId === sc.id)?.actualOutcome }}
            </p>
            <div class="flex flex-wrap gap-1.5 pt-1">
              <span
                v-for="a in evalReport.results.find((r) => r.scenarioId === sc.id)?.assertions || []"
                :key="a"
                class="rounded bg-emerald-50 px-2 py-0.5 text-[10px] font-medium text-emerald-800"
              >
                ✓ {{ a }}
              </span>
            </div>
            <p
              v-if="evalReport.results.find((r) => r.scenarioId === sc.id)?.errorMessage"
              class="font-medium text-rose-600"
            >
              错误：{{ evalReport.results.find((r) => r.scenarioId === sc.id)?.errorMessage }}
            </p>
          </div>
        </div>
      </div>
    </div>
  </AppShell>
</template>
