import { request } from '@/utils/request'
import type { LoginDTO, LoginVO, RegisterDTO } from '@/types/auth'

/** POST /api/auth/login —— 顾客登录（40103 手机号或密码错误） */
export function login(payload: LoginDTO): Promise<LoginVO> {
  return request.post<LoginVO>('/auth/login', payload)
}

/** POST /api/auth/register —— 顾客注册（40904 该手机号已注册） */
export function register(payload: RegisterDTO): Promise<null> {
  return request.post<null>('/auth/register', payload)
}
