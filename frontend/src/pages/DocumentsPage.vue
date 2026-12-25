<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import {
  Upload,
  Search,
  Eye,
  Download,
  AlertTriangle,
  XCircle,
  Copy,
  CalendarX2,
  CheckCircle2,
  X,
  FileText,
  Sparkles
} from 'lucide-vue-next'
import AppShell from '@/components/AppShell.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusPill from '@/components/StatusPill.vue'
import ModalDialog from '@/components/ModalDialog.vue'
import EmptyState from '@/components/EmptyState.vue'
import JsonViewer from '@/components/JsonViewer.vue'
import { customersApi, documentsApi } from '@/api/endpoints'
import { useToastStore } from '@/stores/toast'
import type {
  CustomerSummaryDto,
  DocumentDto,
  DocumentPreviewDto,
  DocumentStatus,
  DocumentType
} from '@/types/api'
import {
  DOCUMENT_TYPE_LABELS,
  DOCUMENT_TYPE_SHORT,
  formatBytes,
  formatDateTime,
  formatPercent,
  shortId
} from '@/utils/format'

const route = useRoute()
const toast = useToastStore()

const documents = ref<DocumentDto[]>([])
const totalElements = ref(0)
const customers = ref<CustomerSummaryDto[]>([])
const loading = ref(true)

const filters = reactive<{
  customerId: string
  billingPeriod: string
  documentType: DocumentType | ''
  status: DocumentStatus | ''
  search: string
}>({
  customerId: typeof route.query.customerId === 'string' ? route.query.customerId : '',
  billingPeriod: '',
  documentType: '',
  status: (typeof route.query.status === 'string' ? route.query.status : '') as DocumentStatus | '',
  search: ''
})

// Upload modal
const uploadOpen = ref(false)
const uploading = ref(false)
const dragActive = ref(false)
const selectedFile = ref<File | null>(null)
const uploadForm = reactive({
  customerId: '',
  billingPeriod: '2026-12'
})

// Preview & Manual Confirm Drawer
const activeDoc = ref<DocumentDto | null>(null)
const preview = ref<DocumentPreviewDto | null>(null)
const loadingPreview = ref(false)
const confirming = ref(false)
const confirmForm = reactive({
  documentType: 'BANK_STATEMENT' as DocumentType,
  detectedPeriod: '2026-12',
  notes: ''
})

const docTypes: DocumentType[] = [
  'BANK_STATEMENT',
  'INVOICE',
  'SALES_RECORD',
  'PURCHASE_RECORD',
  'PAYROLL',
  'CONTRACT',
  'OTHER',
  'UNKNOWN'
]

const confirmableTypes: DocumentType[] = [
  'BANK_STATEMENT',
  'INVOICE',
  'SALES_RECORD',
  'PURCHASE_RECORD',
  'PAYROLL',
  'CONTRACT',
  'OTHER'
]

const docStatuses: DocumentStatus[] = [
  'CLASSIFIED',
  'CONFIRMED',
  'MANUAL_REVIEW_REQUIRED',
  'CORRUPTED',
  'DUPLICATE',
  'WRONG_PERIOD',
  'PARSED',
  'UPLOADED'
]

async function loadCustomers() {
  try {
    const res = await customersApi.list({ page: 0, size: 100 })
    customers.value = res.items
    if (!uploadForm.customerId && res.items.length > 0) {
      uploadForm.customerId = filters.customerId || res.items[0].id
    }
  } catch {
    // ignore
  }
}

async function loadDocuments() {
  loading.value = true
  try {
    const res = await documentsApi.list({
      customerId: filters.customerId || undefined,
      billingPeriod: filters.billingPeriod || undefined,
      documentType: filters.documentType || undefined,
      status: filters.status || undefined,
      search: filters.search || undefined,
      page: 0,
      size: 60
    })
    documents.value = res.items
    totalElements.value = res.totalElements
  } catch (err) {
    toast.error('加载资料列表失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    loading.value = false
  }
}

function onFileSelected(event: Event) {
  const input = event.target as HTMLInputElement
  if (input.files && input.files.length > 0) {
    selectedFile.value = input.files[0]
  }
}

function onDrop(event: DragEvent) {
  dragActive.value = false
  const file = event.dataTransfer?.files?.[0]
  if (file) selectedFile.value = file
}

async function submitUpload() {
  if (!selectedFile.value) {
    toast.warning('请先选择需要上传的文件')
    return
  }
  if (!uploadForm.customerId) {
    toast.warning('请选择所属客户')
    return
  }
  uploading.value = true
  try {
    const uploaded = await documentsApi.upload({
      file: selectedFile.value,
      customerId: uploadForm.customerId,
      billingPeriod: uploadForm.billingPeriod.trim() || '2026-12'
    })
    toast.success(
      '文件上传并解析完成',
      `${uploaded.originalFileName} · 状态：${uploaded.status}${uploaded.isDuplicate ? '（检测到重复文件）' : ''}${uploaded.isCorrupted ? '（文件解析损坏）' : ''}`
    )
    uploadOpen.value = false
    selectedFile.value = null
    await loadDocuments()
    await openDrawer(uploaded)
  } catch (err) {
    toast.error('上传文件失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    uploading.value = false
  }
}

async function openDrawer(doc: DocumentDto) {
  activeDoc.value = doc
  preview.value = null
  confirmForm.documentType = doc.documentType === 'UNKNOWN' ? 'BANK_STATEMENT' : doc.documentType
  confirmForm.detectedPeriod = doc.detectedPeriod || doc.billingPeriod || '2026-12'
  confirmForm.notes = ''
  loadingPreview.value = true
  try {
    preview.value = await documentsApi.preview(doc.id)
  } catch (err) {
    toast.error('加载文档预览失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    loadingPreview.value = false
  }
}

async function submitConfirm() {
  if (!activeDoc.value) return
  confirming.value = true
  try {
    const res = await documentsApi.confirmClassification(activeDoc.value.id, {
      documentType: confirmForm.documentType,
      detectedPeriod: confirmForm.detectedPeriod.trim() || undefined,
      notes: confirmForm.notes.trim() || '人工复核确认分类'
    })
    toast.success('人工分类已确认', `文档状态更新为 ${res.document.status}`)
    activeDoc.value = res.document
    await loadDocuments()
    await openDrawer(res.document)
  } catch (err) {
    toast.error('确认分类失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    confirming.value = false
  }
}

async function handleDownload(doc: DocumentDto) {
  try {
    await documentsApi.download(doc.id, doc.originalFileName)
  } catch (err) {
    toast.error('下载失败', err instanceof Error ? err.message : '未知错误')
  }
}

function confidenceBarColor(conf: number | null) {
  if (conf === null || conf === undefined) return 'bg-slate-300'
  if (conf >= 0.85) return 'bg-emerald-500'
  if (conf >= 0.75) return 'bg-indigo-500'
  return 'bg-amber-500'
}

onMounted(async () => {
  await Promise.all([loadCustomers(), loadDocuments()])
})
</script>

<template>
  <AppShell>
    <PageHeader
      title="财务资料中心"
      subtitle="支持多格式凭证真实解析、SHA-256 去重检测、AI 置信度分类与低置信度人工确认队列"
      :badge="`${totalElements} 份文件`"
    >
      <template #actions>
        <button
          type="button"
          class="inline-flex items-center gap-1.5 rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white shadow-card transition hover:bg-indigo-700"
          @click="uploadOpen = true"
        >
          <Upload class="h-3.5 w-3.5" />
          上传客户财务资料
        </button>
      </template>
    </PageHeader>

    <!-- Filters -->
    <div class="mb-5 grid gap-3 rounded-2xl border border-slate-200 bg-white p-4 shadow-subtle sm:grid-cols-2 lg:grid-cols-6">
      <div class="relative lg:col-span-2">
        <Search class="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
        <input
          v-model="filters.search"
          type="text"
          placeholder="搜索文件名、摘要..."
          class="w-full rounded-xl border border-slate-200 bg-slate-50/50 py-2 pl-9 pr-3 text-xs outline-none focus:border-indigo-500 focus:bg-white"
          @keyup.enter="loadDocuments"
        />
      </div>
      <select v-model="filters.customerId" class="rounded-xl border border-slate-200 bg-white px-3 py-2 text-xs" @change="loadDocuments">
        <option value="">全部客户</option>
        <option v-for="c in customers" :key="c.id" :value="c.id">{{ c.name }} ({{ c.code }})</option>
      </select>
      <input
        v-model="filters.billingPeriod"
        type="text"
        placeholder="账期 (如 2026-12)"
        class="tabular-nums-mono rounded-xl border border-slate-200 bg-white px-3 py-2 text-xs"
        @keyup.enter="loadDocuments"
      />
      <select v-model="filters.documentType" class="rounded-xl border border-slate-200 bg-white px-3 py-2 text-xs" @change="loadDocuments">
        <option value="">全部分类类型</option>
        <option v-for="dt in docTypes" :key="dt" :value="dt">{{ DOCUMENT_TYPE_SHORT[dt] }} ({{ dt }})</option>
      </select>
      <div class="flex gap-2">
        <select v-model="filters.status" class="w-full rounded-xl border border-slate-200 bg-white px-3 py-2 text-xs" @change="loadDocuments">
          <option value="">全部状态</option>
          <option v-for="st in docStatuses" :key="st" :value="st">{{ st }}</option>
        </select>
        <button
          type="button"
          class="shrink-0 rounded-xl bg-slate-100 px-3 py-2 text-xs font-semibold text-slate-700 hover:bg-slate-200"
          @click="loadDocuments"
        >
          筛选
        </button>
      </div>
    </div>

    <!-- Documents Table -->
    <div class="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-subtle">
      <div v-if="loading" class="p-10 text-center text-xs text-slate-500">正在加载资料列表...</div>
      <div v-else-if="documents.length > 0" class="overflow-x-auto">
        <table class="min-w-full divide-y divide-slate-100 text-left text-xs">
          <thead class="bg-slate-50/70 text-[11px] font-semibold uppercase tracking-wider text-slate-500">
            <tr>
              <th class="px-5 py-3">文件信息</th>
              <th class="px-4 py-3">所属客户 / 账期</th>
              <th class="px-4 py-3">AI 分类与置信度</th>
              <th class="px-4 py-3">状态与异常标记</th>
              <th class="px-4 py-3">SHA-256 / 大小</th>
              <th class="px-5 py-3 text-right">操作</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-slate-100 bg-white">
            <tr
              v-for="doc in documents"
              :key="doc.id"
              class="cursor-pointer transition hover:bg-slate-50/80"
              @click="openDrawer(doc)"
            >
              <td class="px-5 py-3.5">
                <div class="flex items-center gap-2.5">
                  <div class="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-slate-100 text-slate-600 uppercase text-[10px] font-bold">
                    {{ doc.extension || 'DOC' }}
                  </div>
                  <div class="min-w-0">
                    <p class="max-w-[260px] truncate font-semibold text-slate-900">{{ doc.originalFileName }}</p>
                    <p class="tabular-nums-mono text-[10px] text-slate-400">
                      v{{ doc.versionNumber }} · {{ formatDateTime(doc.createdAt) }}
                    </p>
                  </div>
                </div>
              </td>
              <td class="px-4 py-3.5">
                <p class="font-medium text-slate-800">{{ doc.customerName }}</p>
                <p class="tabular-nums-mono text-[11px] text-slate-500">
                  目标账期 {{ doc.billingPeriod }}
                  <span v-if="doc.detectedPeriod && doc.detectedPeriod !== doc.billingPeriod" class="font-semibold text-rose-600">
                    (识别: {{ doc.detectedPeriod }})
                  </span>
                </p>
              </td>
              <td class="px-4 py-3.5">
                <p class="font-semibold text-slate-800">{{ DOCUMENT_TYPE_SHORT[doc.documentType] || doc.documentType }}</p>
                <div class="mt-1.5 flex items-center gap-2">
                  <div class="h-1.5 w-20 overflow-hidden rounded-full bg-slate-100">
                    <div
                      class="h-full rounded-full"
                      :class="confidenceBarColor(doc.confidence)"
                      :style="{ width: `${Math.round((doc.confidence ?? 0) * 100)}%` }"
                    />
                  </div>
                  <span class="tabular-nums-mono text-[11px] font-medium text-slate-600">
                    {{ doc.confidence != null ? formatPercent(doc.confidence) : '—' }}
                  </span>
                </div>
              </td>
              <td class="px-4 py-3.5">
                <div class="flex flex-wrap items-center gap-1.5">
                  <StatusPill :status="doc.status" kind="document" size="xs" />
                  <span v-if="doc.isDuplicate" class="inline-flex items-center gap-1 rounded bg-amber-100 px-1.5 py-0.5 text-[10px] font-semibold text-amber-800">
                    <Copy class="h-3 w-3" /> 重复
                  </span>
                  <span v-if="doc.isCorrupted" class="inline-flex items-center gap-1 rounded bg-rose-100 px-1.5 py-0.5 text-[10px] font-semibold text-rose-700">
                    <XCircle class="h-3 w-3" /> 损坏
                  </span>
                  <span v-if="doc.status === 'WRONG_PERIOD'" class="inline-flex items-center gap-1 rounded bg-rose-100 px-1.5 py-0.5 text-[10px] font-semibold text-rose-700">
                    <CalendarX2 class="h-3 w-3" /> 错期
                  </span>
                </div>
              </td>
              <td class="px-4 py-3.5">
                <p class="tabular-nums-mono text-[11px] text-slate-600">{{ shortId(doc.sha256, 12) }}</p>
                <p class="tabular-nums-mono text-[10px] text-slate-400">{{ formatBytes(doc.fileSizeBytes) }}</p>
              </td>
              <td class="px-5 py-3.5 text-right" @click.stop>
                <div class="inline-flex items-center gap-1.5">
                  <button
                    type="button"
                    class="inline-flex items-center gap-1 rounded-lg border border-slate-200 px-2.5 py-1 text-[11px] font-semibold text-slate-700 hover:bg-slate-50"
                    @click="openDrawer(doc)"
                  >
                    <Eye class="h-3 w-3" />
                    {{ doc.status === 'MANUAL_REVIEW_REQUIRED' ? '人工复核' : '详情' }}
                  </button>
                  <button
                    type="button"
                    class="rounded-lg border border-slate-200 p-1.5 text-slate-500 hover:bg-slate-50 hover:text-slate-900"
                    title="下载原文件"
                    @click="handleDownload(doc)"
                  >
                    <Download class="h-3.5 w-3.5" />
                  </button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <div v-else class="p-8">
        <EmptyState title="暂无符合条件的文档" description="可调整筛选条件或点击右上角上传财务资料文件" />
      </div>
    </div>

    <!-- Upload Modal -->
    <ModalDialog :open="uploadOpen" title="上传客户财务资料" subtitle="支持 PDF / DOCX / XLSX / CSV / PNG / JPG / WEBP（最大 15MB），上传后自动解析与去重校验" max-width="lg" @close="uploadOpen = false">
      <div class="space-y-4">
        <div class="grid gap-3 sm:grid-cols-2">
          <div>
            <label class="mb-1 block text-xs font-semibold text-slate-700">所属客户 *</label>
            <select v-model="uploadForm.customerId" class="w-full rounded-xl border border-slate-200 px-3 py-2 text-xs">
              <option v-for="c in customers" :key="c.id" :value="c.id">{{ c.name }} ({{ c.code }})</option>
            </select>
          </div>
          <div>
            <label class="mb-1 block text-xs font-semibold text-slate-700">所属账期 (YYYY-MM) *</label>
            <input v-model="uploadForm.billingPeriod" type="text" placeholder="2026-12" class="tabular-nums-mono w-full rounded-xl border border-slate-200 px-3 py-2 text-xs" />
          </div>
        </div>

        <div
          class="flex flex-col items-center justify-center rounded-2xl border-2 border-dashed p-8 text-center transition"
          :class="dragActive ? 'border-indigo-500 bg-indigo-50/50' : 'border-slate-300 bg-slate-50/50'"
          @dragover.prevent="dragActive = true"
          @dragleave.prevent="dragActive = false"
          @drop.prevent="onDrop"
        >
          <Upload class="h-8 w-8 text-indigo-500" />
          <p class="mt-2 text-xs font-semibold text-slate-800">
            {{ selectedFile ? selectedFile.name : '拖拽文件至此，或点击下方按钮选择文件' }}
          </p>
          <p v-if="selectedFile" class="tabular-nums-mono mt-1 text-[11px] text-slate-500">
            {{ formatBytes(selectedFile.size) }}
          </p>
          <p v-else class="mt-1 text-[11px] text-slate-400">
            PDFBox / Apache POI / CSV / ImageIO 真实内容解析与 SHA-256 哈希去重
          </p>
          <label class="mt-4 inline-flex cursor-pointer items-center gap-1.5 rounded-xl bg-white px-4 py-2 text-xs font-semibold text-slate-700 shadow-subtle ring-1 ring-slate-200 hover:bg-slate-50">
            选择本地文件
            <input type="file" class="hidden" accept=".pdf,.docx,.xlsx,.csv,.png,.jpg,.jpeg,.webp" @change="onFileSelected" />
          </label>
        </div>
      </div>
      <template #footer>
        <button type="button" class="rounded-xl border border-slate-200 px-4 py-2 text-xs font-semibold text-slate-600 hover:bg-slate-100" @click="uploadOpen = false">
          取消
        </button>
        <button type="button" :disabled="uploading || !selectedFile" class="rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white hover:bg-indigo-700 disabled:opacity-60" @click="submitUpload">
          {{ uploading ? '上传解析中...' : '确认上传' }}
        </button>
      </template>
    </ModalDialog>

    <!-- Document Preview & Manual Confirm Slide-Over Drawer -->
    <Teleport to="body">
      <div v-if="activeDoc" class="fixed inset-0 z-50 flex justify-end">
        <div class="fixed inset-0 bg-slate-950/40 backdrop-blur-[1px]" @click="activeDoc = null" />
        <aside class="relative z-10 flex h-full w-full max-w-xl flex-col border-l border-slate-200 bg-white shadow-elevated">
          <div class="flex items-start justify-between border-b border-slate-100 px-6 py-4">
            <div class="min-w-0">
              <div class="flex items-center gap-2">
                <FileText class="h-4 w-4 text-indigo-600 shrink-0" />
                <h3 class="truncate text-sm font-bold text-slate-900">{{ activeDoc.originalFileName }}</h3>
              </div>
              <p class="mt-1 text-xs text-slate-500">
                {{ activeDoc.customerName }} · 账期 {{ activeDoc.billingPeriod }} · {{ formatBytes(activeDoc.fileSizeBytes) }}
              </p>
            </div>
            <button type="button" class="rounded-lg p-1.5 text-slate-400 hover:bg-slate-100 hover:text-slate-700" @click="activeDoc = null">
              <X class="h-4 w-4" />
            </button>
          </div>

          <div class="flex-1 space-y-5 overflow-y-auto px-6 py-5">
            <!-- Anomaly Warning Banners -->
            <div v-if="activeDoc.isCorrupted" class="flex items-start gap-2.5 rounded-xl border border-rose-200 bg-rose-50 p-3.5 text-xs text-rose-800">
              <XCircle class="mt-0.5 h-4 w-4 shrink-0 text-rose-600" />
              <div>
                <p class="font-semibold">文件解析损坏 (CORRUPTED)</p>
                <p class="mt-0.5">{{ activeDoc.parseError || '该文件无法被正常解析，已自动排除在有效资料外。' }}</p>
              </div>
            </div>

            <div v-if="activeDoc.isDuplicate" class="flex items-start gap-2.5 rounded-xl border border-amber-200 bg-amber-50 p-3.5 text-xs text-amber-900">
              <Copy class="mt-0.5 h-4 w-4 shrink-0 text-amber-600" />
              <div>
                <p class="font-semibold">检测到重复上传文件 (DUPLICATE)</p>
                <p class="mt-0.5">SHA-256 哈希与已存在文档完全一致（原文档 ID: {{ shortId(activeDoc.duplicateOfId, 10) }}），已防重复计入。</p>
              </div>
            </div>

            <div v-if="activeDoc.status === 'WRONG_PERIOD'" class="flex items-start gap-2.5 rounded-xl border border-rose-200 bg-rose-50 p-3.5 text-xs text-rose-800">
              <CalendarX2 class="mt-0.5 h-4 w-4 shrink-0 text-rose-600" />
              <div>
                <p class="font-semibold">账期不匹配 (WRONG_PERIOD)</p>
                <p class="mt-0.5">文件识别账期为 <strong>{{ activeDoc.detectedPeriod || '未知' }}</strong>，与任务目标账期 <strong>{{ activeDoc.billingPeriod }}</strong> 不一致。</p>
              </div>
            </div>

            <div v-if="activeDoc.status === 'MANUAL_REVIEW_REQUIRED'" class="flex items-start gap-2.5 rounded-xl border border-amber-300 bg-amber-50 p-3.5 text-xs text-amber-950">
              <AlertTriangle class="mt-0.5 h-4 w-4 shrink-0 text-amber-600" />
              <div>
                <p class="font-semibold">低置信度 / 需人工复核确认分类 (MANUAL_REVIEW_REQUIRED)</p>
                <p class="mt-0.5">AI 分类置信度低于系统阈值，请在下方「人工确认分类」表单中指定正确凭证类型与账期。</p>
              </div>
            </div>

            <!-- AI Classification Summary Card -->
            <div class="rounded-xl border border-slate-200 bg-slate-50/70 p-4">
              <div class="flex items-center justify-between">
                <span class="inline-flex items-center gap-1.5 text-xs font-semibold text-slate-800">
                  <Sparkles class="h-3.5 w-3.5 text-indigo-600" /> AI 分类与元数据
                </span>
                <StatusPill :status="activeDoc.status" kind="document" size="xs" />
              </div>

              <div class="mt-3 grid grid-cols-2 gap-3 text-xs">
                <div>
                  <span class="text-slate-500">当前分类</span>
                  <p class="mt-0.5 font-semibold text-slate-900">{{ DOCUMENT_TYPE_LABELS[activeDoc.documentType] || activeDoc.documentType }}</p>
                </div>
                <div>
                  <span class="text-slate-500">AI 置信度</span>
                  <div class="mt-1 flex items-center gap-2">
                    <div class="h-2 flex-1 overflow-hidden rounded-full bg-slate-200">
                      <div
                        class="h-full rounded-full"
                        :class="confidenceBarColor(activeDoc.confidence)"
                        :style="{ width: `${Math.round((activeDoc.confidence ?? 0) * 100)}%` }"
                      />
                    </div>
                    <span class="tabular-nums-mono font-semibold text-slate-800">
                      {{ activeDoc.confidence != null ? formatPercent(activeDoc.confidence) : '—' }}
                    </span>
                  </div>
                </div>
                <div>
                  <span class="text-slate-500">识别账期</span>
                  <p class="tabular-nums-mono mt-0.5 font-medium text-slate-900">{{ activeDoc.detectedPeriod || '未识别' }}</p>
                </div>
                <div>
                  <span class="text-slate-500">SHA-256</span>
                  <p class="tabular-nums-mono mt-0.5 truncate text-[11px] text-slate-700">{{ activeDoc.sha256 }}</p>
                </div>
              </div>

              <p v-if="activeDoc.classificationReason" class="mt-3 rounded-lg bg-white p-2.5 text-[11px] leading-relaxed text-slate-600 ring-1 ring-slate-200/70">
                <strong class="text-slate-800">分类依据：</strong>{{ activeDoc.classificationReason }}
              </p>
            </div>

            <!-- Interactive Manual Classification Form -->
            <div class="rounded-xl border border-indigo-200 bg-indigo-50/40 p-4">
              <div class="flex items-center gap-1.5 text-xs font-bold text-indigo-950">
                <CheckCircle2 class="h-4 w-4 text-indigo-600" />
                人工确认分类 (Manual Confirm Classification)
              </div>
              <div class="mt-3 grid gap-3 sm:grid-cols-2">
                <div>
                  <label class="mb-1 block text-[11px] font-semibold text-slate-700">确认凭证类型</label>
                  <select v-model="confirmForm.documentType" class="w-full rounded-lg border border-slate-200 bg-white px-2.5 py-2 text-xs">
                    <option v-for="dt in confirmableTypes" :key="dt" :value="dt">
                      {{ DOCUMENT_TYPE_LABELS[dt] }}
                    </option>
                  </select>
                </div>
                <div>
                  <label class="mb-1 block text-[11px] font-semibold text-slate-700">确认账期 (YYYY-MM)</label>
                  <input v-model="confirmForm.detectedPeriod" type="text" class="tabular-nums-mono w-full rounded-lg border border-slate-200 bg-white px-2.5 py-2 text-xs" />
                </div>
                <div class="sm:col-span-2">
                  <label class="mb-1 block text-[11px] font-semibold text-slate-700">人工核对备注</label>
                  <input v-model="confirmForm.notes" type="text" placeholder="例如：核对扫描件公章与明细确认系 2026-12 银行对账单" class="w-full rounded-lg border border-slate-200 bg-white px-2.5 py-2 text-xs" />
                </div>
              </div>
              <div class="mt-3 flex justify-end">
                <button
                  type="button"
                  :disabled="confirming"
                  class="rounded-lg bg-indigo-600 px-4 py-2 text-xs font-semibold text-white transition hover:bg-indigo-700 disabled:opacity-60"
                  @click="submitConfirm"
                >
                  {{ confirming ? '提交中...' : '确认分类并保存' }}
                </button>
              </div>
            </div>

            <!-- Extracted Text & Metadata Preview -->
            <div>
              <h4 class="mb-2 text-xs font-semibold text-slate-800">解析提取文本内容 (Extracted Text)</h4>
              <div v-if="loadingPreview" class="rounded-xl border border-slate-200 p-4 text-center text-xs text-slate-400">
                加载文档提取内容中...
              </div>
              <div v-else class="space-y-3">
                <pre class="max-h-56 overflow-auto rounded-xl border border-slate-200 bg-slate-50 p-3.5 text-xs leading-relaxed text-slate-700 whitespace-pre-wrap">{{ preview?.extractedText || activeDoc.extractedTextSnippet || '（无提取文本内容或文件无法解析）' }}</pre>
                <JsonViewer v-if="preview?.metadata" title="解析元数据 (Metadata)" :data="preview.metadata" max-height="160px" />
              </div>
            </div>
          </div>

          <div class="flex items-center justify-between border-t border-slate-100 bg-slate-50 px-6 py-3">
            <button
              type="button"
              class="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-3 py-1.5 text-xs font-semibold text-slate-700 hover:bg-slate-50"
              @click="handleDownload(activeDoc)"
            >
              <Download class="h-3.5 w-3.5" /> 下载原文件
            </button>
            <button type="button" class="rounded-lg bg-slate-900 px-4 py-1.5 text-xs font-semibold text-white" @click="activeDoc = null">
              关闭
            </button>
          </div>
        </aside>
      </div>
    </Teleport>
  </AppShell>
</template>
