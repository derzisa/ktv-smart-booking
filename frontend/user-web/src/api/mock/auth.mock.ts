import type { LoginDTO, LoginVO, RegisterDTO } from '@/types/auth'
import type { MockHandler } from './scenario'

/**
 * 账号域 mock（POST /auth/login、POST /auth/register）
 * 仅在 VITE_USE_MOCK=true 时生效；后端 user-service（8082）起来后关掉 mock 即走真接口。
 */

interface MockAccount {
  phone: string
  password: string
  nickname: string
}

const accounts = new Map<string, MockAccount>([
  ['13800000001', { phone: '13800000001', password: '123456', nickname: '示例顾客' }],
])

function parseBody<T>(config: { data?: unknown }): T | null {
  if (typeof config.data === 'string') {
    try {
      return JSON.parse(config.data) as T
    } catch {
      return null
    }
  }
  if (config.data && typeof config.data === 'object') {
    return config.data as T
  }
  return null
}

const loginHandler: MockHandler = (config) => {
  const body = parseBody<LoginDTO>(config)
  if (!body || !body.phone || !body.password) {
    return { httpStatus: 400, code: 40001, message: '手机号和密码不能为空', delay: 200 }
  }

  const account = accounts.get(body.phone)
  if (!account || account.password !== body.password) {
    // 40103：统一文案，防账号枚举（契约 v1.2.0）
    return { httpStatus: 401, code: 40103, message: '手机号或密码错误', delay: 400 }
  }

  const data: LoginVO = { token: `mock-jwt-${account.phone}-${Date.now()}`, accountType: 'CUSTOMER' }
  return { code: 0, message: 'OK', data, delay: 400 }
}

const registerHandler: MockHandler = (config) => {
  const body = parseBody<RegisterDTO>(config)
  if (!body || !body.phone || !body.password) {
    return { httpStatus: 400, code: 40001, message: '手机号和密码不能为空', delay: 200 }
  }
  if (!/^1\d{10}$/.test(body.phone)) {
    return { httpStatus: 400, code: 40001, message: '手机号格式不正确', delay: 200 }
  }
  if (body.password.length < 6 || body.password.length > 32) {
    return { httpStatus: 400, code: 40001, message: '密码长度需为 6–32 位', delay: 200 }
  }
  if (accounts.has(body.phone)) {
    // 40904：资源已存在（契约 v1.2.0）
    return { httpStatus: 409, code: 40904, message: '该手机号已注册', delay: 400 }
  }

  accounts.set(body.phone, {
    phone: body.phone,
    password: body.password,
    nickname: body.nickname?.trim() || `顾客${body.phone.slice(-4)}`,
  })
  return { code: 0, message: 'OK', data: null, delay: 500 }
}

export const authMockHandlers: Record<string, MockHandler> = {
  'POST /auth/login': loginHandler,
  'POST /auth/register': registerHandler,
}
