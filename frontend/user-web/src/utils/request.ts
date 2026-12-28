import axios, { type AxiosRequestConfig, type AxiosResponse } from 'axios'
import { showFailToast } from 'vant'
import 'vant/es/toast/style'
import router from '@/router'
import { bookingMockAdapter, mockAdapter } from '@/api/mock'
import type { ApiResponse } from '@/types/api'
import { clearToken, getToken } from './auth'

/**
 * 统一请求层（AGENTS §7.2）
 * 全工程只有本文件可以 import axios；业务代码一律走下面导出的 request。
 */

declare module 'axios' {
  export interface AxiosRequestConfig {
    /** true 时不弹全局失败 toast，由调用方自行降级（如首页最近预约失败即显示引导） */
    silent?: boolean
  }
}

/** 401 时跳转的登录路由（真实登录页在 M3 落地，当前落到兜底页） */
const LOGIN_PATH = '/login'

const FALLBACK_MESSAGE = '请求失败，请稍后重试'

export type ApiErrorKind = 'biz' | 'http' | 'timeout' | 'network' | 'protocol'

/**
 * 统一异常：调用方按 kind / code 精确判断（AGENTS §5.3：前端只判断 code，不用 message 做逻辑）
 * 注意 code 只承载后端业务码；网络/超时等传输层异常不臆造错误码，用 kind 区分。
 */
export class ApiError extends Error {
  readonly kind: ApiErrorKind
  readonly code: number
  readonly httpStatus: number

  constructor(kind: ApiErrorKind, message: string, options: { code?: number; httpStatus?: number } = {}) {
    super(message)
    this.name = 'ApiError'
    this.kind = kind
    this.code = options.code ?? 0
    this.httpStatus = options.httpStatus ?? 0
  }
}

/** 把任意 catch 到的值转成可展示文案 */
export function getErrorMessage(error: unknown): string {
  if (error instanceof Error && error.message !== '') {
    return error.message
  }
  return FALLBACK_MESSAGE
}

function handleUnauthorized(): void {
  clearToken()
  showFailToast({ message: '登录已过期，请重新登录', duration: 2000 })
  const current = router.currentRoute.value
  if (current.path === LOGIN_PATH) {
    return
  }
  void router.replace({ path: LOGIN_PATH, query: { redirect: current.fullPath } })
}

/**
 * 统一错误出口：决定是"跳登录"还是"弹 toast"，然后原样返回给调用方 reject
 * toast 固定顶部：失败态的"重试"按钮在页面中部，居中的 toast 会正好盖住它。
 *
 * silent=true 的请求不弹 toast：用于"失败即降级为引导"的场景（如首页最近预约），
 * 否则用户一进首页就被一条红色报错糊脸。
 */
function settleError(error: ApiError, config?: AxiosRequestConfig): ApiError {
  if (error.httpStatus === 401 || (error.kind === 'biz' && (error.code === 40101 || error.code === 40102))) {
    handleUnauthorized()
    return error
  }
  if (config?.silent) {
    return error
  }
  showFailToast({ message: error.message || FALLBACK_MESSAGE, duration: 2000, position: 'top' })
  return error
}

const service = axios.create({
  // 三段路径全链路一致：只写 /stores，浏览器实际发出 /api/stores（AGENTS §5.1）
  baseURL: import.meta.env.VITE_API_BASE_URL || '/api',
  timeout: 10_000,
  headers: { 'Content-Type': 'application/json' },
})

// mock 开关：只在 adapter 层替换传输实现，拦截器链路完全不变
// 全量 mock（离线开发）优先；否则按 VITE_USE_MOCK_BOOKING 只拦交易域接口，其余走真实后端
if (import.meta.env.VITE_USE_MOCK === 'true') {
  service.defaults.adapter = mockAdapter
} else if (import.meta.env.VITE_USE_MOCK_BOOKING === 'true') {
  service.defaults.adapter = bookingMockAdapter
}

// 拦截器 1/4：统一带上 Authorization
service.interceptors.request.use((config) => {
  const token = getToken()
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

service.interceptors.response.use(
  // 拦截器 2/4：解包 { code, message, data }；成功时直接把 data 交给调用方
  (response: AxiosResponse<ApiResponse>) => {
    const body = response.data

    if (!body || typeof body.code !== 'number') {
      return Promise.reject(
        settleError(new ApiError('protocol', '响应格式不符合约定', { httpStatus: response.status }), response.config),
      )
    }

    if (body.code !== 0) {
      // 理论上不该出现（§5.2 要求 HTTP 状态码真实），仍然按业务错误处理，避免静默成功
      return Promise.reject(
        settleError(
          new ApiError('biz', body.message, { code: body.code, httpStatus: response.status }),
          response.config,
        ),
      )
    }

    return body.data as unknown as AxiosResponse
  },
  // 拦截器 3/4 + 4/4：401 跳登录、其余错误统一 toast
  (error: unknown) => {
    if (axios.isAxiosError<ApiResponse>(error)) {
      const response = error.response

      if (response) {
        const body = response.data
        if (body && typeof body.code === 'number' && body.code !== 0) {
          return Promise.reject(
            settleError(
              new ApiError('biz', body.message, { code: body.code, httpStatus: response.status }),
              response.config,
            ),
          )
        }
        return Promise.reject(
          settleError(
            new ApiError('http', `请求失败（HTTP ${response.status}）`, {
              httpStatus: response.status,
            }),
            response.config,
          ),
        )
      }

      if (error.code === 'ECONNABORTED' || error.code === 'ETIMEDOUT') {
        return Promise.reject(settleError(new ApiError('timeout', '请求超时，请稍后重试'), error.config))
      }

      return Promise.reject(settleError(new ApiError('network', '网络异常，请检查网络连接'), error.config))
    }

    return Promise.reject(settleError(new ApiError('network', FALLBACK_MESSAGE)))
  },
)

/** 对外能力：泛型 T 是"解包后的 data"类型 */
export interface HttpClient {
  request<T = unknown>(config: AxiosRequestConfig): Promise<T>
  get<T = unknown>(url: string, config?: AxiosRequestConfig): Promise<T>
  post<T = unknown>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T>
  put<T = unknown>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T>
  delete<T = unknown>(url: string, config?: AxiosRequestConfig): Promise<T>
}

/**
 * 响应拦截器已把 AxiosResponse 换成 data，类型系统表达不了这个替换，
 * 因此集中做一次断言；调用方拿到的就是强类型的 Promise<T>。
 */
export const request = service as unknown as HttpClient
