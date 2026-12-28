import axios, {
  AxiosError,
  type AxiosAdapter,
  type AxiosResponse,
  type InternalAxiosRequestConfig,
} from 'axios'
import type { ApiResponse } from '@/types/api'
import type { MockHandler, MockPathParams, MockResult } from './scenario'
import { getMockDelay } from './scenario'
import { authMockHandlers } from './auth.mock'
import { bookingMockHandlers } from './booking.mock'
import { aiMockHandlers } from './ai.mock'
import { storeMockHandlers } from './store.mock'

/**
 * 本地 mock 适配器（AGENTS §7.6）
 *
 * 设计要点：mock 挂在 axios adapter 层，而不是在各个 api 函数里 `if (mock) return ...`。
 * 这样"带 token、解包、401、toast"四条拦截器逻辑在 mock 模式下同样会被执行，
 * 避免出现"mock 通了、真实接口全崩"的假通过。
 *
 * 路由键格式：`METHOD /path`，路径中可用 `:name` 占位（如 `GET /stores/:id`）。
 */
const handlers: Record<string, MockHandler> = {
  ...storeMockHandlers,
  ...authMockHandlers,
  ...bookingMockHandlers,
  ...aiMockHandlers,
}

const DEFAULT_DELAY = 300

function splitPath(path: string): string[] {
  return path.split('/').filter((segment) => segment !== '')
}

/** 按 METHOD + 路径模板匹配，返回处理函数与路径参数 */
function matchRoute(
  method: string,
  url: string,
  handlers: Record<string, MockHandler>,
): { handler: MockHandler; params: MockPathParams } | null {
  const path = url.split('?')[0] ?? ''
  const segments = splitPath(path)
  const upperMethod = method.toUpperCase()

  for (const [key, handler] of Object.entries(handlers)) {
    const spaceAt = key.indexOf(' ')
    if (key.slice(0, spaceAt) !== upperMethod) {
      continue
    }
    const patternSegments = splitPath(key.slice(spaceAt + 1))
    if (patternSegments.length !== segments.length) {
      continue
    }

    const params: MockPathParams = {}
    let matched = true
    for (let i = 0; i < patternSegments.length; i += 1) {
      const pattern = patternSegments[i] ?? ''
      const actual = segments[i] ?? ''
      if (pattern.startsWith(':')) {
        params[pattern.slice(1)] = decodeURIComponent(actual)
      } else if (pattern !== actual) {
        matched = false
        break
      }
    }
    if (matched) {
      return { handler, params }
    }
  }
  return null
}

function sleep(ms: number): Promise<void> {
  return new Promise((resolve) => {
    setTimeout(resolve, ms)
  })
}

function buildResponse(
  config: InternalAxiosRequestConfig,
  result: MockResult,
  status: number,
): AxiosResponse<ApiResponse> {
  return {
    data: { code: result.code, message: result.message, data: result.data ?? null },
    status,
    statusText: '',
    headers: {},
    config,
  }
}

function buildError(
  config: InternalAxiosRequestConfig,
  result: MockResult,
): AxiosError<ApiResponse> {
  const status = result.httpStatus ?? 500
  return new AxiosError<ApiResponse>(
    result.message,
    'ERR_BAD_RESPONSE',
    config,
    config,
    buildResponse(config, result, status),
  )
}

/** 命中 mock 路由则返回响应；未命中返回 null（供"只拦部分接口"的适配器放行） */
async function runMock(
  config: InternalAxiosRequestConfig,
  handlers: Record<string, MockHandler>,
): Promise<AxiosResponse<ApiResponse> | null> {
  const method = config.method ?? 'get'
  const url = config.url ?? ''
  const matched = matchRoute(method, url, handlers)
  if (!matched) {
    return null
  }

  const result = await matched.handler(config, matched.params)
  // 优先级：URL 上的 ?mockDelay= > handler 自带 delay > 默认值
  await sleep(getMockDelay() ?? result.delay ?? DEFAULT_DELAY)

  if ((result.httpStatus ?? 200) >= 400) {
    throw buildError(config, result)
  }
  return buildResponse(config, result, result.httpStatus ?? 200)
}

/** 全量 mock：所有请求都必须有 handler（VITE_USE_MOCK=true） */
export const mockAdapter: AxiosAdapter = async (config) => {
  const response = await runMock(config, handlers)
  if (response) {
    return response
  }

  const method = config.method ?? 'get'
  await sleep(DEFAULT_DELAY)
  throw buildError(config, {
    httpStatus: 404,
    code: 40401,
    message: `mock 未实现该接口：${method.toUpperCase()} ${config.url ?? ''}`,
  })
}

/**
 * 交易域 mock：拦 /bookings、/orders 与 /ai（AI 属于 transaction-service），
 * 其余请求原样放行到真实后端；用于 transaction-service 未部署、但 store/user 服务已就绪的过渡期
 * （VITE_USE_MOCK_BOOKING=true）。creation-status 由 ai.mock 按需兜底 booking.mock。
 */
const bookingAndAiHandlers: Record<string, MockHandler> = {
  ...bookingMockHandlers,
  ...aiMockHandlers,
}

export const bookingMockAdapter: AxiosAdapter = async (config) => {
  const response = await runMock(config, bookingAndAiHandlers)
  if (response) {
    return response
  }
  const fallback = axios.getAdapter(axios.defaults.adapter)
  return fallback(config)
}
