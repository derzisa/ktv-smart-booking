import axios, { AxiosError } from 'axios'
import type { AxiosRequestConfig, AxiosResponse, InternalAxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'
import 'element-plus/es/components/message/style/css'

import router from '@/router'
import { isM4MockUrl, m4MockAdapter, m4MockEnabled } from '@/api/mock/m4Mock'
import type { ApiResponse } from '@/types/api'
import { clearToken, getToken } from '@/utils/auth'

/** 业务错误：携带后端 code（AGENTS §5.3），前端只按 code 精确判断，不用 message 做逻辑 */
export class BizError extends Error {
  readonly code: number

  constructor(code: number, message: string) {
    super(message)
    this.name = 'BizError'
    this.code = code
  }
}

const service = axios.create({
  // 全链路路径一致：前端 baseURL = /api，Controller 完整映射 /api/...（AGENTS §5.1）
  baseURL: import.meta.env.VITE_API_BASE_URL || '/api',
  timeout: 10_000
})

// 拦截器 ①：带 token
service.interceptors.request.use((config: InternalAxiosRequestConfig) => {
  const token = getToken()
  if (token) {
    config.headers.set('Authorization', `Bearer ${token}`)
  }
  return config
})

// 拦截器 ②③④：解包统一响应体 / 401 跳登录 / 403 与 40302 明确提示 / 错误 toast
service.interceptors.response.use(
  (response: AxiosResponse<ApiResponse<unknown>>) => {
    const body = response.data
    if (body.code === 0) {
      // 解包后直接把 data 交给调用方，调用方拿到的就是业务数据
      return body.data as unknown as AxiosResponse
    }
    // 兜底：HTTP 2xx 但 code != 0（正常情况下后端应返回真实 HTTP 状态码）
    const error = new BizError(body.code, body.message || '请求失败')
    ElMessage.error(error.message)
    return Promise.reject(error)
  },
  (error: AxiosError<ApiResponse<unknown>>) => {
    const status = error.response?.status
    const body = error.response?.data
    const code = body?.code ?? status ?? 0
    const message = body?.message || ''

    // 登录失败（手机号或密码错误）：留在登录页提示，不按“会话过期”跳转
    if (code === 40103) {
      ElMessage.error(message || '手机号或密码错误')
      return Promise.reject(new BizError(code, message))
    }

    // 40101/40102：登录态失效，清 token 回登录页
    if (status === 401 || code === 40101 || code === 40102) {
      clearToken()
      ElMessage.error(message || '登录状态已失效，请重新登录')
      redirectToLogin()
      return Promise.reject(new BizError(code, message || error.message))
    }

    // 40301 无权限 / 40302 越权：明确提示（权限最终由后端兜底，AGENTS §7.5）
    if (status === 403 || code === 40301 || code === 40302) {
      ElMessage.error(
        message || (code === 40302 ? '无权访问该数据（越权）' : '无权限执行该操作')
      )
      return Promise.reject(new BizError(code, message || error.message))
    }

    ElMessage.error(message || (status ? `请求失败（HTTP ${status}）` : '网络异常，请稍后重试'))
    return Promise.reject(new BizError(code, message || error.message))
  }
)

function redirectToLogin(): void {
  const current = router.currentRoute.value
  if (current.path === '/login') {
    return
  }
  void router.push({ path: '/login', query: { redirect: current.fullPath } })
}

/** 统一请求入口：返回已解包的业务数据（由上面的响应拦截器完成解包） */
export function request<T>(config: AxiosRequestConfig): Promise<T> {
  // M4 管理端接口后端未就绪：显式 mock，仍走拦截器以验证 403/401 提示
  if (m4MockEnabled && isM4MockUrl(config.url)) {
    return service.request({
      ...config,
      adapter: m4MockAdapter
    }) as unknown as Promise<T>
  }
  return service.request(config) as unknown as Promise<T>
}

export function get<T>(
  url: string,
  params?: Record<string, unknown>,
  config?: AxiosRequestConfig
): Promise<T> {
  return request<T>({ ...config, url, method: 'GET', params })
}

export function post<T>(
  url: string,
  data?: unknown,
  config?: AxiosRequestConfig
): Promise<T> {
  return request<T>({ ...config, url, method: 'POST', data })
}

export function patch<T>(
  url: string,
  data?: unknown,
  config?: AxiosRequestConfig
): Promise<T> {
  return request<T>({ ...config, url, method: 'PATCH', data })
}

export function del<T>(url: string, config?: AxiosRequestConfig): Promise<T> {
  return request<T>({ ...config, url, method: 'DELETE' })
}
