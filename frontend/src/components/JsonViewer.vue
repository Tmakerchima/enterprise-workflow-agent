<script setup lang="ts">
import { computed, ref } from 'vue'
import { Copy, Check } from 'lucide-vue-next'
import { safeJsonParse } from '@/utils/format'

const props = withDefaults(
  defineProps<{
    data: unknown
    maxHeight?: string
    title?: string
  }>(),
  {
    maxHeight: '220px'
  }
)

const copied = ref(false)

const formatted = computed(() => {
  const parsed = safeJsonParse(props.data as string | Record<string, unknown> | null)
  if (parsed === null || parsed === undefined) return '—'
  if (typeof parsed === 'string') return parsed
  try {
    return JSON.stringify(parsed, null, 2)
  } catch {
    return String(parsed)
  }
})

async function copy() {
  try {
    await navigator.clipboard.writeText(formatted.value)
    copied.value = true
    window.setTimeout(() => (copied.value = false), 1500)
  } catch {
    // ignore clipboard errors
  }
}
</script>

<template>
  <div class="overflow-hidden rounded-lg border border-slate-200 bg-slate-950 text-slate-100">
    <div v-if="title" class="flex items-center justify-between border-b border-slate-800 px-3 py-1.5">
      <span class="text-[11px] font-medium uppercase tracking-wider text-slate-400">{{ title }}</span>
      <button
        type="button"
        class="inline-flex items-center gap-1 rounded px-1.5 py-0.5 text-[11px] text-slate-400 transition hover:bg-slate-800 hover:text-slate-100"
        @click="copy"
      >
        <Check v-if="copied" class="h-3 w-3 text-emerald-400" />
        <Copy v-else class="h-3 w-3" />
        {{ copied ? '已复制' : '复制' }}
      </button>
    </div>
    <pre
      class="tabular-nums-mono overflow-auto p-3 text-xs leading-relaxed text-slate-200 whitespace-pre-wrap break-all"
      :style="{ maxHeight }"
    >{{ formatted }}</pre>
  </div>
</template>
