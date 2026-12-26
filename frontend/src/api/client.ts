import type { ApiErrorEnvelope } from '@/types/api'

export function normalizeApiBaseUrl(raw?: string | null): string {
  const cleaned = (raw ?? '/api/v1').replace(/^\uFEFF/, '').trim().replace(/\/+$/, '')
  return cleaned || '/api/v1'
}

export const API_BASE_URL = normalizeApiBaseUrl(import.meta.env.VITE_API_BASE_URL)
export const TOKEN_STORAGE_KEY = 'ewa_access_token'
export const USER_STORAGE_KEY = 'ewa_user_profile'

export const DEFAULT_TIMEOUT_MS = 30_000
export const DEFAULT_COLD_START_RETRIES = 2
export const DEFAULT_RETRY_DELAY_MS = 1_500

const TRANSIENT_COLD_START_STATUSES = new Set([502, 503, 504])

export class ApiError extends Error {
  status: number
  code?: string
  path?: string
  timestamp?: string
  raw?: unknown

  constructor(
    message: string,
    status: number,
    opts?: { code?: string; path?: string; timestamp?: string; raw?: unknown }
  ) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = opts?.code
    this.path = opts?.path
    this.timestamp = opts?.timestamp
    this.raw = opts?.raw
  }
}

let unauthorizedHandler: (() => void) | null = null

export function setUnauthorizedHandler(handler: () => void) {
  unauthorizedHandler = handler
}

export function getStoredToken(): string | null {
  try {
    return localStorage.getItem(TOKEN_STORAGE_KEY)
  } catch {
    return null
  }
}

export function buildQueryString(
  params?: Record<string, string | number | boolean | undefined | null>
): string {
  if (!params) return ''
  const search = new URLSearchParams()
  for (const [k, v] of Object.entries(params)) {
    if (v !== undefined && v !== null && v !== '') {
      search.set(k, String(v))
    }
  }
  const str = search.toString()
  return str ? `?${str}` : ''
}

function isAbortError(err: unknown, signal?: AbortSignal): boolean {
  if (signal?.aborted) return true
  if (!err || typeof err !== 'object') return false
  return (err as { name?: string }).name === 'AbortError'
}

function sleep(ms: number): Promise<void> {
  if (ms <= 0) return Promise.resolve()
  return new Promise((resolve) => {
    globalThis.setTimeout(resolve, ms)
  })
}

async function parseErrorResponse(res: Response): Promise<ApiError> {
  const contentType = res.headers.get('content-type') || ''
  if (contentType.includes('application/json')) {
    try {
      const body = (await res.json()) as Partial<ApiErrorEnvelope>
      const msg = body.message || body.error || `请求失败 (${res.status})`
      return new ApiError(msg, res.status, {
        code: body.code,
        path: body.path,
        timestamp: body.timestamp,
        raw: body
      })
    } catch {
      // fall through
    }
  }
  const text = await res.text().catch(() => '')
  if (TRANSIENT_COLD_START_STATUSES.has(res.status)) {
    return new ApiError(
      '连接后端超时或服务正在冷启动，请等待几秒后重试',
      res.status,
      { code: 'SERVICE_UNAVAILABLE', raw: text }
    )
  }
  return new ApiError(text || `请求失败 (${res.status})`, res.status)
}

export interface RequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
  body?: unknown
  query?: Record<string, string | number | boolean | undefined | null>
  auth?: boolean
  headers?: Record<string, string>
  timeoutMs?: number
  retries?: number
  retryDelayMs?: number
  onRetry?: (attempt: number, reason: string) => void
}

function resolveMaxRetries(method: string, path: string, explicitRetries?: number): number {
  if (typeof explicitRetries === 'number') {
    return Math.max(0, explicitRetries)
  }
  if (method === 'GET' || path === '/auth/login') {
    return DEFAULT_COLD_START_RETRIES
  }
  return 0
}

export async function apiRequest<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const {
    method = 'GET',
    body,
    query,
    auth = true,
    headers = {},
    timeoutMs = DEFAULT_TIMEOUT_MS,
    retries,
    retryDelayMs = DEFAULT_RETRY_DELAY_MS,
    onRetry
  } = options

  const url = `${API_BASE_URL}${path}${buildQueryString(query)}`
  const maxRetries = resolveMaxRetries(method, path, retries)

  const reqHeaders: Record<string, string> = { ...headers }
  if (auth) {
    const token = getStoredToken()
    if (token) {
      reqHeaders.Authorization = `Bearer ${token}`
    }
  }

  let fetchBody: BodyInit | undefined
  if (body instanceof FormData) {
    fetchBody = body
  } else if (body !== undefined) {
    reqHeaders['Content-Type'] = 'application/json; charset=UTF-8'
    fetchBody = JSON.stringify(body)
  }

  let attempt = 0
  while (true) {
    const controller = new AbortController()
    const timer =
      timeoutMs > 0
        ? globalThis.setTimeout(() => {
            controller.abort()
          }, timeoutMs)
        : null

    let res: Response
    try {
      res = await fetch(url, {
        method,
        headers: reqHeaders,
        body: fetchBody,
        signal: controller.signal
      })
    } catch (err) {
      if (timer !== null) globalThis.clearTimeout(timer)
      const timedOut = isAbortError(err, controller.signal)
      if (attempt < maxRetries) {
        attempt += 1
        onRetry?.(attempt, timedOut ? 'timeout' : 'network')
        await sleep(retryDelayMs)
        continue
      }
      if (timedOut) {
        throw new ApiError('连接后端超时（可能正在冷启动），请等待几秒后重试', 0, {
          code: 'REQUEST_TIMEOUT'
        })
      }
      throw new ApiError(
        err instanceof Error
          ? `网络异常（可能正在冷启动，请稍后重试）：${err.message}`
          : '无法连接后端服务，请确认 API 服务已启动',
        0,
        { code: 'NETWORK_ERROR' }
      )
    } finally {
      if (timer !== null) globalThis.clearTimeout(timer)
    }

    if (!res.ok) {
      if (TRANSIENT_COLD_START_STATUSES.has(res.status) && attempt < maxRetries) {
        attempt += 1
        onRetry?.(attempt, `http_${res.status}`)
        await sleep(retryDelayMs)
        continue
      }
      const apiErr = await parseErrorResponse(res)
      if (res.status === 401 && auth && unauthorizedHandler) {
        unauthorizedHandler()
      }
      throw apiErr
    }

    if (res.status === 204) {
      return undefined as T
    }

    const contentType = res.headers.get('content-type') || ''
    if (contentType.includes('application/json')) {
      return (await res.json()) as T
    }
    return (await res.text()) as unknown as T
  }
}

export async function apiDownload(
  path: string,
  fallbackFileName: string,
  timeoutMs = 60_000
): Promise<void> {
  const url = `${API_BASE_URL}${path}`
  const headers: Record<string, string> = {}
  const token = getStoredToken()
  if (token) headers.Authorization = `Bearer ${token}`

  const controller = new AbortController()
  const timer =
    timeoutMs > 0
      ? globalThis.setTimeout(() => {
          controller.abort()
        }, timeoutMs)
      : null

  let res: Response
  try {
    res = await fetch(url, { headers, signal: controller.signal })
  } catch (err) {
    if (isAbortError(err, controller.signal)) {
      throw new ApiError('下载文件超时，请稍后重试', 0, { code: 'REQUEST_TIMEOUT' })
    }
    throw new ApiError(
      err instanceof Error ? `下载失败：${err.message}` : '下载文件失败',
      0,
      { code: 'NETWORK_ERROR' }
    )
  } finally {
    if (timer !== null) globalThis.clearTimeout(timer)
  }

  if (!res.ok) {
    throw await parseErrorResponse(res)
  }
  const blob = await res.blob()
  const blobUrl = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = blobUrl
  link.download = fallbackFileName
  document.body.appendChild(link)
  link.click()
  link.remove()
  URL.revokeObjectURL(blobUrl)
}
