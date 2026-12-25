<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  Play,
  RefreshCw,
  GitBranch,
  Activity,
  ShieldAlert,
  CheckCircle2,
  XCircle,
  Clock,
  Building2,
  FileText,
  ArrowRight,
  AlertTriangle
} from 'lucide-vue-next'
import AppShell from '@/components/AppShell.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusPill from '@/components/StatusPill.vue'
import EmptyState from '@/components/EmptyState.vue'
import { dashboardApi, tasksApi } from '@/api/endpoints'
import { useToastStore } from '@/stores/toast'
import type { DashboardStatsDto } from '@/types/api'
import {
  APPROVAL_TYPE_LABELS,
  WORKFLOW_STATE_META,
  formatDurationMs,
  formatTimeShort,
  shortId
} from '@/utils/format'

const router = useRouter()
const toast = useToastStore()

const stats = ref<DashboardStatsDto | null>(null)
const loading = ref(true)
const error = ref<string | null>(null)
const runningDemo = ref(false)

async function loadStats() {
  loading.value = true
  error.value = null
  try {
    stats.value = await dashboardApi.getStats()
  } catch (err) {
    error.value = err instanceof Error ? err.message : '加载仪表盘数据失败'
  } finally {
    loading.value = false
  }
}

async function handleRunDemo() {
  runningDemo.value = true
  try {
    const task = await tasksApi.demoRun()
    toast.success('Demo 工作流已执行', `已创建并推进任务至 ${task.currentState}，即将打开实时执行详情`)
    router.push(`/tasks/${task.id}`)
  } catch (err) {
    toast.error('一键运行 Demo 失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    runningDemo.value = false
  }
}

const breakdownEntries = computed(() => {
  if (!stats.value?.stateBreakdown) return []
  const total = Math.max(stats.value.totalTasks, 1)
  return Object.entries(stats.value.stateBreakdown)
    .map(([state, count]) => ({
      state,
      count,
      percent: Math.round((count / total) * 100),
      zh: WORKFLOW_STATE_META[state]?.zh || state,
      tone: WORKFLOW_STATE_META[state]?.tone || 'slate'
    }))
    .sort((a, b) => b.count - a.count)
})

const barToneClass: Record<string, string> = {
  indigo: 'bg-indigo-500',
  emerald: 'bg-emerald-500',
  amber: 'bg-amber-500',
  rose: 'bg-rose-500',
  sky: 'bg-sky-500',
  violet: 'bg-violet-500',
  slate: 'bg-slate-400'
}

onMounted(loadStats)
</script>

<template>
  <AppShell>
    <PageHeader
      title="工作流运营总览"
      subtitle="实时聚合数据库任务状态、人工审批门禁队列与月度财税资料核查效能指标"
      badge="Live DB Metrics"
    >
      <template #actions>
        <button
          type="button"
          class="inline-flex items-center gap-1.5 rounded-xl border border-slate-200 bg-white px-3.5 py-2 text-xs font-semibold text-slate-700 shadow-subtle transition hover:bg-slate-50"
          @click="loadStats"
        >
          <RefreshCw class="h-3.5 w-3.5" :class="{ 'animate-spin': loading }" />
          刷新数据
        </button>
        <button
          type="button"
          :disabled="runningDemo"
          class="inline-flex items-center gap-2 rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white shadow-card transition hover:bg-indigo-700 disabled:opacity-60"
          @click="handleRunDemo"
        >
          <Play class="h-3.5 w-3.5" />
          {{ runningDemo ? '正在运行 Demo 工作流...' : '一键运行 Demo 工作流' }}
        </button>
      </template>
    </PageHeader>

    <div v-if="error" class="mb-6 rounded-xl border border-rose-200 bg-rose-50 p-4 text-sm text-rose-700">
      {{ error }}
    </div>

    <!-- Hero Demo Banner -->
    <div class="mb-6 flex flex-col justify-between gap-4 rounded-2xl border border-indigo-200/80 bg-gradient-to-r from-slate-900 via-slate-900 to-indigo-950 p-5 text-white shadow-card sm:flex-row sm:items-center">
      <div>
        <div class="inline-flex items-center gap-1.5 rounded-full bg-indigo-500/20 px-2.5 py-0.5 text-[11px] font-semibold text-indigo-300 ring-1 ring-indigo-400/30">
          Interactive End-to-End Workflow
        </div>
        <h2 class="mt-2 text-base font-semibold">真实引擎端到端演示：康泰医疗器械贸易有限公司（2026-12）</h2>
        <p class="mt-1 text-xs text-slate-300">
          点击即可触发真实 Spring Boot 状态机引擎：加载档案 → 解析文档 → AI 分类 → 缺件核查 → 起草催交通知，并安全停靠在
          <code class="tabular-nums-mono rounded bg-amber-500/20 px-1.5 py-0.5 text-amber-300">HUMAN_APPROVAL</code> 等待您批准。
        </p>
      </div>
      <button
        type="button"
        :disabled="runningDemo"
        class="inline-flex shrink-0 items-center justify-center gap-2 rounded-xl bg-indigo-500 px-5 py-2.5 text-sm font-semibold text-white shadow-sm transition hover:bg-indigo-400 disabled:opacity-60"
        @click="handleRunDemo"
      >
        <Play class="h-4 w-4" />
        {{ runningDemo ? '执行中...' : '一键运行 Demo 工作流' }}
      </button>
    </div>

    <!-- KPI Cards -->
    <div class="grid gap-4 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-6">
      <div class="rounded-2xl border border-slate-200 bg-white p-4 shadow-subtle">
        <div class="flex items-center justify-between text-xs font-medium text-slate-500">
          <span>任务总数</span>
          <GitBranch class="h-4 w-4 text-slate-400" />
        </div>
        <p class="tabular-nums-mono mt-2.5 text-2xl font-bold text-slate-900">{{ stats?.totalTasks ?? '—' }}</p>
        <p class="mt-1 text-[11px] text-slate-400">总计客户 {{ stats?.totalCustomers ?? 0 }} 家</p>
      </div>

      <div class="rounded-2xl border border-slate-200 bg-white p-4 shadow-subtle">
        <div class="flex items-center justify-between text-xs font-medium text-slate-500">
          <span>运行中</span>
          <Activity class="h-4 w-4 text-indigo-500" />
        </div>
        <p class="tabular-nums-mono mt-2.5 text-2xl font-bold text-indigo-600">{{ stats?.runningTasks ?? '—' }}</p>
        <p class="mt-1 text-[11px] text-slate-400">待补交 {{ stats?.waitingClientTasks ?? 0 }} 项</p>
      </div>

      <div class="rounded-2xl border border-amber-200 bg-amber-50/40 p-4 shadow-subtle">
        <div class="flex items-center justify-between text-xs font-medium text-amber-800">
          <span>待人工审批</span>
          <ShieldAlert class="h-4 w-4 text-amber-600" />
        </div>
        <p class="tabular-nums-mono mt-2.5 text-2xl font-bold text-amber-700">{{ stats?.pendingApprovalCount ?? '—' }}</p>
        <p class="mt-1 text-[11px] text-amber-700/80">人工挂起任务 {{ stats?.waitingHumanTasks ?? 0 }} 个</p>
      </div>

      <div class="rounded-2xl border border-slate-200 bg-white p-4 shadow-subtle">
        <div class="flex items-center justify-between text-xs font-medium text-slate-500">
          <span>已完成结案</span>
          <CheckCircle2 class="h-4 w-4 text-emerald-500" />
        </div>
        <p class="tabular-nums-mono mt-2.5 text-2xl font-bold text-emerald-600">{{ stats?.completedTasks ?? '—' }}</p>
        <p class="mt-1 text-[11px] text-slate-400">均已通过结案门禁</p>
      </div>

      <div class="rounded-2xl border border-slate-200 bg-white p-4 shadow-subtle">
        <div class="flex items-center justify-between text-xs font-medium text-slate-500">
          <span>异常失败</span>
          <XCircle class="h-4 w-4 text-rose-500" />
        </div>
        <p class="tabular-nums-mono mt-2.5 text-2xl font-bold text-rose-600">{{ stats?.failedTasks ?? '—' }}</p>
        <p class="mt-1 text-[11px] text-slate-400">支持精准断点重试</p>
      </div>

      <div class="rounded-2xl border border-slate-200 bg-white p-4 shadow-subtle">
        <div class="flex items-center justify-between text-xs font-medium text-slate-500">
          <span>平均执行耗时</span>
          <Clock class="h-4 w-4 text-sky-500" />
        </div>
        <p class="tabular-nums-mono mt-2.5 text-2xl font-bold text-slate-900">
          {{ formatDurationMs(stats?.avgDurationMs) }}
        </p>
        <p class="mt-1 text-[11px] text-slate-400">
          文档 {{ stats?.totalDocuments ?? 0 }} 份 · 待复核 {{ stats?.manualReviewDocuments ?? 0 }}
        </p>
      </div>
    </div>

    <!-- Middle Grid: Status Breakdown + Pending Approvals -->
    <div class="mt-6 grid gap-6 lg:grid-cols-12">
      <!-- Status Breakdown -->
      <div class="rounded-2xl border border-slate-200 bg-white p-5 shadow-subtle lg:col-span-5">
        <div class="flex items-center justify-between">
          <div>
            <h3 class="text-sm font-semibold text-slate-900">任务状态分布 (State Breakdown)</h3>
            <p class="mt-0.5 text-xs text-slate-500">按工作流状态机当前节点统计</p>
          </div>
          <div class="flex items-center gap-3 text-xs text-slate-500">
            <span class="inline-flex items-center gap-1"><Building2 class="h-3.5 w-3.5" /> {{ stats?.totalCustomers ?? 0 }}</span>
            <span class="inline-flex items-center gap-1"><FileText class="h-3.5 w-3.5" /> {{ stats?.totalDocuments ?? 0 }}</span>
          </div>
        </div>

        <div v-if="breakdownEntries.length > 0" class="mt-5 space-y-3.5">
          <div v-for="row in breakdownEntries" :key="row.state">
            <div class="mb-1 flex items-center justify-between text-xs">
              <div class="flex items-center gap-2 min-w-0">
                <span class="font-medium text-slate-800">{{ row.zh }}</span>
                <span class="tabular-nums-mono truncate text-[10px] text-slate-400">{{ row.state }}</span>
              </div>
              <span class="tabular-nums-mono font-semibold text-slate-700">{{ row.count }} ({{ row.percent }}%)</span>
            </div>
            <div class="h-2 w-full overflow-hidden rounded-full bg-slate-100">
              <div
                class="h-full rounded-full transition-all duration-300"
                :class="barToneClass[row.tone] || 'bg-slate-400'"
                :style="{ width: `${Math.max(row.percent, 4)}%` }"
              />
            </div>
          </div>
        </div>
        <EmptyState
          v-else
          class="mt-4"
          title="暂无任务状态数据"
          description="点击右上角一键运行 Demo 工作流生成真实执行轨迹"
        />

        <div
          v-if="(stats?.manualReviewDocuments ?? 0) > 0"
          class="mt-5 flex items-center justify-between rounded-xl border border-amber-200 bg-amber-50/70 px-3.5 py-2.5 text-xs text-amber-900"
        >
          <div class="flex items-center gap-2">
            <AlertTriangle class="h-4 w-4 shrink-0 text-amber-600" />
            <span>当前有 <strong>{{ stats?.manualReviewDocuments }}</strong> 份低置信度文档等待人工确认分类</span>
          </div>
          <button
            type="button"
            class="font-semibold text-amber-800 underline hover:text-amber-950"
            @click="router.push('/documents?status=MANUAL_REVIEW_REQUIRED')"
          >
            去处理
          </button>
        </div>
      </div>

      <!-- Pending Approvals Panel -->
      <div class="rounded-2xl border border-slate-200 bg-white p-5 shadow-subtle lg:col-span-7">
        <div class="flex items-center justify-between">
          <div>
            <h3 class="text-sm font-semibold text-slate-900">待处理人工审批队列 (Pending HITL Approvals)</h3>
            <p class="mt-0.5 text-xs text-slate-500">所有高风险通知外发、结案确认与档案修改均须在此批准</p>
          </div>
          <button
            type="button"
            class="inline-flex items-center gap-1 text-xs font-semibold text-indigo-600 hover:text-indigo-800"
            @click="router.push('/approvals')"
          >
            进入审批中心 <ArrowRight class="h-3.5 w-3.5" />
          </button>
        </div>

        <div v-if="stats && stats.pendingApprovals.length > 0" class="mt-4 divide-y divide-slate-100">
          <div
            v-for="item in stats.pendingApprovals"
            :key="item.id"
            class="flex flex-col justify-between gap-3 py-3.5 sm:flex-row sm:items-center"
          >
            <div class="min-w-0">
              <div class="flex flex-wrap items-center gap-2">
                <StatusPill :status="item.status" kind="approval" size="xs" />
                <span class="rounded bg-slate-100 px-2 py-0.5 text-[11px] font-medium text-slate-700">
                  {{ APPROVAL_TYPE_LABELS[item.type]?.zh || item.type }}
                </span>
                <span v-if="item.billingPeriod" class="tabular-nums-mono text-[11px] text-slate-400">
                  {{ item.billingPeriod }}
                </span>
              </div>
              <p class="mt-1.5 truncate text-sm font-medium text-slate-900">{{ item.title }}</p>
              <p class="mt-0.5 text-xs text-slate-500">
                {{ item.customerName || '系统任务' }} · 创建于 {{ formatTimeShort(item.createdAt) }}
              </p>
            </div>
            <div class="flex shrink-0 items-center gap-2">
              <button
                v-if="item.taskId"
                type="button"
                class="rounded-lg border border-slate-200 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50"
                @click="router.push(`/tasks/${item.taskId}`)"
              >
                查看任务
              </button>
              <button
                type="button"
                class="rounded-lg bg-amber-500 px-3 py-1.5 text-xs font-semibold text-slate-950 transition hover:bg-amber-400"
                @click="router.push(`/approvals?id=${item.id}`)"
              >
                立即审批
              </button>
            </div>
          </div>
        </div>
        <EmptyState
          v-else
          class="mt-4"
          title="暂无待处理人工审批"
          description="当工作流进入 HUMAN_APPROVAL 门禁或发起敏感档案修改时，审批单将实时显示于此"
        />
      </div>
    </div>

    <!-- Recent Tasks Table -->
    <div class="mt-6 rounded-2xl border border-slate-200 bg-white shadow-subtle overflow-hidden">
      <div class="flex items-center justify-between border-b border-slate-100 px-5 py-4">
        <div>
          <h3 class="text-sm font-semibold text-slate-900">最近工作流任务执行记录</h3>
          <p class="mt-0.5 text-xs text-slate-500">点击任意任务行进入可视化状态机与 Step Inspector 详情页</p>
        </div>
        <button
          type="button"
          class="inline-flex items-center gap-1 text-xs font-semibold text-indigo-600 hover:text-indigo-800"
          @click="router.push('/tasks')"
        >
          查看全部任务 <ArrowRight class="h-3.5 w-3.5" />
        </button>
      </div>

      <div v-if="stats && stats.recentTasks.length > 0" class="overflow-x-auto">
        <table class="min-w-full divide-y divide-slate-100 text-left text-sm">
          <thead class="bg-slate-50/70 text-[11px] font-semibold uppercase tracking-wider text-slate-500">
            <tr>
              <th class="px-5 py-3">任务 ID / 名称</th>
              <th class="px-4 py-3">客户</th>
              <th class="px-4 py-3">账期</th>
              <th class="px-4 py-3">当前状态</th>
              <th class="px-4 py-3">轮次 / 重试</th>
              <th class="px-4 py-3">耗时</th>
              <th class="px-4 py-3">更新时间</th>
              <th class="px-5 py-3 text-right">操作</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-slate-100 bg-white text-xs">
            <tr
              v-for="task in stats.recentTasks"
              :key="task.id"
              class="cursor-pointer transition hover:bg-slate-50/80"
              @click="router.push(`/tasks/${task.id}`)"
            >
              <td class="px-5 py-3.5">
                <p class="font-semibold text-slate-900">{{ task.title }}</p>
                <p class="tabular-nums-mono mt-0.5 text-[11px] text-slate-400">{{ shortId(task.id, 12) }}</p>
              </td>
              <td class="px-4 py-3.5">
                <p class="font-medium text-slate-800">{{ task.customerName }}</p>
                <p class="tabular-nums-mono text-[11px] text-slate-400">{{ task.customerCode }}</p>
              </td>
              <td class="tabular-nums-mono px-4 py-3.5 font-medium text-slate-700">{{ task.billingPeriod }}</td>
              <td class="px-4 py-3.5">
                <StatusPill :status="task.currentState" kind="workflow" show-code size="xs" />
              </td>
              <td class="tabular-nums-mono px-4 py-3.5 text-slate-600">
                C{{ task.cycleNumber }} / R{{ task.retryCount }}
              </td>
              <td class="tabular-nums-mono px-4 py-3.5 text-slate-600">
                {{ formatDurationMs(task.totalDurationMs) }}
              </td>
              <td class="tabular-nums-mono px-4 py-3.5 text-slate-500">
                {{ formatTimeShort(task.updatedAt) }}
              </td>
              <td class="px-5 py-3.5 text-right">
                <span class="font-semibold text-indigo-600 hover:text-indigo-800">查看拓扑 →</span>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <div v-else class="p-6">
        <EmptyState title="暂无工作流任务" description="立即创建任务或一键运行 Demo 工作流" />
      </div>
    </div>
  </AppShell>
</template>
