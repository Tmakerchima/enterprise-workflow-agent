import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import {
  ApiError,
  apiRequest,
  buildQueryString,
  normalizeApiBaseUrl,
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

  it('strips accidental leading UTF-8 BOM and trailing slashes from VITE_API_BASE_URL', () => {
    expect(normalizeApiBaseUrl('\uFEFF/api/v1/')).toBe('/api/v1')
    expect(normalizeApiBaseUrl('\uFEFF https://example.com/api/v1/// ')).toBe(
      'https://example.com/api/v1'
    )
    expect(normalizeApiBaseUrl(undefined)).toBe('/api/v1')
    expect(normalizeApiBaseUrl('   ')).toBe('/api/v1')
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
    expect(init?.signal).toBeInstanceOf(AbortSignal)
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

    await expect(apiRequest('/tasks', { retries: 0 })).rejects.toBeInstanceOf(ApiError)
    expect(onUnauthorized).toHaveBeenCalledTimes(1)
  })

  it('aborts hung requests via AbortController timeout and throws friendly timeout error', async () => {
    vi.spyOn(globalThis, 'fetch').mockImplementation(
      (_input, init) =>
        new Promise((_resolve, reject) => {
          init?.signal?.addEventListener('abort', () => {
            const abortErr = new Error('The operation was aborted')
            abortErr.name = 'AbortError'
            reject(abortErr)
          })
        })
    )

    const onRetry = vi.fn()
    await expect(
      apiRequest('/health', {
        auth: false,
        timeoutMs: 25,
        retries: 1,
        retryDelayMs: 0,
        onRetry
      })
    ).rejects.toMatchObject({
      name: 'ApiError',
      status: 0,
      code: 'REQUEST_TIMEOUT',
      message: '连接后端超时（可能正在冷启动），请等待几秒后重试'
    })
    expect(onRetry).toHaveBeenCalledTimes(1)
    expect(onRetry).toHaveBeenCalledWith(1, 'timeout')
  })

  it('retries transient 502/504 cold-start responses on GET and /auth/login and succeeds', async () => {
    const fetchSpy = vi
      .spyOn(globalThis, 'fetch')
      .mockResolvedValueOnce(new Response('Bad Gateway', { status: 502 }))
      .mockResolvedValueOnce(new Response('Gateway Timeout', { status: 504 }))
      .mockResolvedValueOnce(
        new Response(JSON.stringify({ status: 'UP' }), {
          status: 200,
          headers: { 'Content-Type': 'application/json' }
        })
      )

    const onRetry = vi.fn()
    const result = await apiRequest<{ status: string }>('/auth/login', {
      method: 'POST',
      body: { username: 'admin', password: 'demo' },
      auth: false,
      retryDelayMs: 0,
      onRetry
    })

    expect(result).toEqual({ status: 'UP' })
    expect(fetchSpy).toHaveBeenCalledTimes(3)
    expect(onRetry).toHaveBeenNthCalledWith(1, 1, 'http_502')
    expect(onRetry).toHaveBeenNthCalledWith(2, 2, 'http_504')
  })

  it('does NOT automatically retry non-idempotent POST endpoints on 502', async () => {
    const fetchSpy = vi
      .spyOn(globalThis, 'fetch')
      .mockResolvedValue(new Response('Bad Gateway', { status: 502 }))

    await expect(
      apiRequest('/tasks', { method: 'POST', body: { title: 'Test' }, retryDelayMs: 0 })
    ).rejects.toMatchObject({
      status: 502,
      code: 'SERVICE_UNAVAILABLE'
    })
    expect(fetchSpy).toHaveBeenCalledTimes(1)
  })
})
