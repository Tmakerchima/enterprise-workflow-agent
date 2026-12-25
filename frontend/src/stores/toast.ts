import { defineStore } from 'pinia'
import { ref } from 'vue'

export interface ToastItem {
  id: number
  type: 'success' | 'error' | 'warning' | 'info'
  title: string
  message?: string
}

let nextId = 1

export const useToastStore = defineStore('toast', () => {
  const items = ref<ToastItem[]>([])

  function push(type: ToastItem['type'], title: string, message?: string, durationMs = 4200) {
    const id = nextId++
    items.value.push({ id, type, title, message })
    if (durationMs > 0) {
      window.setTimeout(() => remove(id), durationMs)
    }
    return id
  }

  function remove(id: number) {
    items.value = items.value.filter((t) => t.id !== id)
  }

  return {
    items,
    remove,
    success: (title: string, message?: string) => push('success', title, message),
    error: (title: string, message?: string) => push('error', title, message, 6000),
    warning: (title: string, message?: string) => push('warning', title, message, 5000),
    info: (title: string, message?: string) => push('info', title, message)
  }
})
