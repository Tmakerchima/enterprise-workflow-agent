import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import {
  ApiError,
  apiRequest,
  buildQueryString,
  setUnauthorizedHandler,
  TOKEN_STORAGE_KEY
} from '@/api/client'

describe('api/client', () => {
  beforeEach(() => {
    localStorage.clear()
    vi.restoreAllMocks()
  })

  afterEach(() => {
    setUnauthorizedHandler(() => {})
  })

  it('builds clean query strings ignoring empty/null/undefined values', () => {
    const qs = buildQueryString({
      customerId: 'abc',
      status: '',
      page: 0,
      size: 20,
      ignored: undefined,
      alsoIgnored: null
    })
    expect(qs).toBe('?customerId=abc&page=0&size=20')
    expect(buildQueryString({})).toBe('')
  })

  it('injects Authorization Bearer token when stored and parses JSON response', async () => {
    localStorage.setItem(TOKEN_STORAGE_KEY, 'jwt-demo-token')
    const fetchSpy = vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response(JSON.stringify({ ok: true }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' }
      })
    )

    const result = await apiRequest<{ ok: boolean }>('/health')
    expect(result).toEqual({ ok: true })
    expect(fetchSpy).toHaveBeenCalledTimes(1)
    const [, init] = fetchSpy.mock.calls[0]
    expect((init?.headers as Record<string, string>).Authorization).toBe('Bearer jwt-demo-token')
  })

  it('throws typed ApiError with code and message from canonical error envelope', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response(
        JSON.stringify({
          timestamp: '2026-12-25T10:30:00Z',
          status: 409,
          error: 'Conflict',
          message: 'Human approval required',
          path: '/api/v1/tasks/123/run',
          code: 'APPROVAL_REQUIRED'
        }),
        {
          status: 409,
          headers: { 'Content-Type': 'application/json' }
        }
      )
    )

    await expect(apiRequest('/tasks/123/run', { method: 'POST' })).rejects.toMatchObject({
      name: 'ApiError',
      status: 409,
      code: 'APPROVAL_REQUIRED',
      message: 'Human approval required'
    })
  })

  it('invokes unauthorized handler on 401 for authenticated requests', async () => {
    const onUnauthorized = vi.fn()
    setUnauthorizedHandler(onUnauthorized)
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response(JSON.stringify({ status: 401, message: 'Token expired', code: 'UNAUTHORIZED' }), {
        status: 401,
        headers: { 'Content-Type': 'application/json' }
      })
    )

    await expect(apiRequest('/tasks')).rejects.toBeInstanceOf(ApiError)
    expect(onUnauthorized).toHaveBeenCalledTimes(1)
  })
})
