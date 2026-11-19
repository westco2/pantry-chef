/**
 * 백엔드 호출. 세션 쿠키 + CSRF(SPA 방식): 서버가 준 XSRF-TOKEN 쿠키 값을
 * 상태를 바꾸는 요청마다 X-XSRF-TOKEN 헤더로 돌려보낸다.
 */

/** 서버의 ProblemDetail. code로 분기하고 message(detail)는 그대로 화면에 보여 준다. */
export class ApiError extends Error {
  readonly status: number
  readonly code: string

  constructor(status: number, code: string, message: string) {
    super(message)
    this.status = status
    this.code = code
  }
}

function xsrfToken(): string | undefined {
  return document.cookie
    .split('; ')
    .find((c) => c.startsWith('XSRF-TOKEN='))
    ?.slice('XSRF-TOKEN='.length)
}

/** 앱 시작 때 한 번. 쿠키가 없으면 서버에서 받아 온다. */
export async function ensureCsrf(): Promise<void> {
  if (!xsrfToken()) await fetch('/api/auth/csrf', { credentials: 'same-origin' })
}

type Body = object | FormData | undefined

async function request<T>(method: string, url: string, body?: Body): Promise<T> {
  const headers: Record<string, string> = {}
  if (method !== 'GET') {
    await ensureCsrf()
    const token = xsrfToken()
    if (token) headers['X-XSRF-TOKEN'] = decodeURIComponent(token)
  }
  let payload: BodyInit | undefined
  if (body instanceof FormData) {
    payload = body // 브라우저가 multipart 경계를 붙인다
  } else if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
    payload = JSON.stringify(body)
  }

  let res: Response
  try {
    res = await fetch(url, { method, headers, body: payload, credentials: 'same-origin' })
  } catch {
    throw new ApiError(0, 'NETWORK', '서버에 연결할 수 없어요. 잠시 후 다시 시도해 주세요')
  }
  if (res.status === 204) return undefined as T
  const text = await res.text()
  const data = text ? JSON.parse(text) : undefined
  if (!res.ok) {
    throw new ApiError(res.status, data?.code ?? 'HTTP_' + res.status, data?.detail ?? '요청을 처리하지 못했어요')
  }
  return data as T
}

export const api = {
  get: <T>(url: string) => request<T>('GET', url),
  post: <T>(url: string, body?: Body) => request<T>('POST', url, body),
  patch: <T>(url: string, body: Body) => request<T>('PATCH', url, body),
  put: <T>(url: string, body: Body) => request<T>('PUT', url, body),
  del: <T>(url: string) => request<T>('DELETE', url),
}

export function errorMessage(e: unknown): string {
  return e instanceof Error ? e.message : '알 수 없는 오류가 났어요'
}
