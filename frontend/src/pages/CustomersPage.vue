<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Search, Plus, Edit3, Eye, ShieldAlert, Mail, Phone, User } from 'lucide-vue-next'
import AppShell from '@/components/AppShell.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusPill from '@/components/StatusPill.vue'
import ModalDialog from '@/components/ModalDialog.vue'
import EmptyState from '@/components/EmptyState.vue'
import { customersApi } from '@/api/endpoints'
import { useAuthStore } from '@/stores/auth'
import { useToastStore } from '@/stores/toast'
import type { CustomerStatus, CustomerSummaryDto, DocumentType, TaxpayerType } from '@/types/api'

const router = useRouter()
const auth = useAuthStore()
const toast = useToastStore()

const customers = ref<CustomerSummaryDto[]>([])
const totalElements = ref(0)
const loading = ref(true)

const filters = reactive<{
  search: string
  status: CustomerStatus | ''
  taxpayerType: TaxpayerType | ''
}>({
  search: '',
  status: '',
  taxpayerType: ''
})

// Create Modal
const createOpen = ref(false)
const creating = ref(false)
const createForm = reactive({
  code: '',
  name: '',
  taxpayerType: 'GENERAL_TAXPAYER' as TaxpayerType,
  industry: '',
  contactName: '',
  contactEmail: '',
  contactPhone: '',
  notes: '',
  defaultTypes: ['BANK_STATEMENT', 'INVOICE', 'SALES_RECORD', 'PAYROLL'] as DocumentType[]
})

// Edit Modal
const editOpen = ref(false)
const editingId = ref<string | null>(null)
const savingEdit = ref(false)
const editForm = reactive({
  name: '',
  taxpayerType: 'GENERAL_TAXPAYER' as TaxpayerType,
  industry: '',
  contactName: '',
  contactEmail: '',
  contactPhone: '',
  status: 'ACTIVE' as CustomerStatus,
  notes: '',
  requireApproval: true
})

const allDocTypes: { value: DocumentType; label: string }[] = [
  { value: 'BANK_STATEMENT', label: '银行流水' },
  { value: 'INVOICE', label: '发票凭证' },
  { value: 'SALES_RECORD', label: '销售明细' },
  { value: 'PURCHASE_RECORD', label: '采购明细' },
  { value: 'PAYROLL', label: '工资表' },
  { value: 'CONTRACT', label: '业务合同' },
  { value: 'OTHER', label: '其他资料' }
]

async function loadCustomers() {
  loading.value = true
  try {
    const res = await customersApi.list({
      search: filters.search || undefined,
      status: filters.status || undefined,
      taxpayerType: filters.taxpayerType || undefined,
      page: 0,
      size: 50
    })
    customers.value = res.items
    totalElements.value = res.totalElements
  } catch (err) {
    toast.error('加载客户列表失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    loading.value = false
  }
}

function openCreate() {
  Object.assign(createForm, {
    code: `CLIENT-${String.fromCharCode(70 + (totalElements.value % 15))}`,
    name: '',
    taxpayerType: 'GENERAL_TAXPAYER' as TaxpayerType,
    industry: '',
    contactName: '',
    contactEmail: '',
    contactPhone: '',
    notes: '',
    defaultTypes: ['BANK_STATEMENT', 'INVOICE', 'SALES_RECORD', 'PAYROLL'] as DocumentType[]
  })
  createOpen.value = true
}

function toggleCreateDocType(docType: DocumentType) {
  const idx = createForm.defaultTypes.indexOf(docType)
  if (idx >= 0) createForm.defaultTypes.splice(idx, 1)
  else createForm.defaultTypes.push(docType)
}

async function submitCreate() {
  if (!createForm.code.trim() || !createForm.name.trim()) {
    toast.warning('请填写客户编码和公司名称')
    return
  }
  creating.value = true
  try {
    const created = await customersApi.create({
      code: createForm.code.trim(),
      name: createForm.name.trim(),
      taxpayerType: createForm.taxpayerType,
      industry: createForm.industry.trim() || '综合服务',
      contactName: createForm.contactName.trim() || '财务联系人',
      contactEmail: createForm.contactEmail.trim() || 'finance@client.example',
      contactPhone: createForm.contactPhone.trim() || '13800138000',
      notes: createForm.notes.trim(),
      requirements: createForm.defaultTypes.map((dt) => ({
        documentType: dt,
        required: true,
        minCount: 1,
        description: `月度必需资料：${dt}`
      }))
    })
    toast.success('新增客户成功', `${created.name} (${created.code}) 已建档`)
    createOpen.value = false
    await loadCustomers()
  } catch (err) {
    toast.error('创建客户失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    creating.value = false
  }
}

function openEdit(c: CustomerSummaryDto) {
  editingId.value = c.id
  Object.assign(editForm, {
    name: c.name,
    taxpayerType: c.taxpayerType,
    industry: c.industry,
    contactName: c.contactName,
    contactEmail: c.contactEmail,
    contactPhone: c.contactPhone,
    status: c.status,
    notes: c.notes || '',
    requireApproval: true
  })
  editOpen.value = true
}

async function submitEdit() {
  if (!editingId.value) return
  savingEdit.value = true
  try {
    const res = await customersApi.update(editingId.value, {
      name: editForm.name.trim(),
      taxpayerType: editForm.taxpayerType,
      industry: editForm.industry.trim(),
      contactName: editForm.contactName.trim(),
      contactEmail: editForm.contactEmail.trim(),
      contactPhone: editForm.contactPhone.trim(),
      status: editForm.status,
      notes: editForm.notes.trim(),
      requireApproval: editForm.requireApproval
    })
    editOpen.value = false
    if (res.approvalRequired) {
      toast.warning(
        '客户档案变更已提交人工审批',
        res.message || '根据 HITL 策略，敏感档案修改须在审批中心批准后生效'
      )
    } else {
      toast.success('客户档案已更新', res.message)
      await loadCustomers()
    }
  } catch (err) {
    toast.error('更新客户档案失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    savingEdit.value = false
  }
}

onMounted(loadCustomers)
</script>

<template>
  <AppShell>
    <PageHeader
      title="客户档案管理"
      subtitle="管理财税代理客户主体信息、纳税人类型、财务联系人与月度必需资料清单"
      :badge="`${totalElements} 家客户`"
    >
      <template #actions>
        <button
          v-if="auth.hasRole('ADMIN', 'OPERATOR')"
          type="button"
          class="inline-flex items-center gap-1.5 rounded-xl bg-slate-900 px-4 py-2 text-xs font-semibold text-white shadow-subtle transition hover:bg-indigo-600"
          @click="openCreate"
        >
          <Plus class="h-4 w-4" />
          新增客户档案
        </button>
      </template>
    </PageHeader>

    <!-- Filter Bar -->
    <div class="mb-5 flex flex-wrap items-center gap-3 rounded-2xl border border-slate-200 bg-white p-4 shadow-subtle">
      <div class="relative min-w-[240px] flex-1">
        <Search class="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
        <input
          v-model="filters.search"
          type="text"
          placeholder="搜索客户名称、编码或联系人..."
          class="w-full rounded-xl border border-slate-200 bg-slate-50/50 py-2 pl-9 pr-3 text-xs outline-none transition focus:border-indigo-500 focus:bg-white"
          @keyup.enter="loadCustomers"
        />
      </div>
      <select
        v-model="filters.taxpayerType"
        class="rounded-xl border border-slate-200 bg-white px-3 py-2 text-xs text-slate-700 outline-none focus:border-indigo-500"
        @change="loadCustomers"
      >
        <option value="">全部纳税人类型</option>
        <option value="GENERAL_TAXPAYER">一般纳税人</option>
        <option value="SMALL_SCALE_TAXPAYER">小规模纳税人</option>
      </select>
      <select
        v-model="filters.status"
        class="rounded-xl border border-slate-200 bg-white px-3 py-2 text-xs text-slate-700 outline-none focus:border-indigo-500"
        @change="loadCustomers"
      >
        <option value="">全部状态</option>
        <option value="ACTIVE">服务中 (ACTIVE)</option>
        <option value="INACTIVE">已停用 (INACTIVE)</option>
      </select>
      <button
        type="button"
        class="rounded-xl bg-slate-100 px-4 py-2 text-xs font-semibold text-slate-700 transition hover:bg-slate-200"
        @click="loadCustomers"
      >
        查询
      </button>
    </div>

    <!-- Customers Grid / Table -->
    <div v-if="loading" class="rounded-2xl border border-slate-200 bg-white p-10 text-center text-xs text-slate-500">
      正在加载客户档案...
    </div>

    <div v-else-if="customers.length > 0" class="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
      <div
        v-for="c in customers"
        :key="c.id"
        class="flex flex-col justify-between rounded-2xl border border-slate-200 bg-white p-5 shadow-subtle transition hover:border-indigo-200 hover:shadow-card"
      >
        <div>
          <div class="flex items-start justify-between gap-2">
            <div class="min-w-0">
              <div class="flex items-center gap-2">
                <span class="tabular-nums-mono rounded bg-slate-100 px-1.5 py-0.5 text-[11px] font-semibold text-slate-700">
                  {{ c.code }}
                </span>
                <span
                  class="rounded-full px-2 py-0.5 text-[11px] font-medium"
                  :class="
                    c.taxpayerType === 'GENERAL_TAXPAYER'
                      ? 'bg-indigo-50 text-indigo-700 ring-1 ring-inset ring-indigo-600/20'
                      : 'bg-sky-50 text-sky-700 ring-1 ring-inset ring-sky-600/20'
                  "
                >
                  {{ c.taxpayerType === 'GENERAL_TAXPAYER' ? '一般纳税人' : '小规模纳税人' }}
                </span>
              </div>
              <h3
                class="mt-2 cursor-pointer truncate text-base font-semibold text-slate-900 hover:text-indigo-600"
                @click="router.push(`/customers/${c.id}`)"
              >
                {{ c.name }}
              </h3>
              <p class="mt-0.5 text-xs text-slate-500">{{ c.industry }}</p>
            </div>
            <StatusPill :status="c.status" kind="generic" size="xs" />
          </div>

          <div class="mt-4 space-y-1.5 rounded-xl bg-slate-50 p-3 text-xs text-slate-600">
            <div class="flex items-center gap-2">
              <User class="h-3.5 w-3.5 text-slate-400" />
              <span>{{ c.contactName }}</span>
            </div>
            <div class="flex items-center gap-2">
              <Mail class="h-3.5 w-3.5 text-slate-400" />
              <span class="tabular-nums-mono truncate text-[11px]">{{ c.contactEmail }}</span>
            </div>
            <div class="flex items-center gap-2">
              <Phone class="h-3.5 w-3.5 text-slate-400" />
              <span class="tabular-nums-mono text-[11px]">{{ c.contactPhone }}</span>
            </div>
          </div>

          <div class="mt-4 flex items-center justify-between text-xs">
            <div class="flex items-center gap-3">
              <span class="text-slate-500">
                必需清单 <strong class="tabular-nums-mono text-slate-900">{{ c.requiredDocumentCount }}</strong> 项
              </span>
              <span class="text-slate-500">
                已上传 <strong class="tabular-nums-mono text-slate-900">{{ c.uploadedDocumentCount }}</strong> 份
              </span>
            </div>
            <StatusPill v-if="c.latestTaskState" :status="c.latestTaskState" kind="workflow" size="xs" />
            <span v-else class="text-[11px] text-slate-400">暂无任务</span>
          </div>
        </div>

        <div class="mt-4 flex items-center justify-end gap-2 border-t border-slate-100 pt-3.5">
          <button
            v-if="auth.hasRole('ADMIN', 'OPERATOR')"
            type="button"
            class="inline-flex items-center gap-1 rounded-lg border border-slate-200 px-3 py-1.5 text-xs font-medium text-slate-700 transition hover:bg-slate-50"
            @click="openEdit(c)"
          >
            <Edit3 class="h-3.5 w-3.5" />
            编辑档案
          </button>
          <button
            type="button"
            class="inline-flex items-center gap-1 rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-semibold text-white transition hover:bg-indigo-600"
            @click="router.push(`/customers/${c.id}`)"
          >
            <Eye class="h-3.5 w-3.5" />
            详情与清单
          </button>
        </div>
      </div>
    </div>

    <EmptyState
      v-else
      title="未找到匹配的客户"
      description="请调整搜索条件，或点击右上角新增客户档案"
    />

    <!-- Create Customer Modal -->
    <ModalDialog :open="createOpen" title="新增客户档案" subtitle="创建客户并初始化月度必需资料清单" max-width="xl" @close="createOpen = false">
      <div class="grid gap-4 sm:grid-cols-2">
        <div>
          <label class="mb-1 block text-xs font-semibold text-slate-700">客户编码 *</label>
          <input v-model="createForm.code" type="text" class="tabular-nums-mono w-full rounded-xl border border-slate-200 px-3 py-2 text-xs" />
        </div>
        <div>
          <label class="mb-1 block text-xs font-semibold text-slate-700">公司全称 *</label>
          <input v-model="createForm.name" type="text" placeholder="例如：明远新能源科技有限公司" class="w-full rounded-xl border border-slate-200 px-3 py-2 text-xs" />
        </div>
        <div>
          <label class="mb-1 block text-xs font-semibold text-slate-700">纳税人类型</label>
          <select v-model="createForm.taxpayerType" class="w-full rounded-xl border border-slate-200 px-3 py-2 text-xs">
            <option value="GENERAL_TAXPAYER">一般纳税人</option>
            <option value="SMALL_SCALE_TAXPAYER">小规模纳税人</option>
          </select>
        </div>
        <div>
          <label class="mb-1 block text-xs font-semibold text-slate-700">所属行业</label>
          <input v-model="createForm.industry" type="text" placeholder="例如：新能源设备制造" class="w-full rounded-xl border border-slate-200 px-3 py-2 text-xs" />
        </div>
        <div>
          <label class="mb-1 block text-xs font-semibold text-slate-700">联系人姓名</label>
          <input v-model="createForm.contactName" type="text" placeholder="例如：赵明" class="w-full rounded-xl border border-slate-200 px-3 py-2 text-xs" />
        </div>
        <div>
          <label class="mb-1 block text-xs font-semibold text-slate-700">联系手机</label>
          <input v-model="createForm.contactPhone" type="text" placeholder="13900139006" class="tabular-nums-mono w-full rounded-xl border border-slate-200 px-3 py-2 text-xs" />
        </div>
        <div class="sm:col-span-2">
          <label class="mb-1 block text-xs font-semibold text-slate-700">联系邮箱</label>
          <input v-model="createForm.contactEmail" type="email" placeholder="finance@company.example" class="tabular-nums-mono w-full rounded-xl border border-slate-200 px-3 py-2 text-xs" />
        </div>
        <div class="sm:col-span-2">
          <label class="mb-1.5 block text-xs font-semibold text-slate-700">初始月度必需资料清单</label>
          <div class="flex flex-wrap gap-2">
            <button
              v-for="dt in allDocTypes"
              :key="dt.value"
              type="button"
              class="rounded-lg border px-2.5 py-1.5 text-xs font-medium transition"
              :class="
                createForm.defaultTypes.includes(dt.value)
                  ? 'border-indigo-500 bg-indigo-50 text-indigo-700'
                  : 'border-slate-200 bg-white text-slate-600 hover:bg-slate-50'
              "
              @click="toggleCreateDocType(dt.value)"
            >
              {{ dt.label }}
            </button>
          </div>
        </div>
        <div class="sm:col-span-2">
          <label class="mb-1 block text-xs font-semibold text-slate-700">备注</label>
          <textarea v-model="createForm.notes" rows="2" class="w-full rounded-xl border border-slate-200 px-3 py-2 text-xs" />
        </div>
      </div>
      <template #footer>
        <button type="button" class="rounded-xl border border-slate-200 px-4 py-2 text-xs font-semibold text-slate-600 hover:bg-slate-100" @click="createOpen = false">
          取消
        </button>
        <button type="button" :disabled="creating" class="rounded-xl bg-slate-900 px-4 py-2 text-xs font-semibold text-white hover:bg-indigo-600 disabled:opacity-60" @click="submitCreate">
          {{ creating ? '创建中...' : '确认创建' }}
        </button>
      </template>
    </ModalDialog>

    <!-- Edit Customer Modal (with HITL approval gate notice) -->
    <ModalDialog :open="editOpen" title="编辑客户档案" subtitle="敏感客户档案修改受 HITL 审批门禁保护" max-width="xl" @close="editOpen = false">
      <div class="mb-4 flex items-start gap-2.5 rounded-xl border border-amber-200 bg-amber-50 p-3 text-xs text-amber-900">
        <ShieldAlert class="mt-0.5 h-4 w-4 shrink-0 text-amber-600" />
        <div>
          <p class="font-semibold">人工审批门禁保护 (CUSTOMER_PROFILE_UPDATE)</p>
          <p class="mt-0.5 text-[11px] leading-relaxed">
            开启审批门禁或以 <code class="tabular-nums-mono">OPERATOR</code> 身份修改客户档案时，系统将生成待审批变更单（HTTP 202），不会直接覆盖正式档案，须在「人工审批中心」批准后生效。
          </p>
        </div>
      </div>

      <div class="grid gap-4 sm:grid-cols-2">
        <div>
          <label class="mb-1 block text-xs font-semibold text-slate-700">公司全称</label>
          <input v-model="editForm.name" type="text" class="w-full rounded-xl border border-slate-200 px-3 py-2 text-xs" />
        </div>
        <div>
          <label class="mb-1 block text-xs font-semibold text-slate-700">纳税人类型</label>
          <select v-model="editForm.taxpayerType" class="w-full rounded-xl border border-slate-200 px-3 py-2 text-xs">
            <option value="GENERAL_TAXPAYER">一般纳税人</option>
            <option value="SMALL_SCALE_TAXPAYER">小规模纳税人</option>
          </select>
        </div>
        <div>
          <label class="mb-1 block text-xs font-semibold text-slate-700">所属行业</label>
          <input v-model="editForm.industry" type="text" class="w-full rounded-xl border border-slate-200 px-3 py-2 text-xs" />
        </div>
        <div>
          <label class="mb-1 block text-xs font-semibold text-slate-700">状态</label>
          <select v-model="editForm.status" class="w-full rounded-xl border border-slate-200 px-3 py-2 text-xs">
            <option value="ACTIVE">ACTIVE</option>
            <option value="INACTIVE">INACTIVE</option>
          </select>
        </div>
        <div>
          <label class="mb-1 block text-xs font-semibold text-slate-700">联系人</label>
          <input v-model="editForm.contactName" type="text" class="w-full rounded-xl border border-slate-200 px-3 py-2 text-xs" />
        </div>
        <div>
          <label class="mb-1 block text-xs font-semibold text-slate-700">联系电话</label>
          <input v-model="editForm.contactPhone" type="text" class="tabular-nums-mono w-full rounded-xl border border-slate-200 px-3 py-2 text-xs" />
        </div>
        <div class="sm:col-span-2">
          <label class="mb-1 block text-xs font-semibold text-slate-700">联系邮箱</label>
          <input v-model="editForm.contactEmail" type="email" class="tabular-nums-mono w-full rounded-xl border border-slate-200 px-3 py-2 text-xs" />
        </div>
        <div class="sm:col-span-2">
          <label class="mb-1 block text-xs font-semibold text-slate-700">备注</label>
          <textarea v-model="editForm.notes" rows="2" class="w-full rounded-xl border border-slate-200 px-3 py-2 text-xs" />
        </div>
        <div class="sm:col-span-2">
          <label class="flex items-center gap-2.5 rounded-xl border border-slate-200 bg-slate-50 px-3.5 py-2.5 text-xs font-medium text-slate-800 cursor-pointer">
            <input v-model="editForm.requireApproval" type="checkbox" class="h-4 w-4 rounded border-slate-300 text-indigo-600" />
            <span>通过人工审批门禁提交此次敏感档案修改（推荐）</span>
          </label>
        </div>
      </div>
      <template #footer>
        <button type="button" class="rounded-xl border border-slate-200 px-4 py-2 text-xs font-semibold text-slate-600 hover:bg-slate-100" @click="editOpen = false">
          取消
        </button>
        <button type="button" :disabled="savingEdit" class="rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white hover:bg-indigo-700 disabled:opacity-60" @click="submitEdit">
          {{ savingEdit ? '提交中...' : editForm.requireApproval ? '提交变更审批' : '保存变更' }}
        </button>
      </template>
    </ModalDialog>
  </AppShell>
</template>
