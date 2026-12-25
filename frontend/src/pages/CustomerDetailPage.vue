<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  ArrowLeft,
  Play,
  Save,
  Plus,
  Trash2,
  Mail,
  Phone,
  User,
  FileText,
  GitBranch,
  ShieldCheck
} from 'lucide-vue-next'
import AppShell from '@/components/AppShell.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusPill from '@/components/StatusPill.vue'
import EmptyState from '@/components/EmptyState.vue'
import { customersApi, tasksApi } from '@/api/endpoints'
import { useAuthStore } from '@/stores/auth'
import { useToastStore } from '@/stores/toast'
import type { CustomerDetailDto, CustomerRequirementDto, DocumentType } from '@/types/api'
import {
  DOCUMENT_TYPE_LABELS,
  DOCUMENT_TYPE_SHORT,
  formatBytes,
  formatTimeShort,
  shortId
} from '@/utils/format'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const toast = useToastStore()

const customer = ref<CustomerDetailDto | null>(null)
const loading = ref(true)
const editableReqs = ref<Omit<CustomerRequirementDto, 'id'>[]>([])
const requireApprovalOnSave = ref(false)
const savingReqs = ref(false)
const startingTask = ref(false)
const billingPeriod = ref('2026-12')

const availableDocTypes: DocumentType[] = [
  'BANK_STATEMENT',
  'INVOICE',
  'SALES_RECORD',
  'PURCHASE_RECORD',
  'PAYROLL',
  'CONTRACT',
  'OTHER'
]

async function loadDetail() {
  const id = String(route.params.id)
  loading.value = true
  try {
    const data = await customersApi.get(id)
    customer.value = data
    editableReqs.value = data.requirements.map((r) => ({
      documentType: r.documentType,
      required: r.required,
      minCount: r.minCount,
      description: r.description || ''
    }))
  } catch (err) {
    toast.error('加载客户详情失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    loading.value = false
  }
}

function addRequirementRow() {
  const used = new Set(editableReqs.value.map((r) => r.documentType))
  const next = availableDocTypes.find((dt) => !used.has(dt)) || 'OTHER'
  editableReqs.value.push({
    documentType: next,
    required: true,
    minCount: 1,
    description: `${DOCUMENT_TYPE_SHORT[next] || next}月度必需凭证`
  })
}

function removeRequirementRow(index: number) {
  editableReqs.value.splice(index, 1)
}

async function saveRequirements() {
  if (!customer.value) return
  savingReqs.value = true
  try {
    const res = await customersApi.updateRequirements(customer.value.id, {
      requireApproval: requireApprovalOnSave.value,
      requirements: editableReqs.value
    })
    if (res.approvalRequired) {
      toast.warning('清单变更已提交人工审批', res.message || '请在人工审批中心批准后生效')
    } else {
      toast.success('必需资料清单已保存', res.message)
      await loadDetail()
    }
  } catch (err) {
    toast.error('保存清单失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    savingReqs.value = false
  }
}

async function startMonthlyTask() {
  if (!customer.value) return
  startingTask.value = true
  try {
    const task = await tasksApi.create({
      customerId: customer.value.id,
      billingPeriod: billingPeriod.value.trim() || '2026-12',
      title: `${customer.value.name} ${billingPeriod.value.trim() || '2026-12'} 资料核查`,
      autoStart: true
    })
    toast.success('已发起月度资料核查工作流', `当前状态：${task.currentState}`)
    router.push(`/tasks/${task.id}`)
  } catch (err) {
    toast.error('发起任务失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    startingTask.value = false
  }
}

onMounted(loadDetail)
</script>

<template>
  <AppShell>
    <div class="mb-4">
      <button
        type="button"
        class="inline-flex items-center gap-1.5 text-xs font-medium text-slate-500 transition hover:text-slate-900"
        @click="router.push('/customers')"
      >
        <ArrowLeft class="h-3.5 w-3.5" /> 返回客户列表
      </button>
    </div>

    <div v-if="loading" class="rounded-2xl border border-slate-200 bg-white p-12 text-center text-xs text-slate-500">
      正在加载客户档案详情...
    </div>

    <template v-else-if="customer">
      <PageHeader
        :title="customer.name"
        :subtitle="`${customer.code} · ${customer.industry} · ${customer.taxpayerType === 'GENERAL_TAXPAYER' ? '一般纳税人' : '小规模纳税人'}`"
        :badge="customer.status"
      >
        <template #actions>
          <div class="flex items-center gap-2">
            <input
              v-model="billingPeriod"
              type="text"
              placeholder="YYYY-MM"
              class="tabular-nums-mono w-28 rounded-xl border border-slate-200 bg-white px-3 py-2 text-xs font-medium text-slate-800"
            />
            <button
              type="button"
              :disabled="startingTask"
              class="inline-flex items-center gap-1.5 rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white shadow-card transition hover:bg-indigo-700 disabled:opacity-60"
              @click="startMonthlyTask"
            >
              <Play class="h-3.5 w-3.5" />
              {{ startingTask ? '正在发起...' : '发起本月资料核查任务' }}
            </button>
          </div>
        </template>
      </PageHeader>

      <div class="grid gap-6 lg:grid-cols-12">
        <!-- Client Profile Card -->
        <div class="rounded-2xl border border-slate-200 bg-white p-5 shadow-subtle lg:col-span-4">
          <h2 class="text-sm font-semibold text-slate-900">客户基础信息</h2>
          <dl class="mt-4 space-y-3 text-xs">
            <div class="flex items-center justify-between border-b border-slate-100 pb-2.5">
              <dt class="text-slate-500">客户编码</dt>
              <dd class="tabular-nums-mono font-semibold text-slate-900">{{ customer.code }}</dd>
            </div>
            <div class="flex items-center justify-between border-b border-slate-100 pb-2.5">
              <dt class="text-slate-500">纳税人资格</dt>
              <dd class="font-medium text-indigo-700">
                {{ customer.taxpayerType === 'GENERAL_TAXPAYER' ? '一般纳税人' : '小规模纳税人' }}
              </dd>
            </div>
            <div class="flex items-center justify-between border-b border-slate-100 pb-2.5">
              <dt class="flex items-center gap-1.5 text-slate-500"><User class="h-3.5 w-3.5" /> 财务联系人</dt>
              <dd class="font-medium text-slate-900">{{ customer.contactName }}</dd>
            </div>
            <div class="flex items-center justify-between border-b border-slate-100 pb-2.5">
              <dt class="flex items-center gap-1.5 text-slate-500"><Mail class="h-3.5 w-3.5" /> 联系邮箱</dt>
              <dd class="tabular-nums-mono text-slate-800">{{ customer.contactEmail }}</dd>
            </div>
            <div class="flex items-center justify-between border-b border-slate-100 pb-2.5">
              <dt class="flex items-center gap-1.5 text-slate-500"><Phone class="h-3.5 w-3.5" /> 联系电话</dt>
              <dd class="tabular-nums-mono text-slate-800">{{ customer.contactPhone }}</dd>
            </div>
            <div>
              <dt class="text-slate-500">备注说明</dt>
              <dd class="mt-1 rounded-xl bg-slate-50 p-3 leading-relaxed text-slate-700">
                {{ customer.notes || '无备注' }}
              </dd>
            </div>
          </dl>
        </div>

        <!-- Monthly Required Document Checklist Editor -->
        <div class="rounded-2xl border border-slate-200 bg-white p-5 shadow-subtle lg:col-span-8">
          <div class="flex flex-wrap items-center justify-between gap-2">
            <div>
              <h2 class="text-sm font-semibold text-slate-900">月度必需资料清单编辑器 (Monthly Checklist)</h2>
              <p class="mt-0.5 text-xs text-slate-500">工作流将在 `VALIDATE_COMPLETENESS` 阶段严格按此清单核查客户上传资料</p>
            </div>
            <button
              v-if="auth.hasRole('ADMIN', 'OPERATOR')"
              type="button"
              class="inline-flex items-center gap-1 rounded-lg border border-slate-200 px-3 py-1.5 text-xs font-semibold text-slate-700 hover:bg-slate-50"
              @click="addRequirementRow"
            >
              <Plus class="h-3.5 w-3.5" /> 添加项
            </button>
          </div>

          <div class="mt-4 space-y-2.5">
            <div
              v-for="(req, idx) in editableReqs"
              :key="idx"
              class="grid items-center gap-2.5 rounded-xl border border-slate-200 bg-slate-50/50 p-3 sm:grid-cols-12"
            >
              <div class="sm:col-span-4">
                <select
                  v-model="req.documentType"
                  class="w-full rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs font-medium text-slate-800"
                >
                  <option v-for="dt in availableDocTypes" :key="dt" :value="dt">
                    {{ DOCUMENT_TYPE_LABELS[dt] }}
                  </option>
                </select>
              </div>
              <div class="sm:col-span-4">
                <input
                  v-model="req.description"
                  type="text"
                  placeholder="资料要求说明"
                  class="w-full rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs"
                />
              </div>
              <div class="flex items-center gap-2 sm:col-span-2">
                <span class="text-[11px] text-slate-500">最少</span>
                <input
                  v-model.number="req.minCount"
                  type="number"
                  min="1"
                  max="20"
                  class="tabular-nums-mono w-14 rounded-lg border border-slate-200 bg-white px-2 py-1.5 text-xs"
                />
                <span class="text-[11px] text-slate-500">份</span>
              </div>
              <div class="flex items-center justify-between gap-2 sm:col-span-2 sm:justify-end">
                <label class="inline-flex items-center gap-1 text-xs text-slate-700 cursor-pointer">
                  <input v-model="req.required" type="checkbox" class="rounded border-slate-300 text-indigo-600" />
                  必需
                </label>
                <button
                  v-if="auth.hasRole('ADMIN', 'OPERATOR')"
                  type="button"
                  class="rounded-lg p-1.5 text-slate-400 hover:bg-rose-50 hover:text-rose-600"
                  @click="removeRequirementRow(idx)"
                >
                  <Trash2 class="h-3.5 w-3.5" />
                </button>
              </div>
            </div>
          </div>

          <div
            v-if="auth.hasRole('ADMIN', 'OPERATOR')"
            class="mt-4 flex flex-wrap items-center justify-between gap-3 border-t border-slate-100 pt-4"
          >
            <label class="inline-flex items-center gap-2 text-xs text-slate-600 cursor-pointer">
              <input v-model="requireApprovalOnSave" type="checkbox" class="rounded border-slate-300 text-indigo-600" />
              <ShieldCheck class="h-3.5 w-3.5 text-amber-600" />
              通过人工审批门禁提交清单变更
            </label>
            <button
              type="button"
              :disabled="savingReqs"
              class="inline-flex items-center gap-1.5 rounded-xl bg-slate-900 px-4 py-2 text-xs font-semibold text-white transition hover:bg-indigo-600 disabled:opacity-60"
              @click="saveRequirements"
            >
              <Save class="h-3.5 w-3.5" />
              {{ savingReqs ? '保存中...' : '保存必需清单' }}
            </button>
          </div>
        </div>
      </div>

      <!-- Uploaded Documents & Task History -->
      <div class="mt-6 grid gap-6 lg:grid-cols-12">
        <div class="rounded-2xl border border-slate-200 bg-white shadow-subtle lg:col-span-6 overflow-hidden">
          <div class="flex items-center justify-between border-b border-slate-100 px-5 py-3.5">
            <div class="flex items-center gap-2">
              <FileText class="h-4 w-4 text-indigo-500" />
              <h3 class="text-sm font-semibold text-slate-900">客户已上传资料 ({{ customer.recentDocuments.length }})</h3>
            </div>
            <button
              type="button"
              class="text-xs font-semibold text-indigo-600 hover:text-indigo-800"
              @click="router.push(`/documents?customerId=${customer.id}`)"
            >
              前往资料中心上传 →
            </button>
          </div>
          <div v-if="customer.recentDocuments.length > 0" class="divide-y divide-slate-100">
            <div v-for="doc in customer.recentDocuments" :key="doc.id" class="flex items-center justify-between gap-3 px-5 py-3 text-xs">
              <div class="min-w-0">
                <p class="truncate font-semibold text-slate-900">{{ doc.originalFileName }}</p>
                <p class="mt-0.5 text-[11px] text-slate-500">
                  {{ DOCUMENT_TYPE_SHORT[doc.documentType] || doc.documentType }} · 账期 {{ doc.billingPeriod }} · {{ formatBytes(doc.fileSizeBytes) }}
                </p>
              </div>
              <StatusPill :status="doc.status" kind="document" size="xs" />
            </div>
          </div>
          <div v-else class="p-6">
            <EmptyState title="暂无已上传资料" description="可前往资料中心为该客户上传月度凭证文件" />
          </div>
        </div>

        <div class="rounded-2xl border border-slate-200 bg-white shadow-subtle lg:col-span-6 overflow-hidden">
          <div class="flex items-center justify-between border-b border-slate-100 px-5 py-3.5">
            <div class="flex items-center gap-2">
              <GitBranch class="h-4 w-4 text-indigo-500" />
              <h3 class="text-sm font-semibold text-slate-900">工作流任务历史 ({{ customer.taskHistory.length }})</h3>
            </div>
          </div>
          <div v-if="customer.taskHistory.length > 0" class="divide-y divide-slate-100">
            <div
              v-for="t in customer.taskHistory"
              :key="t.id"
              class="flex cursor-pointer items-center justify-between gap-3 px-5 py-3 text-xs transition hover:bg-slate-50"
              @click="router.push(`/tasks/${t.id}`)"
            >
              <div class="min-w-0">
                <p class="truncate font-semibold text-slate-900">{{ t.title }}</p>
                <p class="tabular-nums-mono mt-0.5 text-[11px] text-slate-400">
                  {{ shortId(t.id, 10) }} · {{ t.billingPeriod }} · {{ formatTimeShort(t.updatedAt) }}
                </p>
              </div>
              <StatusPill :status="t.currentState" kind="workflow" size="xs" />
            </div>
          </div>
          <div v-else class="p-6">
            <EmptyState title="暂无任务历史" description="点击右上角按钮即可发起本月资料核查工作流" />
          </div>
        </div>
      </div>
    </template>
  </AppShell>
</template>
