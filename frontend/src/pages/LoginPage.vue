<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { Workflow, Shield, Lock, User, ArrowRight, Sparkles, RefreshCw } from 'lucide-vue-next'
import { useAuthStore } from '@/stores/auth'
import { useToastStore } from '@/stores/toast'
import { ApiError } from '@/api/client'
import { healthApi } from '@/api/endpoints'
import type { HealthDto } from '@/types/api'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()
const toast = useToastStore()

const username = ref('admin')
const password = ref('Admin@123')
const errorMsg = ref('')

type BackendStatus = 'checking' | 'online' | 'waking' | 'offline'
const backendStatus = ref<BackendStatus>('checking')
const backendHealth = ref<HealthDto | null>(null)
const backendRetryAttempt = ref(0)

const demoAccounts = [
  {
    username: 'admin',
    password: 'Admin@123',
    role: 'ADMIN',
    display: '陈志明（系统管理员）',
    desc: '全平台权限、策略配置、所有审批、运行 Agent 评估'
  },
  {
    username: 'operator',
    password: 'Operator@123',
    role: 'OPERATOR',
    display: '李思琪（客户专员）',
    desc: '发起核查任务、上传文件、人工复核分类、发起客户资料变更审批'
  },
  {
    username: 'accountant',
    password: 'Accountant@123',
    role: 'ACCOUNTANT',
    display: '王敏（主办会计）',
    desc: '审阅资料分类、审批催交通知与最终结案、接收会计交付通知'
  }
]

const submitButtonLabel = computed(() => {
  if (!auth.loading) return '登录工作台'
  if (auth.retryAttempt > 0) {
    return `正在唤醒后端并验证身份（第 ${auth.retryAttempt} 次重试）...`
  }
  if (backendStatus.value === 'checking' || backendStatus.value === 'waking') {
    return '正在唤醒后端并验证身份...'
  }
  return '正在验证身份...'
})

async function checkBackendHealth() {
  backendStatus.value = 'checking'
  backendRetryAttempt.value = 0
  try {
    const res = await healthApi.get({
      timeoutMs: 25_000,
      retries: 2,
      onRetry: (attempt) => {
        backendStatus.value = 'waking'
        backendRetryAttempt.value = attempt
      }
    })
    backendHealth.value = res
    backendStatus.value = 'online'
  } catch {
    backendStatus.value = 'offline'
  }
}

function fillDemo(acc: (typeof demoAccounts)[number]) {
  username.value = acc.username
  password.value = acc.password
  errorMsg.value = ''
}

async function handleSubmit() {
  errorMsg.value = ''
  if (!username.value.trim() || !password.value) {
    errorMsg.value = '请输入用户名和密码'
    return
  }
  try {
    const profile = await auth.login({
      username: username.value.trim(),
      password: password.value
    })
    backendStatus.value = 'online'
    toast.success('登录成功', `欢迎回来，${profile.displayName}`)
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/dashboard'
    router.push(redirect)
  } catch (err) {
    if (err instanceof ApiError) {
      errorMsg.value = err.message || '账号或密码错误'
    } else {
      errorMsg.value = err instanceof Error ? err.message : '登录请求失败'
    }
  }
}

onMounted(() => {
  void checkBackendHealth()
})
</script>

<template>
  <div class="flex min-h-screen flex-col justify-center bg-slate-50 px-4 py-10 sm:px-6 lg:px-8">
    <div class="mx-auto w-full max-w-4xl">
      <div class="mb-6 flex items-center justify-between">
        <RouterLink to="/" class="flex items-center gap-2.5">
          <div class="flex h-9 w-9 items-center justify-center rounded-xl bg-slate-900 text-indigo-400">
            <Workflow class="h-5 w-5" />
          </div>
          <div>
            <p class="text-sm font-bold text-slate-900">Enterprise Workflow Agent</p>
            <p class="text-[11px] text-slate-500">华信财税服务有限公司 · 智能工作流工作台</p>
          </div>
        </RouterLink>
        <RouterLink to="/" class="text-xs font-medium text-slate-500 hover:text-slate-900">
          ← 返回首页
        </RouterLink>
      </div>

      <div class="grid overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-elevated md:grid-cols-12">
        <!-- Left Login Form -->
        <div class="p-7 sm:p-9 md:col-span-6">
          <!-- Backend Warm-Up / Connection Status Pill -->
          <div class="mb-4 flex flex-wrap items-center justify-between gap-2">
            <div
              v-if="backendStatus === 'online'"
              class="inline-flex items-center gap-2 rounded-full border border-emerald-200 bg-emerald-50 px-3 py-1 text-[11px] font-medium text-emerald-800"
            >
              <span class="h-2 w-2 rounded-full bg-emerald-500" />
              <span>云端后端在线 · 就绪</span>
              <span
                v-if="backendHealth"
                class="tabular-nums-mono rounded bg-emerald-100/80 px-1.5 py-0.5 text-[10px] font-semibold text-emerald-700"
              >
                {{ backendHealth.profile }} / {{ backendHealth.llmMode }}
              </span>
            </div>

            <div
              v-else-if="backendStatus === 'checking' || backendStatus === 'waking'"
              class="inline-flex items-center gap-2 rounded-full border border-amber-200 bg-amber-50 px-3 py-1 text-[11px] font-medium text-amber-800"
            >
              <span class="relative flex h-2 w-2">
                <span class="absolute inline-flex h-full w-full animate-ping rounded-full bg-amber-400 opacity-75" />
                <span class="relative inline-flex h-2 w-2 rounded-full bg-amber-500" />
              </span>
              <span>
                {{
                  backendStatus === 'waking' && backendRetryAttempt > 0
                    ? `正在唤醒云端后端，第 ${backendRetryAttempt} 次重试...`
                    : '正在连接/唤醒云端后端...'
                }}
              </span>
            </div>

            <div
              v-else
              class="inline-flex flex-wrap items-center gap-2 rounded-full border border-rose-200 bg-rose-50 px-3 py-1 text-[11px] font-medium text-rose-800"
            >
              <span class="h-2 w-2 rounded-full bg-rose-500" />
              <span>云端后端唤醒中或暂不可达</span>
              <button
                type="button"
                class="inline-flex items-center gap-1 font-semibold text-rose-700 underline underline-offset-2 hover:text-rose-900"
                @click="checkBackendHealth"
              >
                <RefreshCw class="h-3 w-3" />
                重试连接
              </button>
            </div>
          </div>

          <h1 class="text-xl font-bold tracking-tight text-slate-900">登录企业工作台</h1>
          <p class="mt-1 text-xs text-slate-500">使用 JWT 鉴权与租户 RBAC 权限访问实时工作流引擎</p>

          <form class="mt-6 space-y-4" @submit.prevent="handleSubmit">
            <div>
              <label class="mb-1.5 block text-xs font-semibold text-slate-700">用户名 (Username)</label>
              <div class="relative">
                <User class="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
                <input
                  v-model="username"
                  type="text"
                  autocomplete="username"
                  placeholder="例如 admin"
                  class="w-full rounded-xl border border-slate-200 bg-slate-50/50 py-2.5 pl-9 pr-3 text-sm text-slate-900 outline-none transition focus:border-indigo-500 focus:bg-white focus:ring-2 focus:ring-indigo-500/15"
                />
              </div>
            </div>

            <div>
              <label class="mb-1.5 block text-xs font-semibold text-slate-700">密码 (Password)</label>
              <div class="relative">
                <Lock class="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
                <input
                  v-model="password"
                  type="password"
                  autocomplete="current-password"
                  placeholder="请输入密码"
                  class="w-full rounded-xl border border-slate-200 bg-slate-50/50 py-2.5 pl-9 pr-3 text-sm text-slate-900 outline-none transition focus:border-indigo-500 focus:bg-white focus:ring-2 focus:ring-indigo-500/15"
                />
              </div>
            </div>

            <div
              v-if="errorMsg"
              class="rounded-xl border border-rose-200 bg-rose-50 px-3.5 py-2.5 text-xs font-medium text-rose-700"
            >
              {{ errorMsg }}
            </div>

            <button
              type="submit"
              :disabled="auth.loading"
              class="flex w-full items-center justify-center gap-2 rounded-xl bg-slate-900 px-4 py-2.5 text-sm font-semibold text-white shadow-sm transition hover:bg-indigo-600 disabled:opacity-60"
            >
              <span>{{ submitButtonLabel }}</span>
              <ArrowRight v-if="!auth.loading" class="h-4 w-4" />
            </button>

            <p
              v-if="auth.loading && (auth.retryAttempt > 0 || backendStatus !== 'online')"
              class="text-center text-[11px] text-slate-500"
            >
              云端演示实例首次唤醒可能需要 15–30 秒，系统会自动重试并完成登录。
            </p>
          </form>
        </div>

        <!-- Right Demo Credentials Panel -->
        <div class="border-t border-slate-200 bg-slate-950 p-7 text-slate-200 sm:p-9 md:col-span-6 md:border-l md:border-t-0">
          <div class="flex items-center gap-2 text-xs font-semibold uppercase tracking-wider text-indigo-400">
            <Sparkles class="h-4 w-4" />
            演示账号快捷填充 (Demo Credentials)
          </div>
          <p class="mt-2 text-xs leading-relaxed text-slate-400">
            以下为预置演示环境测试账号，点击任意角色卡片一键填充凭证，体验不同 RBAC 角色与人工审批流转。
          </p>

          <div class="mt-5 space-y-3">
            <button
              v-for="acc in demoAccounts"
              :key="acc.username"
              type="button"
              class="w-full rounded-xl border p-3.5 text-left transition"
              :class="
                username === acc.username
                  ? 'border-indigo-500 bg-indigo-500/15 ring-1 ring-indigo-500/40'
                  : 'border-slate-800 bg-slate-900/70 hover:border-slate-700 hover:bg-slate-900'
              "
              @click="fillDemo(acc)"
            >
              <div class="flex items-center justify-between gap-2">
                <span class="text-xs font-semibold text-white">{{ acc.display }}</span>
                <span class="tabular-nums-mono rounded bg-slate-800 px-2 py-0.5 text-[10px] font-semibold text-indigo-300">
                  {{ acc.role }}
                </span>
              </div>
              <p class="mt-1 text-[11px] leading-relaxed text-slate-400">{{ acc.desc }}</p>
              <div class="tabular-nums-mono mt-2 flex items-center gap-3 text-[11px] text-slate-300">
                <span>账号: <strong class="text-white">{{ acc.username }}</strong></span>
                <span>密码: <strong class="text-white">{{ acc.password }}</strong></span>
              </div>
            </button>
          </div>

          <div class="mt-5 flex items-start gap-2 rounded-lg border border-slate-800 bg-slate-900/50 p-3 text-[11px] text-slate-400">
            <Shield class="mt-0.5 h-4 w-4 shrink-0 text-emerald-400" />
            <span>演示凭证仅用于本地与预览演示环境，生产部署请通过环境变量与独立用户管理配置真实密码。</span>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>
