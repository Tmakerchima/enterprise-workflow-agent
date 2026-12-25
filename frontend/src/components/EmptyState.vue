<script setup lang="ts">
import { Inbox } from 'lucide-vue-next'

defineProps<{
  title: string
  description?: string
}>()
</script>

<template>
  <div class="flex flex-col items-center justify-center rounded-xl border border-dashed border-slate-200 bg-white px-6 py-12 text-center">
    <div class="flex h-11 w-11 items-center justify-center rounded-xl bg-slate-100 text-slate-400">
      <slot name="icon">
        <Inbox class="h-5 w-5" />
      </slot>
    </div>
    <h3 class="mt-3 text-sm font-semibold text-slate-900">{{ title }}</h3>
    <p v-if="description" class="mt-1 max-w-md text-xs leading-relaxed text-slate-500">
      {{ description }}
    </p>
    <div v-if="$slots.action" class="mt-4">
      <slot name="action" />
    </div>
  </div>
</template>
