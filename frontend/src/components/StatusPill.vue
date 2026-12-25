<script setup lang="ts">
import { computed } from 'vue'
import { WORKFLOW_STATE_META, DOCUMENT_STATUS_META } from '@/utils/format'

const props = withDefaults(
  defineProps<{
    status: string
    kind?: 'workflow' | 'document' | 'step' | 'approval' | 'generic'
    showCode?: boolean
    size?: 'xs' | 'sm'
  }>(),
  {
    kind: 'workflow',
    showCode: false,
    size: 'sm'
  }
)

type Tone = 'indigo' | 'emerald' | 'amber' | 'rose' | 'sky' | 'slate' | 'violet'

const resolved = computed<{ text: string; code?: string; tone: Tone; pulse: boolean }>(() => {
  const s = props.status || 'UNKNOWN'
  if (props.kind === 'workflow') {
    const m = WORKFLOW_STATE_META[s]
    if (m) return { text: m.zh, code: m.label, tone: m.tone, pulse: !!m.pulse }
  }
  if (props.kind === 'document') {
    const m = DOCUMENT_STATUS_META[s]
    if (m) return { text: m.zh, code: s, tone: m.tone, pulse: s === 'MANUAL_REVIEW_REQUIRED' }
  }
  if (props.kind === 'step') {
    const map: Record<string, { text: string; tone: Tone; pulse?: boolean }> = {
      SUCCEEDED: { text: '成功', tone: 'emerald' },
      SUCCESS: { text: '成功', tone: 'emerald' },
      COMPLETED: { text: '已完成', tone: 'emerald' },
      RUNNING: { text: '执行中', tone: 'indigo', pulse: true },
      PENDING: { text: '待执行', tone: 'slate' },
      WAITING_HUMAN: { text: '等待人工', tone: 'amber', pulse: true },
      WAITING: { text: '等待中', tone: 'amber', pulse: true },
      PAUSED: { text: '已暂停', tone: 'amber', pulse: true },
      FAILED: { text: '失败', tone: 'rose' },
      SKIPPED: { text: '已跳过', tone: 'slate' }
    }
    const m = map[s]
    if (m) return { text: m.text, code: s, tone: m.tone, pulse: !!m.pulse }
  }
  if (props.kind === 'approval') {
    const map: Record<string, { text: string; tone: Tone; pulse?: boolean }> = {
      PENDING: { text: '待审批', tone: 'amber', pulse: true },
      APPROVED: { text: '已批准', tone: 'emerald' },
      REJECTED: { text: '已拒绝', tone: 'rose' },
      EXPIRED: { text: '已过期', tone: 'slate' },
      CANCELLED: { text: '已取消', tone: 'slate' }
    }
    const m = map[s]
    if (m) return { text: m.text, code: s, tone: m.tone, pulse: !!m.pulse }
  }
  // generic fallback
  const upper = s.toUpperCase()
  if (['SUCCESS', 'SUCCEEDED', 'PASSED', 'PASS', 'OK', 'UP', 'ACTIVE', 'COMPLETED'].includes(upper)) {
    return { text: s, tone: 'emerald', pulse: false }
  }
  if (['FAILED', 'FAIL', 'ERROR', 'REJECTED', 'DOWN'].includes(upper)) {
    return { text: s, tone: 'rose', pulse: false }
  }
  if (['PENDING', 'WARNING', 'WARN'].includes(upper)) {
    return { text: s, tone: 'amber', pulse: false }
  }
  return { text: s, tone: 'slate', pulse: false }
})

const toneClasses: Record<Tone, string> = {
  indigo: 'bg-indigo-50 text-indigo-700 ring-indigo-600/20',
  emerald: 'bg-emerald-50 text-emerald-700 ring-emerald-600/20',
  amber: 'bg-amber-50 text-amber-800 ring-amber-600/25',
  rose: 'bg-rose-50 text-rose-700 ring-rose-600/20',
  sky: 'bg-sky-50 text-sky-700 ring-sky-600/20',
  violet: 'bg-violet-50 text-violet-700 ring-violet-600/20',
  slate: 'bg-slate-100 text-slate-700 ring-slate-500/20'
}

const dotClasses: Record<Tone, string> = {
  indigo: 'bg-indigo-500',
  emerald: 'bg-emerald-500',
  amber: 'bg-amber-500',
  rose: 'bg-rose-500',
  sky: 'bg-sky-500',
  violet: 'bg-violet-500',
  slate: 'bg-slate-400'
}
</script>

<template>
  <span
    class="inline-flex items-center gap-1.5 rounded-full font-medium ring-1 ring-inset whitespace-nowrap"
    :class="[
      toneClasses[resolved.tone],
      size === 'xs' ? 'px-2 py-0.5 text-[11px]' : 'px-2.5 py-0.5 text-xs'
    ]"
  >
    <span class="relative flex h-1.5 w-1.5 shrink-0">
      <span
        v-if="resolved.pulse"
        class="absolute inline-flex h-full w-full animate-ping rounded-full opacity-75"
        :class="dotClasses[resolved.tone]"
      />
      <span class="relative inline-flex h-1.5 w-1.5 rounded-full" :class="dotClasses[resolved.tone]" />
    </span>
    <span>{{ resolved.text }}</span>
    <span
      v-if="showCode && resolved.code && resolved.code !== resolved.text"
      class="tabular-nums-mono text-[10px] opacity-70"
    >
      {{ resolved.code }}
    </span>
  </span>
</template>
