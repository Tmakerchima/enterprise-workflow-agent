<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  ShieldCheck,
  CheckCircle2,
  XCircle,
  ExternalLink,
  Mail,
  RefreshCw,
  FileWarning,
  GitCompare
} from 'lucide-vue-next'
import AppShell from '@/components/AppShell.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusPill from '@/components/StatusPill.vue'
import JsonViewer from '@/components/JsonViewer.vue'
import EmptyState from '@/components/EmptyState.vue'
import { approvalsApi } from '@/api/endpoints'
import { useToastStore } from '@/stores/toast'
import type { ApprovalRequestDto, ApprovalStatus, ApprovalType } from '@/types/api'
import {
  APPROVAL_TYPE_LABELS,
  DOCUMENT_TYPE_SHORT,
  formatDateTime,
  formatTimeShort,
  shortId
} from '@/utils/format'

const route = useRoute()
const router = useRouter()
const toast = useToastStore()

const approvals = ref<ApprovalRequestDto[]>([])
const totalElements = ref(0)
const loading = ref(true)
const selectedId = ref<string | null>(typeof route.query.id === 'string' ? route.query.id : null)

const filters = reactive<{
  status: ApprovalStatus | ''
  type: ApprovalType | ''
}>({
  status: 'PENDING',
  type: ''
})

// Decision form state for selected approval
const comment = ref('')
const editedSubject = ref('')
const editedContent = ref('')
const deciding = ref(false)

const selectedApproval = computed(
  () => approvals.value.find((a) => a.id === selectedId.value) || approvals.value[0] || null
)

function syncEditorFromSelection(item: ApprovalRequestDto | null) {
  if (!item) return
  comment.value = ''
  editedSubject.value = item.notificationSubject || ''
  editedContent.value = item.notificationContent || ''
}

watch(selectedApproval, (item) => {
  syncEditorFromSelection(item)
})

async function loadApprovals() {
  loading.value = true
  try {
    const res = await approvalsApi.list({
      status: filters.status || undefined,
      type: filters.type || undefined,
      page: 0,
      size: 50
    })
    approvals.value = res.items
    totalElements.value = res.totalElements

    if (selectedId.value && !res.items.some((i) => i.id === selectedId.value)) {
      selectedId.value = res.items[0]?.id || null
    } else if (!selectedId.value && res.items.length > 0) {
      selectedId.value = res.items[0].id
    }
    syncEditorFromSelection(selectedApproval.value)
  } catch (err) {
    toast.error('加载审批队列失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    loading.value = false
  }
}

async function handleApprove() {
  const item = selectedApproval.value
  if (!item) return
  deciding.value = true
  try {
    const res = await approvalsApi.approve(item.id, {
      comment: comment.value.trim() || '核对无误，同意批准执行',
      editedNotificationSubject:
        item.type === 'SEND_CLIENT_NOTIFICATION' ? editedSubject.value : undefined,
      editedNotificationContent:
        item.type === 'SEND_CLIENT_NOTIFICATION' ? editedContent.value : undefined
    })
    toast.success('审批已批准并触发后续流程', res.message || `任务当前状态：${res.taskState || '已更新'}`)
    await loadApprovals()
  } catch (err) {
    toast.error('批准操作失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    deciding.value = false
  }
}

async function handleReject() {
  const item = selectedApproval.value
  if (!item) return
  if (!comment.value.trim()) {
    toast.warning('请在意见栏填写拒绝原因')
    return
  }
  deciding.value = true
  try {
    const res = await approvalsApi.reject(item.id, {
      comment: comment.value.trim()
    })
    toast.warning('已拒绝该审批单', res.message || `任务状态切换为 ${res.taskState || 'APPROVAL_REJECTED'}`)
    await loadApprovals()
  } catch (err) {
    toast.error('拒绝操作失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    deciding.value = false
  }
}

onMounted(loadApprovals)
</script>

<template>
  <AppShell>
    <PageHeader
      title="人工审批中心 (HITL Approval Center)"
      subtitle="强制审批门禁：客户通知发送、资料齐备结案、客户档案变更及任务状态覆盖均须经此审核"
      :badge="`${totalElements} 条记录`"
    >
      <template #actions>
        <button
          type="button"
          class="inline-flex items-center gap-1.5 rounded-xl border border-slate-200 bg-white px-3.5 py-2 text-xs font-semibold text-slate-700 hover:bg-slate-50"
          @click="loadApprovals"
        >
          <RefreshCw class="h-3.5 w-3.5" :class="{ 'animate-spin': loading }" />
          刷新队列
        </button>
      </template>
    </PageHeader>

    <!-- Filters Bar -->
    <div class="mb-5 flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-slate-200 bg-white p-3.5 shadow-subtle">
      <div class="flex flex-wrap items-center gap-1.5">
        <button
          v-for="tab in [
            { value: 'PENDING', label: '待审批 (Pending)' },
            { value: 'APPROVED', label: '已批准 (Approved)' },
            { value: 'REJECTED', label: '已拒绝 (Rejected)' },
            { value: '', label: '全部记录' }
          ]"
          :key="tab.value"
          type="button"
          class="rounded-xl px-3.5 py-1.5 text-xs font-semibold transition"
          :class="
            filters.status === tab.value
              ? 'bg-slate-900 text-white shadow-sm'
              : 'text-slate-600 hover:bg-slate-100'
          "
          @click="filters.status = tab.value as ApprovalStatus | ''; loadApprovals()"
        >
          {{ tab.label }}
        </button>
      </div>

      <select
        v-model="filters.type"
        class="rounded-xl border border-slate-200 bg-white px-3 py-1.5 text-xs font-medium text-slate-700"
        @change="loadApprovals"
      >
        <option value="">全部审批类型</option>
        <option value="SEND_CLIENT_NOTIFICATION">发送客户催交通知 (SEND_CLIENT_NOTIFICATION)</option>
        <option value="FINAL_COMPLETION">资料齐备结案确认 (FINAL_COMPLETION)</option>
        <option value="CUSTOMER_PROFILE_UPDATE">客户敏感档案变更 (CUSTOMER_PROFILE_UPDATE)</option>
        <option value="TASK_STATUS_OVERRIDE">人工修改任务状态 (TASK_STATUS_OVERRIDE)</option>
      </select>
    </div>

    <!-- Split Master-Detail View -->
    <div v-if="loading" class="rounded-2xl border border-slate-200 bg-white p-12 text-center text-xs text-slate-500">
      正在加载审批队列...
    </div>

    <div v-else-if="approvals.length > 0" class="grid gap-5 lg:grid-cols-12">
      <!-- Master List -->
      <div class="space-y-2.5 lg:col-span-4">
        <button
          v-for="item in approvals"
          :key="item.id"
          type="button"
          class="w-full rounded-2xl border p-4 text-left transition"
          :class="
            selectedApproval?.id === item.id
              ? 'border-indigo-500 bg-indigo-50/40 shadow-card ring-1 ring-indigo-500/30'
              : 'border-slate-200 bg-white hover:border-slate-300 hover:bg-slate-50/70'
          "
          @click="selectedId = item.id"
        >
          <div class="flex items-center justify-between gap-2">
            <StatusPill :status="item.status" kind="approval" size="xs" />
            <span class="tabular-nums-mono text-[10px] text-slate-400">{{ formatTimeShort(item.createdAt) }}</span>
          </div>
          <p class="mt-2 line-clamp-2 text-xs font-bold text-slate-900">{{ item.title }}</p>
          <p class="mt-1 text-[11px] font-medium text-indigo-700">
            {{ APPROVAL_TYPE_LABELS[item.type]?.zh || item.type }}
          </p>
          <div class="mt-2 flex items-center justify-between text-[11px] text-slate-500">
            <span class="truncate">{{ item.customerName || '系统工作流' }}</span>
            <span v-if="item.billingPeriod" class="tabular-nums-mono shrink-0">{{ item.billingPeriod }}</span>
          </div>
        </button>
      </div>

      <!-- Detail Pane -->
      <div v-if="selectedApproval" class="rounded-2xl border border-slate-200 bg-white p-6 shadow-subtle lg:col-span-8">
        <!-- Detail Header -->
        <div class="flex flex-wrap items-start justify-between gap-3 border-b border-slate-100 pb-4">
          <div>
            <div class="flex flex-wrap items-center gap-2">
              <StatusPill :status="selectedApproval.status" kind="approval" show-code />
              <span class="rounded-md bg-slate-100 px-2 py-0.5 text-xs font-semibold text-slate-700">
                {{ APPROVAL_TYPE_LABELS[selectedApproval.type]?.zh || selectedApproval.type }}
              </span>
            </div>
            <h2 class="mt-2 text-lg font-bold text-slate-900">{{ selectedApproval.title }}</h2>
            <p class="mt-1 text-xs text-slate-500">
              {{ APPROVAL_TYPE_LABELS[selectedApproval.type]?.desc }}
            </p>
          </div>
          <button
            v-if="selectedApproval.taskId"
            type="button"
            class="inline-flex items-center gap-1.5 rounded-xl border border-slate-200 bg-white px-3 py-1.5 text-xs font-semibold text-indigo-700 hover:bg-indigo-50"
            @click="router.push(`/tasks/${selectedApproval.taskId}`)"
          >
            查看工作流执行详情 <ExternalLink class="h-3.5 w-3.5" />
          </button>
        </div>

        <!-- Metadata Grid -->
        <div class="mt-4 grid grid-cols-2 gap-3 rounded-xl bg-slate-50 p-3.5 text-xs sm:grid-cols-4">
          <div>
            <span class="text-[11px] text-slate-400">审批单 ID</span>
            <p class="tabular-nums-mono mt-0.5 font-semibold text-slate-800">{{ shortId(selectedApproval.id, 10) }}</p>
          </div>
          <div>
            <span class="text-[11px] text-slate-400">客户 / 账期</span>
            <p class="mt-0.5 font-semibold text-slate-900">
              {{ selectedApproval.customerName || '—' }}
              <span v-if="selectedApproval.billingPeriod" class="tabular-nums-mono font-normal text-slate-500">
                ({{ selectedApproval.billingPeriod }})
              </span>
            </p>
          </div>
          <div>
            <span class="text-[11px] text-slate-400">发起人</span>
            <p class="tabular-nums-mono mt-0.5 text-slate-800">{{ selectedApproval.requestedBy || 'system-workflow' }}</p>
          </div>
          <div>
            <span class="text-[11px] text-slate-400">发起时间</span>
            <p class="tabular-nums-mono mt-0.5 text-[11px] text-slate-700">{{ formatDateTime(selectedApproval.createdAt) }}</p>
          </div>
        </div>

        <!-- Agent Findings Summary -->
        <div v-if="selectedApproval.summary" class="mt-4 rounded-xl border border-indigo-100 bg-indigo-50/40 p-3.5 text-xs text-slate-800">
          <p class="font-semibold text-indigo-950">Agent 核查摘要</p>
          <p class="mt-1 leading-relaxed">{{ selectedApproval.summary }}</p>
        </div>

        <!-- Missing Documents Findings -->
        <div v-if="selectedApproval.missingReport" class="mt-4 rounded-xl border border-slate-200 p-4">
          <div class="flex items-center justify-between">
            <span class="inline-flex items-center gap-1.5 text-xs font-semibold text-slate-900">
              <FileWarning class="h-4 w-4 text-amber-600" />
              完整性核查明细 ({{ selectedApproval.missingReport.satisfiedTotal }}/{{ selectedApproval.missingReport.requiredTotal }})
            </span>
          </div>
          <div v-if="selectedApproval.missingReport.missingItems.length > 0" class="mt-3 space-y-2">
            <div
              v-for="m in selectedApproval.missingReport.missingItems"
              :key="m.documentType"
              class="flex items-center justify-between rounded-lg bg-rose-50/70 px-3 py-2 text-xs text-rose-900"
            >
              <span><strong>{{ DOCUMENT_TYPE_SHORT[m.documentType] || m.documentType }}</strong>：{{ m.reason }}</span>
              <span class="tabular-nums-mono font-semibold">{{ m.validCount }}/{{ m.requiredCount }}</span>
            </div>
          </div>
          <p v-else class="mt-2 text-xs font-medium text-emerald-700">✓ 所有必需资料均已核验齐备。</p>
        </div>

        <!-- Editable Proposed Client Notification -->
        <div v-if="selectedApproval.type === 'SEND_CLIENT_NOTIFICATION'" class="mt-4 rounded-xl border border-slate-200 bg-slate-50/50 p-4">
          <div class="mb-3 flex flex-wrap items-center justify-between gap-2">
            <span class="inline-flex items-center gap-1.5 text-xs font-bold text-slate-900">
              <Mail class="h-4 w-4 text-indigo-600" />
              拟发送客户催交通知（批准前可直接编辑内容）
            </span>
            <span class="rounded-full bg-amber-100 px-2.5 py-0.5 text-[11px] font-semibold text-amber-900 ring-1 ring-amber-600/20">
              Demo Adapter · 仅保存至系统，不会发送真实外部邮件
            </span>
          </div>
          <div class="space-y-2.5">
            <div>
              <label class="mb-1 block text-[11px] font-semibold text-slate-600">通知主题</label>
              <input
                v-model="editedSubject"
                :disabled="selectedApproval.status !== 'PENDING'"
                type="text"
                class="w-full rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs font-semibold text-slate-900 disabled:bg-slate-100"
              />
            </div>
            <div>
              <label class="mb-1 block text-[11px] font-semibold text-slate-600">通知正文</label>
              <textarea
                v-model="editedContent"
                :disabled="selectedApproval.status !== 'PENDING'"
                rows="6"
                class="w-full rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs leading-relaxed text-slate-700 disabled:bg-slate-100"
              />
            </div>
          </div>
        </div>

        <!-- Proposed Payload Diff (for CUSTOMER_PROFILE_UPDATE / TASK_STATUS_OVERRIDE) -->
        <div v-if="selectedApproval.proposedPayload || selectedApproval.currentPayload" class="mt-4 space-y-3">
          <div class="flex items-center gap-1.5 text-xs font-bold text-slate-900">
            <GitCompare class="h-4 w-4 text-indigo-600" />
            变更内容对比 (Current vs Proposed Payload)
          </div>
          <div class="grid gap-3 md:grid-cols-2">
            <JsonViewer v-if="selectedApproval.currentPayload" title="变更前 (Current)" :data="selectedApproval.currentPayload" max-height="210px" />
            <JsonViewer v-if="selectedApproval.proposedPayload" title="拟变更内容 (Proposed)" :data="selectedApproval.proposedPayload" max-height="210px" />
          </div>
        </div>

        <!-- Decision Controls (when PENDING) -->
        <div v-if="selectedApproval.status === 'PENDING'" class="mt-6 rounded-xl border border-amber-200 bg-amber-50/50 p-4">
          <label class="mb-1.5 block text-xs font-semibold text-slate-800">审批意见 (Approve / Reject Comment)</label>
          <textarea
            v-model="comment"
            rows="2"
            placeholder="请输入审核意见（拒绝时必填）..."
            class="w-full rounded-xl border border-slate-200 bg-white px-3.5 py-2 text-xs outline-none focus:border-indigo-500"
          />
          <div class="mt-3.5 flex flex-wrap items-center justify-end gap-2.5">
            <button
              type="button"
              :disabled="deciding"
              class="inline-flex items-center gap-1.5 rounded-xl border border-rose-300 bg-white px-4 py-2 text-xs font-semibold text-rose-700 transition hover:bg-rose-50 disabled:opacity-60"
              @click="handleReject"
            >
              <XCircle class="h-4 w-4" />
              拒绝 (Reject)
            </button>
            <button
              type="button"
              :disabled="deciding"
              class="inline-flex items-center gap-1.5 rounded-xl bg-emerald-600 px-5 py-2 text-xs font-semibold text-white shadow-sm transition hover:bg-emerald-700 disabled:opacity-60"
              @click="handleApprove"
            >
              <CheckCircle2 class="h-4 w-4" />
              {{ deciding ? '提交审批中...' : '确认批准并继续执行 (Approve)' }}
            </button>
          </div>
        </div>

        <!-- Already Decided Record -->
        <div v-else class="mt-6 rounded-xl border border-slate-200 bg-slate-50 p-4 text-xs">
          <div class="flex items-center gap-2 font-semibold text-slate-900">
            <ShieldCheck class="h-4 w-4 text-indigo-600" />
            历史审批结论
          </div>
          <p class="mt-1.5 text-slate-600">
            审批人：<strong class="text-slate-900">{{ selectedApproval.decidedBy || '—' }}</strong> ·
            审批时间：<span class="tabular-nums-mono">{{ formatDateTime(selectedApproval.decidedAt) }}</span>
          </p>
          <p class="mt-1 text-slate-700">审批备注：{{ selectedApproval.decisionComment || '无' }}</p>
        </div>
      </div>
    </div>

    <EmptyState
      v-else
      title="当前筛选条件下暂无审批单"
      description="可切换状态标签查看历史记录，或在仪表盘触发一次 Demo 工作流生成新的待审批任务"
    />
  </AppShell>
</template>
