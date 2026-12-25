<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import {
  Server,
  ShieldCheck,
  Save,
  UserCheck,
  Cpu,
  MailCheck,
  Database,
  Lock,
  RefreshCw
} from 'lucide-vue-next'
import AppShell from '@/components/AppShell.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusPill from '@/components/StatusPill.vue'
import { healthApi, settingsApi } from '@/api/endpoints'
import { useAuthStore } from '@/stores/auth'
import { useToastStore } from '@/stores/toast'
import type { HealthDto, RuntimeSettingsDto, SystemPolicyDto } from '@/types/api'
import { formatDateTime } from '@/utils/format'

const auth = useAuthStore()
const toast = useToastStore()

const runtime = ref<RuntimeSettingsDto | null>(null)
const policy = ref<SystemPolicyDto | null>(null)
const health = ref<HealthDto | null>(null)
const loading = ref(true)
const saving = ref(false)

const form = reactive({
  confidenceThreshold: 0.75,
  requireApprovalForCustomerProfileUpdate: true,
  maxStepRetries: 3,
  stepTimeoutMs: 15000,
  rateLimitPerMinute: 120
})

async function loadAll() {
  loading.value = true
  try {
    const [rt, pol, hlth] = await Promise.all([
      settingsApi.getRuntime(),
      settingsApi.getPolicies(),
      healthApi.get()
    ])
    runtime.value = rt
    policy.value = pol
    health.value = hlth
    Object.assign(form, {
      confidenceThreshold: pol.confidenceThreshold,
      requireApprovalForCustomerProfileUpdate: pol.requireApprovalForCustomerProfileUpdate,
      maxStepRetries: pol.maxStepRetries,
      stepTimeoutMs: pol.stepTimeoutMs,
      rateLimitPerMinute: pol.rateLimitPerMinute
    })
  } catch (err) {
    toast.error('加载系统配置失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    loading.value = false
  }
}

async function savePolicy() {
  saving.value = true
  try {
    const updated = await settingsApi.updatePolicies({
      confidenceThreshold: Number(form.confidenceThreshold),
      requireApprovalForCustomerProfileUpdate: form.requireApprovalForCustomerProfileUpdate,
      maxStepRetries: Number(form.maxStepRetries),
      stepTimeoutMs: Number(form.stepTimeoutMs),
      rateLimitPerMinute: Number(form.rateLimitPerMinute)
    })
    policy.value = updated
    toast.success('审批与引擎策略已保存', '新策略已即时生效于工作流引擎')
  } catch (err) {
    toast.error('保存策略失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    saving.value = false
  }
}

onMounted(loadAll)
</script>

<template>
  <AppShell>
    <PageHeader
      title="系统运行状态与审批策略配置"
      subtitle="查看 Spring AI 推理模式、Demo 通知适配器、数据库健康状态及企业级 HITL 护栏策略"
      badge="Runtime & Policy"
    >
      <template #actions>
        <button
          type="button"
          class="inline-flex items-center gap-1.5 rounded-xl border border-slate-200 bg-white px-3.5 py-2 text-xs font-semibold text-slate-700 hover:bg-slate-50"
          @click="loadAll"
        >
          <RefreshCw class="h-3.5 w-3.5" :class="{ 'animate-spin': loading }" />
          刷新状态
        </button>
      </template>
    </PageHeader>

    <div v-if="loading && !runtime" class="rounded-2xl border border-slate-200 bg-white p-12 text-center text-xs text-slate-500">
      正在读取运行态与策略配置...
    </div>

    <div v-else class="grid gap-6 lg:grid-cols-12">
      <!-- Left: Runtime Status & Adapters -->
      <div class="space-y-6 lg:col-span-6">
        <div class="rounded-2xl border border-slate-200 bg-white p-5 shadow-subtle">
          <div class="flex items-center justify-between border-b border-slate-100 pb-3.5">
            <div class="flex items-center gap-2">
              <Server class="h-4 w-4 text-indigo-600" />
              <h2 class="text-sm font-bold text-slate-900">运行时服务与适配器状态</h2>
            </div>
            <StatusPill :status="health?.status || runtime?.healthStatus || 'UP'" kind="generic" size="xs" />
          </div>

          <dl v-if="runtime" class="mt-4 space-y-3 text-xs">
            <div class="flex items-center justify-between border-b border-slate-100 pb-2.5">
              <dt class="flex items-center gap-1.5 text-slate-500"><Cpu class="h-3.5 w-3.5" /> LLM 推理模式</dt>
              <dd class="text-right">
                <span class="tabular-nums-mono rounded bg-indigo-50 px-2 py-0.5 font-semibold text-indigo-700">
                  {{ runtime.llmEffectiveMode }} · {{ runtime.llmModelName }}
                </span>
              </dd>
            </div>
            <div v-if="runtime.llmFallbackActive" class="rounded-xl border border-amber-200 bg-amber-50/70 p-3 text-[11px] text-amber-900">
              <strong>Demo 确定性降级已启用：</strong>{{ runtime.llmFallbackReason || '未配置外部 API Key，自动使用确定性 Demo 网关。' }}
            </div>
            <div class="flex items-center justify-between border-b border-slate-100 pb-2.5">
              <dt class="flex items-center gap-1.5 text-slate-500"><MailCheck class="h-3.5 w-3.5" /> 通知发送适配器</dt>
              <dd class="tabular-nums-mono font-semibold text-amber-800">
                {{ runtime.notificationAdapterMode }} ({{ runtime.notificationSimulated ? '模拟落库' : '真实外发' }})
              </dd>
            </div>
            <div class="flex items-center justify-between border-b border-slate-100 pb-2.5">
              <dt class="flex items-center gap-1.5 text-slate-500"><Database class="h-3.5 w-3.5" /> 数据库 Profile</dt>
              <dd class="tabular-nums-mono font-medium text-slate-800">
                {{ runtime.activeProfile }} · {{ runtime.databaseMode }}
              </dd>
            </div>
            <div class="flex items-center justify-between border-b border-slate-100 pb-2.5">
              <dt class="text-slate-500">上传目录 / 单文件上限</dt>
              <dd class="tabular-nums-mono text-slate-800">
                {{ runtime.storageDirectory }} · {{ runtime.maxUploadSizeMb }} MB
              </dd>
            </div>
            <div class="flex items-center justify-between border-b border-slate-100 pb-2.5">
              <dt class="text-slate-500">允许扩展名</dt>
              <dd class="tabular-nums-mono text-[11px] text-slate-700">
                {{ runtime.allowedExtensions.join(', ') }}
              </dd>
            </div>
            <div class="flex items-center justify-between">
              <dt class="text-slate-500">API 限流阈值</dt>
              <dd class="tabular-nums-mono font-semibold text-slate-900">{{ runtime.rateLimitPerMinute }} req / min</dd>
            </div>
          </dl>
        </div>

        <!-- Current User & RBAC Card -->
        <div class="rounded-2xl border border-slate-200 bg-white p-5 shadow-subtle">
          <div class="flex items-center gap-2 border-b border-slate-100 pb-3.5">
            <UserCheck class="h-4 w-4 text-emerald-600" />
            <h2 class="text-sm font-bold text-slate-900">当前登录身份与租户 RBAC</h2>
          </div>
          <dl v-if="auth.user" class="mt-4 space-y-2.5 text-xs">
            <div class="flex items-center justify-between">
              <dt class="text-slate-500">显示名称</dt>
              <dd class="font-semibold text-slate-900">{{ auth.user.displayName }}</dd>
            </div>
            <div class="flex items-center justify-between">
              <dt class="text-slate-500">登录账号 / 邮箱</dt>
              <dd class="tabular-nums-mono text-slate-700">{{ auth.user.username }} · {{ auth.user.email }}</dd>
            </div>
            <div class="flex items-center justify-between">
              <dt class="text-slate-500">RBAC 角色</dt>
              <dd class="tabular-nums-mono rounded bg-slate-900 px-2 py-0.5 font-semibold text-indigo-300">
                {{ auth.user.role }}
              </dd>
            </div>
            <div class="flex items-center justify-between">
              <dt class="text-slate-500">隔离租户机构</dt>
              <dd class="font-medium text-slate-900">{{ auth.user.organizationName }}</dd>
            </div>
          </dl>
        </div>
      </div>

      <!-- Right: Approval & Reliability Policy Form -->
      <div class="rounded-2xl border border-slate-200 bg-white p-5 shadow-subtle lg:col-span-6">
        <div class="flex items-center justify-between border-b border-slate-100 pb-3.5">
          <div class="flex items-center gap-2">
            <ShieldCheck class="h-4 w-4 text-indigo-600" />
            <h2 class="text-sm font-bold text-slate-900">HITL 审批与工作流策略配置</h2>
          </div>
          <span v-if="!auth.isAdmin" class="rounded bg-slate-100 px-2 py-0.5 text-[11px] font-medium text-slate-500">
            仅 ADMIN 可修改
          </span>
        </div>

        <div class="mt-4 space-y-4 text-xs">
          <!-- Mandatory Non-Bypassable Guardrails -->
          <div class="rounded-xl border border-emerald-200 bg-emerald-50/50 p-3.5 space-y-2">
            <div class="flex items-center gap-1.5 font-bold text-emerald-950">
              <Lock class="h-3.5 w-3.5 text-emerald-700" />
              强制不可关闭的企业级护栏 (Enforced Guardrails)
            </div>
            <div class="flex items-center justify-between text-[11px] text-emerald-900">
              <span>发送客户催交通知前强制审批 (SEND_CLIENT_NOTIFICATION)</span>
              <span class="tabular-nums-mono font-bold">ENFORCED ✓</span>
            </div>
            <div class="flex items-center justify-between text-[11px] text-emerald-900">
              <span>资料齐备结案前强制审批 (FINAL_COMPLETION)</span>
              <span class="tabular-nums-mono font-bold">ENFORCED ✓</span>
            </div>
            <div class="flex items-center justify-between text-[11px] text-emerald-900">
              <span>人工覆盖任务状态前强制审批 (TASK_STATUS_OVERRIDE)</span>
              <span class="tabular-nums-mono font-bold">ENFORCED ✓</span>
            </div>
          </div>

          <!-- Configurable Policy Fields -->
          <div>
            <div class="mb-1 flex items-center justify-between">
              <label class="font-semibold text-slate-700">AI 分类最低置信度阈值 (Confidence Threshold)</label>
              <span class="tabular-nums-mono font-bold text-indigo-700">{{ Math.round(form.confidenceThreshold * 100) }}% ({{ form.confidenceThreshold }})</span>
            </div>
            <input
              v-model.number="form.confidenceThreshold"
              :disabled="!auth.isAdmin"
              type="range"
              min="0.5"
              max="0.95"
              step="0.05"
              class="w-full accent-indigo-600"
            />
            <p class="mt-1 text-[11px] text-slate-400">
              低于此置信度的文档将自动转入 <code class="tabular-nums-mono">WAITING_MANUAL_DOCUMENT_REVIEW</code> 人工确认队列。
            </p>
          </div>

          <label class="flex items-center justify-between rounded-xl border border-slate-200 bg-slate-50/70 p-3.5 cursor-pointer">
            <div>
              <p class="font-semibold text-slate-900">客户敏感档案修改审批门禁</p>
              <p class="mt-0.5 text-[11px] text-slate-500">开启后修改客户档案与清单默认进入 CUSTOMER_PROFILE_UPDATE 审批队列</p>
            </div>
            <input
              v-model="form.requireApprovalForCustomerProfileUpdate"
              :disabled="!auth.isAdmin"
              type="checkbox"
              class="h-4 w-4 rounded border-slate-300 text-indigo-600"
            />
          </label>

          <div class="grid gap-3 sm:grid-cols-3">
            <div>
              <label class="mb-1 block font-semibold text-slate-700">单步最大重试次数</label>
              <input
                v-model.number="form.maxStepRetries"
                :disabled="!auth.isAdmin"
                type="number"
                min="1"
                max="10"
                class="tabular-nums-mono w-full rounded-xl border border-slate-200 px-3 py-2 text-xs disabled:bg-slate-100"
              />
            </div>
            <div>
              <label class="mb-1 block font-semibold text-slate-700">单步超时 (ms)</label>
              <input
                v-model.number="form.stepTimeoutMs"
                :disabled="!auth.isAdmin"
                type="number"
                min="1000"
                max="60000"
                step="1000"
                class="tabular-nums-mono w-full rounded-xl border border-slate-200 px-3 py-2 text-xs disabled:bg-slate-100"
              />
            </div>
            <div>
              <label class="mb-1 block font-semibold text-slate-700">每分钟限流次数</label>
              <input
                v-model.number="form.rateLimitPerMinute"
                :disabled="!auth.isAdmin"
                type="number"
                min="20"
                max="1000"
                class="tabular-nums-mono w-full rounded-xl border border-slate-200 px-3 py-2 text-xs disabled:bg-slate-100"
              />
            </div>
          </div>

          <div class="flex items-center justify-between border-t border-slate-100 pt-4">
            <span v-if="policy?.updatedAt" class="tabular-nums-mono text-[11px] text-slate-400">
              上次更新：{{ policy.updatedBy || 'system' }} · {{ formatDateTime(policy.updatedAt) }}
            </span>
            <span v-else />
            <button
              v-if="auth.isAdmin"
              type="button"
              :disabled="saving"
              class="inline-flex items-center gap-1.5 rounded-xl bg-slate-900 px-4 py-2 text-xs font-semibold text-white transition hover:bg-indigo-600 disabled:opacity-60"
              @click="savePolicy"
            >
              <Save class="h-3.5 w-3.5" />
              {{ saving ? '保存中...' : '保存策略配置' }}
            </button>
          </div>
        </div>
      </div>
    </div>
  </AppShell>
</template>
