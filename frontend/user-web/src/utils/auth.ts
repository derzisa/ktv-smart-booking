import type { AuthProfile } from '@/types/auth'

/**
 * 登录态的本地持久化（只做读写，不含业务判断）
 * 单独放在 utils 里，避免 request.ts 依赖 Pinia 的挂载时序。
 */
const TOKEN_KEY = 'ktv_user_token'
const PROFILE_KEY = 'ktv_user_profile'

export function getToken(): string {
  try {
    return window.localStorage.getItem(TOKEN_KEY) ?? ''
  } catch {
    // 隐私模式 / 禁用存储时读取会抛异常，按"未登录"处理
    return ''
  }
}

export function setToken(token: string): void {
  try {
    window.localStorage.setItem(TOKEN_KEY, token)
  } catch {
    // 写入失败不影响当前会话内存态，忽略
  }
}

export function clearToken(): void {
  try {
    window.localStorage.removeItem(TOKEN_KEY)
  } catch {
    // 同上
  }
}

/**
 * 展示用的账号信息。
 * LoginVO 只有 token/accountType，没有昵称与手机号；
 * 手机号取用户输入值、昵称取注册时填的值，本地留存（M4 顾客资料接口就绪后改为服务端返回）。
 */
export function getProfile(): AuthProfile | null {
  try {
    const raw = window.localStorage.getItem(PROFILE_KEY)
    return raw ? (JSON.parse(raw) as AuthProfile) : null
  } catch {
    return null
  }
}

export function setProfile(profile: AuthProfile): void {
  try {
    window.localStorage.setItem(PROFILE_KEY, JSON.stringify(profile))
  } catch {
    // 同上
  }
}

export function clearProfile(): void {
  try {
    window.localStorage.removeItem(PROFILE_KEY)
  } catch {
    // 同上
  }
}

/** 手机号脱敏：138****0001 */
export function maskPhone(phone: string): string {
  return /^\d{11}$/.test(phone) ? `${phone.slice(0, 3)}****${phone.slice(-4)}` : phone
}
