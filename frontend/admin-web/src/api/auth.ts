import type { LoginUserVO, LoginVO, StaffLoginDTO } from '@/types/api'
import { get, post } from '@/utils/request'

/** 管理端登录（POST /api/auth/staff/login，手机号字段为 phone） */
export function staffLogin(data: StaffLoginDTO): Promise<LoginVO> {
  return post<LoginVO>('/auth/staff/login', data)
}

/** 当前登录员工信息（用于顶栏展示与 token 校验） */
export function getStaffMe(): Promise<LoginUserVO> {
  return get<LoginUserVO>('/staff/me')
}
