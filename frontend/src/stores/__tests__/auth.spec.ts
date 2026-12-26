import { describe, it, expect, vi, beforeEach } from 'vitest'
import { setActivePinia, createPinia } from 'pinia'
import { useAuthStore } from '@/stores/auth'
import { TOKEN_STORAGE_KEY } from '@/api/client'

describe('stores/auth', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
    vi.restoreAllMocks()
  })

  it('persists token and user profile on login and clears on logout', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response(
        JSON.stringify({
          accessToken: 'jwt-123',
          tokenType: 'Bearer',
          expiresInMs: 86400000,
          user: {
            id: 'u-1',
            username: 'admin',
            displayName: '陈志明（系统管理员）',
            email: 'admin@huaxin-tax.example',
            role: 'ADMIN',
            organizationId: 'org-1',
            organizationName: '华信财税服务有限公司'
          }
        }),
        { status: 200, headers: { 'Content-Type': 'application/json' } }
      )
    )

    const store = useAuthStore()
    expect(store.isAuthenticated).toBe(false)

    await store.login({ username: 'admin', password: 'demo-password' })
    expect(store.isAuthenticated).toBe(true)
    expect(store.isAdmin).toBe(true)
    expect(store.hasRole('ADMIN', 'OPERATOR')).toBe(true)
    expect(localStorage.getItem(TOKEN_STORAGE_KEY)).toBe('jwt-123')

    store.logout()
    expect(store.isAuthenticated).toBe(false)
    expect(store.user).toBeNull()
    expect(localStorage.getItem(TOKEN_STORAGE_KEY)).toBeNull()
  })

  it('retries login on transient 503 cold-start and tracks retryAttempt cleanly', async () => {
    const fetchSpy = vi
      .spyOn(globalThis, 'fetch')
      .mockResolvedValueOnce(new Response('Service Unavailable', { status: 503 }))
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            accessToken: 'jwt-retry-ok',
            tokenType: 'Bearer',
            expiresInMs: 86400000,
            user: {
              id: 'u-1',
              username: 'admin',
              displayName: '陈志明（系统管理员）',
              email: 'admin@huaxin-tax.example',
              role: 'ADMIN',
              organizationId: 'org-1',
              organizationName: '华信财税服务有限公司'
            }
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } }
        )
      )

    const observedAttempts: number[] = []
    const store = useAuthStore()

    await store.login(
      { username: 'admin', password: 'demo-password' },
      {
        retryDelayMs: 0,
        onRetry: (attempt) => {
          observedAttempts.push(attempt)
          expect(store.retryAttempt).toBe(attempt)
        }
      }
    )

    expect(fetchSpy).toHaveBeenCalledTimes(2)
    expect(observedAttempts).toEqual([1])
    expect(store.isAuthenticated).toBe(true)
    expect(store.loading).toBe(false)
    expect(store.retryAttempt).toBe(0)
  })
})
