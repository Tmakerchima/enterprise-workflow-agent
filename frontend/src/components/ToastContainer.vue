<script setup lang="ts">
import { useToastStore } from '@/stores/toast'
import { CheckCircle2, AlertCircle, AlertTriangle, Info, X } from 'lucide-vue-next'

const toast = useToastStore()

const styles = {
  success: 'border-emerald-200 bg-emerald-50/95 text-emerald-950',
  error: 'border-rose-200 bg-rose-50/95 text-rose-950',
  warning: 'border-amber-200 bg-amber-50/95 text-amber-950',
  info: 'border-indigo-200 bg-indigo-50/95 text-indigo-950'
}

const iconColor = {
  success: 'text-emerald-600',
  error: 'text-rose-600',
  warning: 'text-amber-600',
  info: 'text-indigo-600'
}
</script>

<template>
  <div class="pointer-events-none fixed right-5 top-5 z-50 flex w-96 max-w-[calc(100vw-2.5rem)] flex-col gap-2.5">
    <TransitionGroup
      enter-active-class="transition duration-200 ease-out"
      enter-from-class="translate-x-4 opacity-0"
      enter-to-class="translate-x-0 opacity-100"
      leave-active-class="transition duration-150 ease-in"
      leave-from-class="translate-x-0 opacity-100"
      leave-to-class="translate-x-4 opacity-0"
    >
      <div
        v-for="item in toast.items"
        :key="item.id"
        class="pointer-events-auto flex items-start gap-3 rounded-xl border p-3.5 shadow-elevated backdrop-blur-sm"
        :class="styles[item.type]"
      >
        <CheckCircle2 v-if="item.type === 'success'" class="mt-0.5 h-4 w-4 shrink-0" :class="iconColor.success" />
        <AlertCircle v-else-if="item.type === 'error'" class="mt-0.5 h-4 w-4 shrink-0" :class="iconColor.error" />
        <AlertTriangle v-else-if="item.type === 'warning'" class="mt-0.5 h-4 w-4 shrink-0" :class="iconColor.warning" />
        <Info v-else class="mt-0.5 h-4 w-4 shrink-0" :class="iconColor.info" />
        <div class="min-w-0 flex-1">
          <p class="text-sm font-semibold leading-5">{{ item.title }}</p>
          <p v-if="item.message" class="mt-0.5 text-xs opacity-85 leading-relaxed break-words">{{ item.message }}</p>
        </div>
        <button
          type="button"
          class="rounded-md p-0.5 opacity-60 transition hover:bg-black/5 hover:opacity-100"
          @click="toast.remove(item.id)"
        >
          <X class="h-3.5 w-3.5" />
        </button>
      </div>
    </TransitionGroup>
  </div>
</template>
