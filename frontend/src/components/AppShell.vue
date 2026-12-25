<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import {
  Workflow,
  LayoutDashboard,
  Building2,
  FileText,
  GitBranch,
  ShieldCheck,
  Terminal,
  Settings,
  LogOut,
  Menu,
  X,
  Play,
  Home
} from 'lucide-vue-next'
import { useAuthStore } from '@/stores/auth'
import { useToastStore } from '@/stores/toast'
import { approvalsApi, tasksApi } from '@/api/endpoints'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const toast = useToastStore()

const mobileOpen = ref(false)
const pendingApprovalCount = ref(0)
const runningDemo = ref(false)

const navItems = [
  { to: '/dashboard', label: '总览控制台', sub: 'Dashboard', icon: LayoutDashboard },
  { to: '/customers', label: '客户档案', sub: 'Customers', icon: Building2 },
  { to: '/documents', label: '资料中心', sub: 'Documents', icon: FileText },
  { to: '/tasks', label: '工作流任务', sub: 'Workflows', icon: GitBranch },
  { to: '/approvals', label: '人工审批中心', sub: 'Approvals', icon: ShieldCheck, badgeKey: 'approvals' },
  { to: '/logs', label: '执行日志与评估', sub: 'Observability', icon: Terminal },
  { to: '/settings', label: '系统配置', sub: 'Settings', icon: Settings }
]

const roleLabel = computed(() => {
  const r = auth.user?.role
  if (r === 'ADMIN') return 'ADMIN · 管理员'
  if (r === 'OPERATOR') return 'OPERATOR · 专员'
  if (r === 'ACCOUNTANT') return 'ACCOUNTANT · 主办会计'
  return r || ''
})

function isActive(path: string) {
  return route.path === path || route.path.startsWith(`${path}/`)
}

async function refreshPendingCount() {
  if (!auth.isAuthenticated) return
  try {
    const res = await approvalsApi.list({ status: 'PENDING', page: 0, size: 1 })
    pendingApprovalCount.value = res.totalElements
  } catch {
    // ignore transient badge fetch failure
  }
}

async function handleQuickDemoRun() {
  runningDemo.value = true
  try {
    const task = await tasksApi.demoRun()
    toast.success('Demo 工作流已触发执行', `任务 ${task.title} 已运行至 ${task.currentState}`)
    router.push(`/tasks/${task.id}`)
  } catch (err) {
    toast.error('触发 Demo 工作流失败', err instanceof Error ? err.message : '未知错误')
  } finally {
    runningDemo.value = false
  }
}

function handleLogout() {
  auth.logout()
  toast.info('已退出登录')
  router.push('/login')
}

onMounted(refreshPendingCount)
watch(() => route.fullPath, () => {
  mobileOpen.value = false
  refreshPendingCount()
})
</script>

<template>
  <div class="flex min-h-screen bg-slate-50 text-slate-900">
    <!-- Desktop Dark Sidebar Rail -->
    <aside class="hidden w-64 shrink-0 flex-col border-r border-slate-800 bg-slate-950 text-slate-300 lg:flex">
      <!-- Brand -->
      <div class="flex h-16 items-center gap-3 border-b border-slate-800/80 px-5">
        <div class="flex h-8 w-8 items-center justify-center rounded-lg bg-indigo-500/20 text-indigo-400 ring-1 ring-indigo-500/30">
          <Workflow class="h-5 w-5" />
        </div>
        <div class="min-w-0">
          <p class="truncate text-sm font-semibold tracking-tight text-white">Workflow Agent</p>
          <p class="truncate text-[11px] text-slate-400">{{ auth.user?.organizationName || '华信财税服务有限公司' }}</p>
        </div>
      </div>

      <!-- Nav Links -->
      <nav class="flex-1 space-y-1 overflow-y-auto px-3 py-4">
        <RouterLink
          v-for="item in navItems"
          :key="item.to"
          :to="item.to"
          class="group flex items-center justify-between rounded-xl px-3 py-2.5 text-sm font-medium transition"
          :class="
            isActive(item.to)
              ? 'bg-slate-800/90 text-white shadow-sm ring-1 ring-white/10'
              : 'text-slate-400 hover:bg-slate-900 hover:text-slate-100'
          "
        >
          <div class="flex items-center gap-3 min-w-0">
            <component
              :is="item.icon"
              class="h-4 w-4 shrink-0 transition"
              :class="isActive(item.to) ? 'text-indigo-400' : 'text-slate-500 group-hover:text-slate-300'"
            />
            <span class="truncate">{{ item.label }}</span>
          </div>
          <span
            v-if="item.badgeKey === 'approvals' && pendingApprovalCount > 0"
            class="tabular-nums-mono inline-flex h-5 min-w-[20px] items-center justify-center rounded-full bg-amber-500 px-1.5 text-[11px] font-bold text-slate-950"
          >
            {{ pendingApprovalCount }}
          </span>
        </RouterLink>
      </nav>

      <!-- Bottom Quick Links & User -->
      <div class="border-t border-slate-800/80 p-3 space-y-2.5">
        <RouterLink
          to="/"
          class="flex items-center gap-2.5 rounded-lg px-3 py-2 text-xs font-medium text-slate-400 transition hover:bg-slate-900 hover:text-slate-200"
        >
          <Home class="h-3.5 w-3.5" />
          返回产品介绍页 (Landing)
        </RouterLink>

        <div class="rounded-xl border border-slate-800 bg-slate-900/70 p-3">
          <div class="flex items-center justify-between gap-2">
            <div class="min-w-0">
              <p class="truncate text-xs font-semibold text-white">
                {{ auth.user?.displayName || auth.user?.username || '未登录' }}
              </p>
              <p class="tabular-nums-mono mt-0.5 truncate text-[10px] text-indigo-300">
                {{ roleLabel }}
              </p>
            </div>
            <button
              type="button"
              title="退出登录"
              class="rounded-lg p-1.5 text-slate-400 transition hover:bg-slate-800 hover:text-rose-400"
              @click="handleLogout"
            >
              <LogOut class="h-4 w-4" />
            </button>
          </div>
        </div>
      </div>
    </aside>

    <!-- Mobile Sidebar Drawer -->
    <div v-if="mobileOpen" class="fixed inset-0 z-50 flex lg:hidden">
      <div class="fixed inset-0 bg-slate-950/60 backdrop-blur-sm" @click="mobileOpen = false" />
      <aside class="relative z-10 flex w-64 flex-col bg-slate-950 text-slate-200 shadow-elevated">
        <div class="flex h-16 items-center justify-between border-b border-slate-800 px-5">
          <div class="flex items-center gap-2.5">
            <Workflow class="h-5 w-5 text-indigo-400" />
            <span class="text-sm font-semibold text-white">Workflow Agent</span>
          </div>
          <button type="button" class="rounded-lg p-1 text-slate-400 hover:bg-slate-800" @click="mobileOpen = false">
            <X class="h-5 w-5" />
          </button>
        </div>
        <nav class="flex-1 space-y-1 p-3">
          <RouterLink
            v-for="item in navItems"
            :key="item.to"
            :to="item.to"
            class="flex items-center justify-between rounded-xl px-3 py-2.5 text-sm font-medium"
            :class="isActive(item.to) ? 'bg-slate-800 text-white' : 'text-slate-400 hover:bg-slate-900 hover:text-white'"
          >
            <div class="flex items-center gap-3">
              <component :is="item.icon" class="h-4 w-4" />
              <span>{{ item.label }}</span>
            </div>
            <span
              v-if="item.badgeKey === 'approvals' && pendingApprovalCount > 0"
              class="tabular-nums-mono rounded-full bg-amber-500 px-1.5 py-0.5 text-[11px] font-bold text-slate-950"
            >
              {{ pendingApprovalCount }}
            </span>
          </RouterLink>
        </nav>
        <div class="border-t border-slate-800 p-3">
          <button
            type="button"
            class="flex w-full items-center justify-center gap-2 rounded-lg bg-slate-800 py-2 text-xs font-medium text-slate-200 hover:bg-rose-600"
            @click="handleLogout"
          >
            <LogOut class="h-3.5 w-3.5" /> 退出登录
          </button>
        </div>
      </aside>
    </div>

    <!-- Main Workspace Area -->
    <div class="flex min-w-0 flex-1 flex-col">
      <!-- Top Bar -->
      <header class="sticky top-0 z-20 flex h-16 items-center justify-between border-b border-slate-200/80 bg-white/90 px-4 backdrop-blur-md sm:px-6 lg:px-8">
        <div class="flex items-center gap-3">
          <button
            type="button"
            class="rounded-lg p-2 text-slate-500 hover:bg-slate-100 lg:hidden"
            @click="mobileOpen = true"
          >
            <Menu class="h-5 w-5" />
          </button>
          <div class="hidden items-center gap-2 text-xs text-slate-500 sm:flex">
            <span class="inline-flex h-2 w-2 rounded-full bg-emerald-500" />
            <span>租户隔离：</span>
            <strong class="font-medium text-slate-800">{{ auth.user?.organizationName || '华信财税服务有限公司' }}</strong>
            <span class="text-slate-300">|</span>
            <span class="rounded bg-amber-50 px-2 py-0.5 text-[11px] font-medium text-amber-800 ring-1 ring-inset ring-amber-600/20">
              Demo Adapter · 站内持久化通知
            </span>
          </div>
        </div>

        <div class="flex items-center gap-2.5">
          <button
            type="button"
            :disabled="runningDemo"
            class="inline-flex items-center gap-1.5 rounded-lg bg-indigo-600 px-3.5 py-2 text-xs font-semibold text-white shadow-subtle transition hover:bg-indigo-700 disabled:opacity-60"
            @click="handleQuickDemoRun"
          >
            <Play class="h-3.5 w-3.5" />
            {{ runningDemo ? '正在启动...' : '一键运行 Demo 工作流' }}
          </button>
        </div>
      </header>

      <!-- Page Viewport -->
      <main class="mx-auto w-full max-w-[1440px] flex-1 px-4 py-6 sm:px-6 lg:px-8">
        <slot />
      </main>
    </div>
  </div>
</template>
