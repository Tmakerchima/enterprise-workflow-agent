import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { authApi } from '@/api/endpoints'
import { TOKEN_STORAGE_KEY, USER_STORAGE_KEY } from '@/api/client'
import type { LoginRequest, Role, UserProfileDto } from '@/types/api'

function loadStoredUser(): UserProfileDto | null {
  try {
    const raw = localStorage.getItem(USER_STORAGE_KEY)
    return raw ? (JSON.parse(raw) as UserProfileDto) : null
  } catch {
    return null
  }
}

export const useAuthStore = defineStore('auth', () => {
  const token = ref<string | null>(localStorage.getItem(TOKEN_STORAGE_KEY))
  const user = ref<UserProfileDto | null>(loadStoredUser())
  const loading = ref(false)
  const retryAttempt = ref(0)
  const initialized = ref(false)

  const isAuthenticated = computed(() => Boolean(token.value))
  const isAdmin = computed(() => user.value?.role === 'ADMIN')

  function setSession(accessToken: string, profile: UserProfileDto) {
    token.value = accessToken
    user.value = profile
    localStorage.setItem(TOKEN_STORAGE_KEY, accessToken)
    localStorage.setItem(USER_STORAGE_KEY, JSON.stringify(profile))
  }

  function clearSession() {
    token.value = null
    user.value = null
    localStorage.removeItem(TOKEN_STORAGE_KEY)
    localStorage.removeItem(USER_STORAGE_KEY)
  }

  async function login(
    credentials: LoginRequest,
    options?: {
      timeoutMs?: number
      retries?: number
      retryDelayMs?: number
      onRetry?: (attempt: number, reason: string) => void
    }
  ) {
    loading.value = true
    retryAttempt.value = 0
    try {
      const res = await authApi.login(credentials, {
        ...options,
        onRetry: (attempt, reason) => {
          retryAttempt.value = attempt
          options?.onRetry?.(attempt, reason)
        }
      })
      setSession(res.accessToken, res.user)
      initialized.value = true
      return res.user
    } finally {
      loading.value = false
      retryAttempt.value = 0
    }
  }

  async function hydrateSession() {
    if (!token.value) {
      initialized.value = true
      return null
    }
    try {
      const me = await authApi.me()
      user.value = me
      localStorage.setItem(USER_STORAGE_KEY, JSON.stringify(me))
      return me
    } catch {
      clearSession()
      return null
    } finally {
      initialized.value = true
    }
  }

  function hasRole(...roles: Role[]): boolean {
    if (!user.value) return false
    return roles.includes(user.value.role)
  }

  return {
    token,
    user,
    loading,
    retryAttempt,
    initialized,
    isAuthenticated,
    isAdmin,
    login,
    hydrateSession,
    logout: clearSession,
    hasRole
  }
})
