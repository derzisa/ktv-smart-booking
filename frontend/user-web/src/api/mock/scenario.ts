import type { InternalAxiosRequestConfig } from 'axios'

/**
 * 场景开关：`?mock=empty|error|conflict` 用来复现空数据 / 服务失败 / 预定冲突（40901）
 * 做成模块级状态而不是请求参数：业务 api 函数保持干净，mock 细节不污染调用方。
 */
export type MockScenario = 'normal' | 'empty' | 'error' | 'conflict'

const SCENARIOS: readonly MockScenario[] = ['normal', 'empty', 'error', 'conflict']

const QUERY_KEY = 'mock'

function readScenarioFromUrl(): MockScenario | null {
  if (typeof window === 'undefined') {
    return null
  }
  const value = new URLSearchParams(window.location.search).get(QUERY_KEY)
  return value !== null && (SCENARIOS as readonly string[]).includes(value)
    ? (value as MockScenario)
    : null
}

let current: MockScenario = readScenarioFromUrl() ?? 'normal'

export function getMockScenario(): MockScenario {
  return current
}

export function setMockScenario(next: MockScenario): void {
  current = next
}

/**
 * 人为延迟覆盖（毫秒），仅供三态自检与截图使用：`?mockDelay=3000`
 * 优先级高于各 handler 自带的 delay，便于把"加载中"定格住。
 */
const DELAY_QUERY_KEY = 'mockDelay'
const MAX_DELAY = 5000

function readDelayFromUrl(): number | null {
  if (typeof window === 'undefined') {
    return null
  }
  const raw = new URLSearchParams(window.location.search).get(DELAY_QUERY_KEY)
  if (raw === null) {
    return null
  }
  const parsed = Number(raw)
  if (!Number.isFinite(parsed) || parsed < 0) {
    return null
  }
  return Math.min(parsed, MAX_DELAY)
}

const currentDelay: number | null = readDelayFromUrl()

export function getMockDelay(): number | null {
  return currentDelay
}

/** mock 处理函数返回值：统一响应体的子集 + 用于模拟异常的控制字段 */
export interface MockResult {
  code: number
  message: string
  data?: unknown
  /** HTTP 状态码，默认 200。传 >=400 会按真实错误路径 reject，触发请求层错误分支 */
  httpStatus?: number
  /** 人为延迟（毫秒），让"加载中"状态可见 */
  delay?: number
}

/** 路径参数，如 `GET /stores/:id` 命中后 params.id */
export type MockPathParams = Record<string, string>

export type MockHandler = (
  config: InternalAxiosRequestConfig,
  pathParams: MockPathParams,
) => MockResult | Promise<MockResult>
