import type { ApiErrorEnvelope } from '@/types/api'

export const API_BASE_URL = (import.meta.env.VITE_API_BASE_URL || '/api/v1').replace(/\/+$/, '')
export const TOKEN_STORAGE_KEY = 'ewa_access_token'
export const USER_STORAGE_KEY = 'ewa_user_profile'

export class ApiError extends Error {
  status: number
  code?: string
  path?: string
  timestamp?: string
  raw?: unknown

  constructor(message: string, status: number, opts?: { code?: string; path?: string; timestamp?: string; raw?: unknown }) {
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

export function buildQueryString(params?: Record<string, string | number | boolean | undefined | null>): string {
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
  return new ApiError(text || `请求失败 (${res.status})`, res.status)
}

export interface RequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
  body?: unknown
  query?: Record<string, string | number | boolean | undefined | null>
  auth?: boolean
  headers?: Record<string, string>
}

export async function apiRequest<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const { method = 'GET', body, query, auth = true, headers = {} } = options
  const url = `${API_BASE_URL}${path}${buildQueryString(query)}`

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

  let res: Response
  try {
    res = await fetch(url, {
      method,
      headers: reqHeaders,
      body: fetchBody
    })
  } catch (err) {
    throw new ApiError(
      err instanceof Error ? `网络异常：${err.message}` : '无法连接后端服务，请确认 API 服务已启动',
      0,
      { code: 'NETWORK_ERROR' }
    )
  }

  if (!res.ok) {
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

export async function apiDownload(path: string, fallbackFileName: string): Promise<void> {
  const url = `${API_BASE_URL}${path}`
  const headers: Record<string, string> = {}
  const token = getStoredToken()
  if (token) headers.Authorization = `Bearer ${token}`

  const res = await fetch(url, { headers })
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
