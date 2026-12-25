<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Plus, Play, RefreshCw, RotateCcw, FastForward, Eye } from 'lucide-vue-next'
import AppShell from '@/components/AppShell.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusPill from '@/components/StatusPill.vue'
import ModalDialog from '@/components/ModalDialog.vue'
import EmptyState from '@/components/EmptyState.vue'
import { customersApi, tasksApi } from '@/api/endpoints'
import { useToastStore } from '@/stores/toast'
import type {
  CustomerSummaryDto,
  TaskExecutionStatus,
  WorkflowState,
  WorkflowTaskSummaryDto
} from '@/types/api'
import { formatDurationMs, formatTimeShort, shortId } from '@/utils/format'

const router = useRouter()
const toast = useToastStore()

const tasks = ref<WorkflowTaskSummaryDto[]>([])
const totalElements = ref(0)
const customers = ref<CustomerSummaryDto[]>([])
const loading = ref(true)
const actingTaskId = ref<string | null>(null)

const filters = reactive<{
  customerId: string
  billingPeriod: string
  state: WorkflowState | ''
  executionStatus: TaskExecutionStatus | ''
}>({
  customerId: '',
  billingPeriod: '',
  state: '',
  executionStatus: ''
})

const createOpen = ref(false)
const creating = ref(false)
const createForm = reactive({
  customerId: '',
  billingPeriod: '2026-12',
  title: '',
  autoStart: true
})

const workflowStates: WorkflowState[] = [
  'START',
  'HUMAN_APPROVAL',
  'WAITING_MANUAL_DOCUMENT_REVIEW',
  'WAIT_FOR_UPLOAD',
  'COMPLETED',
  'APPROVAL_REJECTED',
  'FAILED',
  'CANCELLED'
]

async function loadCustomers() {
  try {
    const res = await customersApi.list({ page: 0, size: 100 })
    customers.value = res.items
    if (!createForm.customerId && res.items.length > 0) {
      createForm.customerId = res.items[0].id
    }
  } catch {
    // ignore
  }
}

async function loadTasks() {
  loading.value = true
  try {
    const res = await tasksApi.list({
      customerId: filters.customerId || undefined,
      billingPeriod: filters.billingPeriod || undefined,
      state: filters.state || undefined,
      executionStatus: filters.executionStatus || undefined,
      page: 0,
      size: 50
    })
    tasks.value = res.items
    totalElements.value = res.totalElements
  } catch (err) {
    toast.error('加载任务列表失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    loading.value = false
  }
}

async function submitCreateTask() {
  if (!createForm.customerId) {
    toast.warning('请选择目标客户')
    return
  }
  const customer = customers.value.find((c) => c.id === createForm.customerId)
  creating.value = true
  try {
    const task = await tasksApi.create({
      customerId: createForm.customerId,
      billingPeriod: createForm.billingPeriod.trim() || '2026-12',
      title:
        createForm.title.trim() ||
        `${customer?.name || '客户'} ${createForm.billingPeriod.trim() || '2026-12'} 资料核查`,
      autoStart: createForm.autoStart
    })
    toast.success('工作流任务已创建', `当前状态：${task.currentState}`)
    createOpen.value = false
    createForm.title = ''
    router.push(`/tasks/${task.id}`)
  } catch (err) {
    toast.error('创建任务失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    creating.value = false
  }
}

async function quickAction(task: WorkflowTaskSummaryDto, action: 'run' | 'resume' | 'retry' | 'recheck') {
  actingTaskId.value = task.id
  try {
    const fn = {
      run: tasksApi.run,
      resume: tasksApi.resume,
      retry: tasksApi.retry,
      recheck: tasksApi.recheck
    }[action]
    const updated = await fn(task.id)
    toast.success('任务状态已更新', `${updated.title} → ${updated.currentState}`)
    await loadTasks()
  } catch (err) {
    toast.error('操作失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    actingTaskId.value = null
  }
}

onMounted(async () => {
  await Promise.all([loadCustomers(), loadTasks()])
})
</script>

<template>
  <AppShell>
    <PageHeader
      title="工作流任务列表"
      subtitle="查看、创建并调度所有月度财务资料核查工作流实例，支持运行、恢复、重试与复核"
      :badge="`${totalElements} 个实例`"
    >
      <template #actions>
        <button
          type="button"
          class="inline-flex items-center gap-1.5 rounded-xl border border-slate-200 bg-white px-3.5 py-2 text-xs font-semibold text-slate-700 hover:bg-slate-50"
          @click="loadTasks"
        >
          <RefreshCw class="h-3.5 w-3.5" :class="{ 'animate-spin': loading }" />
          刷新
        </button>
        <button
          type="button"
          class="inline-flex items-center gap-1.5 rounded-xl bg-slate-900 px-4 py-2 text-xs font-semibold text-white shadow-subtle transition hover:bg-indigo-600"
          @click="createOpen = true"
        >
          <Plus class="h-4 w-4" />
          创建工作流任务
        </button>
      </template>
    </PageHeader>

    <!-- Filters -->
    <div class="mb-5 grid gap-3 rounded-2xl border border-slate-200 bg-white p-4 shadow-subtle sm:grid-cols-2 lg:grid-cols-5">
      <select v-model="filters.customerId" class="rounded-xl border border-slate-200 bg-white px-3 py-2 text-xs" @change="loadTasks">
        <option value="">全部客户</option>
        <option v-for="c in customers" :key="c.id" :value="c.id">{{ c.name }} ({{ c.code }})</option>
      </select>
      <input
        v-model="filters.billingPeriod"
        type="text"
        placeholder="账期 (如 2026-12)"
        class="tabular-nums-mono rounded-xl border border-slate-200 bg-white px-3 py-2 text-xs"
        @keyup.enter="loadTasks"
      />
      <select v-model="filters.state" class="rounded-xl border border-slate-200 bg-white px-3 py-2 text-xs" @change="loadTasks">
        <option value="">全部状态机节点</option>
        <option v-for="st in workflowStates" :key="st" :value="st">{{ st }}</option>
      </select>
      <select v-model="filters.executionStatus" class="rounded-xl border border-slate-200 bg-white px-3 py-2 text-xs" @change="loadTasks">
        <option value="">全部执行大类</option>
        <option value="PENDING">PENDING</option>
        <option value="RUNNING">RUNNING</option>
        <option value="WAITING_HUMAN">WAITING_HUMAN</option>
        <option value="WAITING_CLIENT">WAITING_CLIENT</option>
        <option value="COMPLETED">COMPLETED</option>
        <option value="REJECTED">REJECTED</option>
        <option value="FAILED">FAILED</option>
        <option value="CANCELLED">CANCELLED</option>
      </select>
      <button
        type="button"
        class="rounded-xl bg-slate-100 px-4 py-2 text-xs font-semibold text-slate-700 hover:bg-slate-200"
        @click="loadTasks"
      >
        应用筛选
      </button>
    </div>

    <!-- Tasks Table -->
    <div class="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-subtle">
      <div v-if="loading" class="p-10 text-center text-xs text-slate-500">正在加载工作流任务...</div>
      <div v-else-if="tasks.length > 0" class="overflow-x-auto">
        <table class="min-w-full divide-y divide-slate-100 text-left text-xs">
          <thead class="bg-slate-50/70 text-[11px] font-semibold uppercase tracking-wider text-slate-500">
            <tr>
              <th class="px-5 py-3">任务 ID / 标题</th>
              <th class="px-4 py-3">客户 / 账期</th>
              <th class="px-4 py-3">当前状态</th>
              <th class="px-4 py-3">步骤 / 轮次 / 重试</th>
              <th class="px-4 py-3">累计耗时</th>
              <th class="px-4 py-3">创建时间</th>
              <th class="px-5 py-3 text-right">快捷操作</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-slate-100 bg-white">
            <tr
              v-for="task in tasks"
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
                <p class="tabular-nums-mono text-[11px] text-slate-500">{{ task.customerCode }} · {{ task.billingPeriod }}</p>
              </td>
              <td class="px-4 py-3.5">
                <StatusPill :status="task.currentState" kind="workflow" show-code size="xs" />
              </td>
              <td class="tabular-nums-mono px-4 py-3.5 text-slate-600">
                {{ task.stepCount }} 步 · 轮次 #{{ task.cycleNumber }} · 重试 {{ task.retryCount }}
              </td>
              <td class="tabular-nums-mono px-4 py-3.5 text-slate-700">
                {{ formatDurationMs(task.totalDurationMs) }}
              </td>
              <td class="tabular-nums-mono px-4 py-3.5 text-slate-500">
                {{ formatTimeShort(task.createdAt) }}
              </td>
              <td class="px-5 py-3.5 text-right" @click.stop>
                <div class="inline-flex items-center gap-1.5">
                  <button
                    v-if="task.currentState === 'START'"
                    type="button"
                    :disabled="actingTaskId === task.id"
                    class="inline-flex items-center gap-1 rounded-lg bg-indigo-600 px-2.5 py-1 text-[11px] font-semibold text-white hover:bg-indigo-700 disabled:opacity-50"
                    @click="quickAction(task, 'run')"
                  >
                    <Play class="h-3 w-3" /> 启动
                  </button>
                  <button
                    v-if="task.executionStatus === 'RUNNING' || task.currentState === 'WAITING_MANUAL_DOCUMENT_REVIEW'"
                    type="button"
                    :disabled="actingTaskId === task.id"
                    class="inline-flex items-center gap-1 rounded-lg bg-amber-500 px-2.5 py-1 text-[11px] font-semibold text-slate-950 hover:bg-amber-400 disabled:opacity-50"
                    @click="quickAction(task, 'resume')"
                  >
                    <FastForward class="h-3 w-3" /> 恢复
                  </button>
                  <button
                    v-if="task.currentState === 'FAILED'"
                    type="button"
                    :disabled="actingTaskId === task.id"
                    class="inline-flex items-center gap-1 rounded-lg bg-rose-600 px-2.5 py-1 text-[11px] font-semibold text-white hover:bg-rose-700 disabled:opacity-50"
                    @click="quickAction(task, 'retry')"
                  >
                    <RotateCcw class="h-3 w-3" /> 重试
                  </button>
                  <button
                    v-if="task.currentState === 'WAIT_FOR_UPLOAD' || task.currentState === 'APPROVAL_REJECTED'"
                    type="button"
                    :disabled="actingTaskId === task.id"
                    class="inline-flex items-center gap-1 rounded-lg bg-sky-600 px-2.5 py-1 text-[11px] font-semibold text-white hover:bg-sky-700 disabled:opacity-50"
                    @click="quickAction(task, 'recheck')"
                  >
                    <RefreshCw class="h-3 w-3" /> 复核
                  </button>
                  <button
                    type="button"
                    class="inline-flex items-center gap-1 rounded-lg border border-slate-200 px-2.5 py-1 text-[11px] font-semibold text-slate-700 hover:bg-slate-50"
                    @click="router.push(`/tasks/${task.id}`)"
                  >
                    <Eye class="h-3 w-3" /> 详情
                  </button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <div v-else class="p-8">
        <EmptyState title="暂无工作流任务" description="点击右上角创建任务，或使用顶部按钮一键运行 Demo 工作流" />
      </div>
    </div>

    <!-- Create Task Modal -->
    <ModalDialog :open="createOpen" title="创建月度资料核查工作流任务" subtitle="选择客户与账期，支持创建后自动触发状态机执行" @close="createOpen = false">
      <div class="space-y-4">
        <div>
          <label class="mb-1 block text-xs font-semibold text-slate-700">选择客户 *</label>
          <select v-model="createForm.customerId" class="w-full rounded-xl border border-slate-200 px-3 py-2 text-xs">
            <option v-for="c in customers" :key="c.id" :value="c.id">{{ c.name }} ({{ c.code }})</option>
          </select>
        </div>
        <div>
          <label class="mb-1 block text-xs font-semibold text-slate-700">目标账期 (YYYY-MM) *</label>
          <input v-model="createForm.billingPeriod" type="text" placeholder="2026-12" class="tabular-nums-mono w-full rounded-xl border border-slate-200 px-3 py-2 text-xs" />
        </div>
        <div>
          <label class="mb-1 block text-xs font-semibold text-slate-700">任务标题（可选，留空自动生成）</label>
          <input v-model="createForm.title" type="text" placeholder="例如：星辰精密制造有限公司 2026-12 资料核查" class="w-full rounded-xl border border-slate-200 px-3 py-2 text-xs" />
        </div>
        <label class="flex items-center gap-2.5 rounded-xl border border-slate-200 bg-slate-50 px-3.5 py-2.5 text-xs font-medium text-slate-800 cursor-pointer">
          <input v-model="createForm.autoStart" type="checkbox" class="h-4 w-4 rounded border-slate-300 text-indigo-600" />
          <span>创建后立即自动启动执行 (autoStart = true)</span>
        </label>
      </div>
      <template #footer>
        <button type="button" class="rounded-xl border border-slate-200 px-4 py-2 text-xs font-semibold text-slate-600 hover:bg-slate-100" @click="createOpen = false">
          取消
        </button>
        <button type="button" :disabled="creating" class="rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white hover:bg-indigo-700 disabled:opacity-60" @click="submitCreateTask">
          {{ creating ? '创建执行中...' : '确认创建' }}
        </button>
      </template>
    </ModalDialog>
  </AppShell>
</template>
