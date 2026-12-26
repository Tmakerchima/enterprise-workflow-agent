<script setup lang="ts">
import { onMounted } from 'vue'
import { RouterLink } from 'vue-router'
import {
  Workflow,
  ShieldCheck,
  Sparkles,
  RefreshCw,
  ArrowRight,
  FileCheck2,
  UserCheck,
  Terminal,
  CheckCircle2,
  Layers,
  Cpu
} from 'lucide-vue-next'
import { healthApi } from '@/api/endpoints'

onMounted(() => {
  // Silent non-blocking warm-up ping so cloud backend wakes up before user opens Login/Dashboard
  void healthApi.get({ timeoutMs: 25_000, retries: 1 }).catch(() => {})
})

const pipelinePreview = [
  { step: '01', code: 'INSPECT_DOCUMENTS', title: '文件解析与损坏/重复检测', status: 'done' },
  { step: '02', code: 'CLASSIFY_DOCUMENTS', title: 'Spring AI 结构化分类与置信度评估', status: 'done' },
  { step: '03', code: 'VALIDATE_COMPLETENESS', title: '比对月度清单生成缺件报告', status: 'done' },
  { step: '04', code: 'HUMAN_APPROVAL', title: 'HITL 强制人工审批门禁 (不可绕过)', status: 'waiting' },
  { step: '05', code: 'WAIT_FOR_UPLOAD → RECHECK', title: '客户补交资料自动复核直至结案', status: 'pending' }
]

const pillars = [
  {
    icon: Workflow,
    title: '确定性持久化状态机',
    tag: 'Deterministic Engine',
    desc: '13 步显式状态迁移与步骤级持久化快照，拒绝黑盒 Agent 漂移；每次工具调用均带幂等键，防止重复催交或状态错乱。'
  },
  {
    icon: ShieldCheck,
    title: '强制 Human-in-the-Loop 门禁',
    tag: 'Non-Bypassable HITL',
    desc: '客户催交通知、资料齐备结案、敏感档案修改与状态覆盖四大高风险动作在后端强校验，未经批准严禁执行。'
  },
  {
    icon: Sparkles,
    title: 'Spring AI + 确定性降级双模式',
    tag: 'Structured Output',
    desc: '支持 OpenAI 兼容模型实时分类与话术生成，同时内置零外网依赖的确定性 Demo 引擎，完整记录 Token 与耗时指标。'
  },
  {
    icon: RefreshCw,
    title: '崩溃恢复与 8 场景自动化评估',
    tag: 'Crash Recovery & Eval',
    desc: '服务重启自动扫描中断任务并安全续跑，内置 8 项端到端 Agent 可靠性评估套件，量化分类准确率与合规护栏表现。'
  }
]
</script>

<template>
  <div class="min-h-screen bg-slate-50 text-slate-900">
    <!-- Top Nav -->
    <header class="sticky top-0 z-30 border-b border-slate-200/80 bg-white/85 backdrop-blur-md">
      <div class="mx-auto flex h-16 max-w-7xl items-center justify-between px-4 sm:px-6 lg:px-8">
        <div class="flex items-center gap-2.5">
          <div class="flex h-9 w-9 items-center justify-center rounded-xl bg-slate-900 text-white shadow-sm">
            <Workflow class="h-5 w-5 text-indigo-400" />
          </div>
          <div>
            <span class="block text-sm font-bold tracking-tight text-slate-900">Enterprise Workflow Agent</span>
            <span class="block text-[11px] text-slate-500">企业财税资料交接 · 智能编排平台</span>
          </div>
        </div>
        <div class="flex items-center gap-3">
          <RouterLink
            to="/login"
            class="rounded-lg px-3.5 py-2 text-sm font-medium text-slate-600 transition hover:bg-slate-100 hover:text-slate-900"
          >
            登录工作台
          </RouterLink>
          <RouterLink
            to="/dashboard"
            class="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-4 py-2 text-sm font-medium text-white shadow-sm transition hover:bg-indigo-600"
          >
            进入 Demo 工作台
            <ArrowRight class="h-4 w-4" />
          </RouterLink>
        </div>
      </div>
    </header>

    <!-- Hero -->
    <section class="relative overflow-hidden border-b border-slate-200/70 bg-white">
      <div
        class="pointer-events-none absolute inset-0 opacity-40"
        style="background-image: radial-gradient(#cbd5e1 1px, transparent 1px); background-size: 24px 24px;"
      />
      <div class="relative mx-auto grid max-w-7xl gap-12 px-4 py-16 sm:px-6 lg:grid-cols-12 lg:items-center lg:px-8 lg:py-24">
        <div class="lg:col-span-6">
          <div class="inline-flex items-center gap-2 rounded-full border border-indigo-200 bg-indigo-50 px-3 py-1 text-xs font-semibold text-indigo-700">
            <Cpu class="h-3.5 w-3.5" />
            Spring Boot 3 · Spring AI · Vue 3 · 确定性工作流引擎
          </div>
          <h1 class="mt-5 text-3xl font-bold tracking-tight text-slate-900 sm:text-5xl sm:leading-[1.12]">
            让财税月度资料交接
            <span class="bg-gradient-to-r from-indigo-600 to-sky-600 bg-clip-text text-transparent">
              可控、可审、可恢复
            </span>
          </h1>
          <p class="mt-5 text-base leading-relaxed text-slate-600 sm:text-lg">
            专为财税代理与企业财务团队打造的 AI 业务流程自动化平台。自动完成银行流水、发票、工资表等月度凭证的巡检、分类、缺件核查与催交起草，并通过不可绕过的
            <strong class="font-semibold text-slate-900">人工审批门禁</strong>与<strong class="font-semibold text-slate-900">全链路可观测审计</strong>保障企业级合规。
          </p>

          <div class="mt-8 flex flex-wrap items-center gap-3.5">
            <RouterLink
              to="/dashboard"
              class="inline-flex items-center gap-2 rounded-xl bg-indigo-600 px-5 py-3 text-sm font-semibold text-white shadow-card transition hover:bg-indigo-700"
            >
              立即体验一键 Demo 工作流
              <ArrowRight class="h-4 w-4" />
            </RouterLink>
            <RouterLink
              to="/login"
              class="inline-flex items-center gap-2 rounded-xl border border-slate-200 bg-white px-5 py-3 text-sm font-semibold text-slate-700 shadow-subtle transition hover:border-slate-300 hover:bg-slate-50"
            >
              使用演示账号登录
            </RouterLink>
          </div>

          <div class="mt-8 flex flex-wrap items-center gap-6 border-t border-slate-100 pt-6 text-xs text-slate-500">
            <span class="inline-flex items-center gap-1.5">
              <CheckCircle2 class="h-4 w-4 text-emerald-500" /> 5 家内置演示客户
            </span>
            <span class="inline-flex items-center gap-1.5">
              <UserCheck class="h-4 w-4 text-amber-500" /> 4 类强制人工审批门禁
            </span>
            <span class="inline-flex items-center gap-1.5">
              <Terminal class="h-4 w-4 text-indigo-500" /> 8 项自动化 Agent 评估场景
            </span>
          </div>
        </div>

        <!-- Visual Workflow Pipeline Preview Card -->
        <div class="lg:col-span-6">
          <div class="rounded-2xl border border-slate-200 bg-slate-950 p-5 text-slate-100 shadow-elevated">
            <div class="flex items-center justify-between border-b border-slate-800 pb-3.5">
              <div class="flex items-center gap-2">
                <span class="h-2.5 w-2.5 rounded-full bg-rose-500/80" />
                <span class="h-2.5 w-2.5 rounded-full bg-amber-400/80" />
                <span class="h-2.5 w-2.5 rounded-full bg-emerald-400/80" />
                <span class="tabular-nums-mono ml-2 text-xs text-slate-400">workflow-engine · 2026-12 月度资料交接</span>
              </div>
              <span class="inline-flex items-center gap-1.5 rounded-full bg-amber-500/15 px-2.5 py-0.5 text-[11px] font-medium text-amber-300 ring-1 ring-amber-400/30">
                <span class="h-1.5 w-1.5 animate-pulse rounded-full bg-amber-400" />
                HUMAN_APPROVAL
              </span>
            </div>

            <div class="mt-4 space-y-2.5">
              <div
                v-for="item in pipelinePreview"
                :key="item.step"
                class="flex items-center justify-between rounded-xl border px-3.5 py-2.5 transition"
                :class="
                  item.status === 'done'
                    ? 'border-emerald-500/20 bg-emerald-500/5'
                    : item.status === 'waiting'
                      ? 'border-amber-400/40 bg-amber-500/10'
                      : 'border-slate-800 bg-slate-900/60'
                "
              >
                <div class="flex items-center gap-3 min-w-0">
                  <span
                    class="tabular-nums-mono flex h-6 w-6 shrink-0 items-center justify-center rounded-md text-[11px] font-semibold"
                    :class="
                      item.status === 'done'
                        ? 'bg-emerald-500/20 text-emerald-300'
                        : item.status === 'waiting'
                          ? 'bg-amber-500/25 text-amber-200'
                          : 'bg-slate-800 text-slate-400'
                    "
                  >
                    {{ item.step }}
                  </span>
                  <div class="min-w-0">
                    <p class="truncate text-xs font-semibold text-slate-100">{{ item.title }}</p>
                    <p class="tabular-nums-mono truncate text-[10px] text-slate-400">{{ item.code }}</p>
                  </div>
                </div>
                <span
                  class="tabular-nums-mono shrink-0 rounded px-2 py-0.5 text-[10px] font-medium"
                  :class="
                    item.status === 'done'
                      ? 'text-emerald-300'
                      : item.status === 'waiting'
                        ? 'bg-amber-400/20 text-amber-200'
                        : 'text-slate-500'
                  "
                >
                  {{ item.status === 'done' ? 'SUCCEEDED' : item.status === 'waiting' ? 'PAUSED · HITL' : 'PENDING' }}
                </span>
              </div>
            </div>

            <div class="mt-4 flex items-center justify-between rounded-xl border border-slate-800 bg-slate-900/90 px-3.5 py-2.5 text-xs">
              <div class="flex items-center gap-2 text-slate-300">
                <FileCheck2 class="h-4 w-4 text-indigo-400" />
                <span>检测到缺失 <strong class="text-white">银行流水 / 工资表</strong>，已安全暂停等待审批</span>
              </div>
              <span class="tabular-nums-mono text-[11px] text-emerald-400">idempotent ✓</span>
            </div>
          </div>
        </div>
      </div>
    </section>

    <!-- Problem vs Solution -->
    <section class="mx-auto max-w-7xl px-4 py-16 sm:px-6 lg:px-8">
      <div class="grid gap-6 md:grid-cols-2">
        <div class="rounded-2xl border border-slate-200 bg-white p-6 shadow-subtle">
          <span class="inline-flex items-center rounded-md bg-rose-50 px-2.5 py-1 text-xs font-semibold text-rose-700">
            传统月度财税交接痛点
          </span>
          <h2 class="mt-3 text-lg font-semibold text-slate-900">人工核对繁琐、误发风险高、过程无法追踪</h2>
          <ul class="mt-4 space-y-2.5 text-sm text-slate-600">
            <li class="flex items-start gap-2">
              <span class="mt-1.5 h-1.5 w-1.5 shrink-0 rounded-full bg-rose-400" />
              每月需人工核对几十家客户的银行流水、发票、购销明细与工资表，耗时极长。
            </li>
            <li class="flex items-start gap-2">
              <span class="mt-1.5 h-1.5 w-1.5 shrink-0 rounded-full bg-rose-400" />
              客户常上传损坏文件、重复文件或跨账期文件，传统脚本极易漏判或误报。
            </li>
            <li class="flex items-start gap-2">
              <span class="mt-1.5 h-1.5 w-1.5 shrink-0 rounded-full bg-rose-400" />
              纯 LLM 自由循环 Agent 缺乏状态边界，容易越权外发通知或崩溃后丢失进度。
            </li>
          </ul>
        </div>
        <div class="rounded-2xl border border-indigo-200 bg-indigo-50/40 p-6 shadow-subtle">
          <span class="inline-flex items-center rounded-md bg-indigo-100 px-2.5 py-1 text-xs font-semibold text-indigo-700">
            Enterprise Workflow Agent 方案
          </span>
          <h2 class="mt-3 text-lg font-semibold text-slate-900">AI 智能判断 + 确定性引擎 + 人工门禁闭环</h2>
          <ul class="mt-4 space-y-2.5 text-sm text-slate-700">
            <li class="flex items-start gap-2">
              <span class="mt-1.5 h-1.5 w-1.5 shrink-0 rounded-full bg-indigo-500" />
              上传即自动完成文本提取、SHA-256 去重、损坏/账期校验与结构化 AI 分类。
            </li>
            <li class="flex items-start gap-2">
              <span class="mt-1.5 h-1.5 w-1.5 shrink-0 rounded-full bg-indigo-500" />
              低置信度文档自动切入人工复核队列；对外通知与结案均须经审批中心确认。
            </li>
            <li class="flex items-start gap-2">
              <span class="mt-1.5 h-1.5 w-1.5 shrink-0 rounded-full bg-indigo-500" />
              每一步状态、工具调用、LLM Token 与操作审计全部落库，支持实时可视追踪与断点恢复。
            </li>
          </ul>
        </div>
      </div>
    </section>

    <!-- Architecture Pillars -->
    <section class="border-t border-slate-200/80 bg-white py-16">
      <div class="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8">
        <div class="flex items-center gap-2 text-xs font-semibold uppercase tracking-wider text-indigo-600">
          <Layers class="h-4 w-4" />
          Core Architecture Highlights
        </div>
        <h2 class="mt-2 text-2xl font-bold tracking-tight text-slate-900">为生产可靠性设计的四层架构基石</h2>
        <div class="mt-8 grid gap-5 sm:grid-cols-2 lg:grid-cols-4">
          <div
            v-for="item in pillars"
            :key="item.title"
            class="flex flex-col rounded-2xl border border-slate-200 bg-slate-50/50 p-5 transition hover:border-indigo-200 hover:bg-white hover:shadow-card"
          >
            <div class="flex h-10 w-10 items-center justify-center rounded-xl bg-slate-900 text-indigo-400">
              <component :is="item.icon" class="h-5 w-5" />
            </div>
            <span class="tabular-nums-mono mt-4 text-[11px] font-semibold uppercase tracking-wider text-indigo-600">
              {{ item.tag }}
            </span>
            <h3 class="mt-1 text-base font-semibold text-slate-900">{{ item.title }}</h3>
            <p class="mt-2 text-xs leading-relaxed text-slate-600">{{ item.desc }}</p>
          </div>
        </div>
      </div>
    </section>

    <!-- Footer CTA -->
    <footer class="border-t border-slate-200 bg-slate-950 py-10 text-slate-400">
      <div class="mx-auto flex max-w-7xl flex-col items-center justify-between gap-4 px-4 sm:flex-row sm:px-6 lg:px-8">
        <div>
          <p class="text-sm font-semibold text-white">Enterprise Workflow Agent</p>
          <p class="mt-0.5 text-xs text-slate-400">Demo Notification Adapter 已启用：所有客户通知均持久化于本地系统，不会向外部真实发送邮件。</p>
        </div>
        <RouterLink
          to="/dashboard"
          class="inline-flex items-center gap-2 rounded-xl bg-indigo-500 px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-indigo-400"
        >
          进入工作台体验
          <ArrowRight class="h-4 w-4" />
        </RouterLink>
      </div>
    </footer>
  </div>
</template>
